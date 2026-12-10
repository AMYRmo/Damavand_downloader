package com.amyrmo.ddl.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amyrmo.ddl.DdlApplication
import com.amyrmo.ddl.data.DownloadRecord
import com.amyrmo.ddl.data.EngineException
import com.amyrmo.ddl.data.EngineState
import com.amyrmo.ddl.data.MediaPublisher
import com.amyrmo.ddl.data.SettingsStore
import com.amyrmo.ddl.data.YtDlpEngine
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.FetchResult
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.PlaylistEntry
import com.amyrmo.ddl.service.DownloadService
import com.amyrmo.ddl.util.extractUrl
import com.amyrmo.ddl.util.isMagnet
import com.amyrmo.ddl.util.isTorrentUrl
import com.amyrmo.ddl.util.looksLikeUrl
import com.amyrmo.ddl.util.normalizeUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the URL card is doing right now. */
sealed interface FetchState {
    data object Idle : FetchState
    /** [torrent]: asking peers for a magnet's metadata (can take a while). */
    data class Loading(val torrent: Boolean = false) : FetchState
    data class Loaded(val result: FetchResult) : FetchState
    data class Error(val message: String) : FetchState
}

data class HomeUiState(
    val urlText: String = "",
    val fetchState: FetchState = FetchState.Idle,
    val selectedFormat: FormatChoice = FormatChoice.Best(),
    val audioOnly: Boolean = false,
    /** Selected playlist entry urls. */
    val selectedEntries: Set<String> = emptySet(),
    /** A link found on the clipboard, offered once. */
    val clipboardLink: String? = null,
    /** Selected file indices of a torrent (1.3.0). */
    val selectedFiles: Set<Int> = emptySet(),
    /** A playlist without titles is being probed for titles / DRM (1.3.2). */
    val probingPlaylist: Boolean = false
)

data class SearchUiState(
    val query: String = "",
    val loading: Boolean = false,
    val results: List<PlaylistEntry> = emptyList(),
    val error: String? = null,
    val searched: Boolean = false
)

/** A library row plus whether its file is still on the device. */
data class LibraryItem(val record: DownloadRecord, val available: Boolean)

enum class Tab { HOME, SEARCH, BROWSER, LIBRARY }

class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DdlApplication
    private val engine: YtDlpEngine = app.engine
    private val manager = app.downloadManager
    private val torrents = app.torrentManager
    private val historyDao = app.database.historyDao()
    val settings: SettingsStore = app.settingsStore

    private val _uiState = MutableStateFlow(
        HomeUiState(
            selectedFormat = settings.defaultQuality.value.let {
                if (it is FormatChoice.Audio) it.copy(bitrate = settings.audioBitrate.value) else it
            },
            audioOnly = settings.audioOnlyDefault.value || settings.defaultQuality.value is FormatChoice.Audio
        )
    )
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _search = MutableStateFlow(SearchUiState())
    val search: StateFlow<SearchUiState> = _search.asStateFlow()

    /** Requests to switch the bottom-bar tab (e.g. after picking a search result). */
    // A StateFlow consumed by the UI (not a SharedFlow): a request made
    // before the UI subscribes (cold start from a share/notification) is kept.
    private val _navigate = MutableStateFlow<Tab?>(null)
    val navigate: StateFlow<Tab?> = _navigate.asStateFlow()

    fun requestTab(tab: Tab) {
        _navigate.value = tab
    }

    fun consumeNavigation() {
        _navigate.value = null
    }

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val engineState: StateFlow<EngineState> = engine.state

    val activeDownloads: StateFlow<List<ActiveDownload>> = manager.activeDownloads

    /** Completed downloads; the file check runs off the main thread (v1.0.0 did it in composition). */
    val library: StateFlow<List<LibraryItem>> = historyDao.completed()
        .map { list -> list.map { LibraryItem(it, MediaPublisher.exists(application, it)) } }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _ytDlpVersion = MutableStateFlow<String?>(null)
    val ytDlpVersion: StateFlow<String?> = _ytDlpVersion.asStateFlow()

    private var fetchJob: Job? = null
    private var searchJob: Job? = null
    private var lastOfferedClip: String? = null

    /** Re-runs the last torrent lookup (a picked file has no link to retry). */
    private var retryTorrent: (() -> Unit)? = null

    init {
        viewModelScope.launch {
            engine.awaitReadySafe()
            refreshVersion()
        }
    }

    private suspend fun YtDlpEngine.awaitReadySafe() = try {
        awaitReady()
    } catch (_: Exception) {
    }

    private fun refreshVersion() {
        viewModelScope.launch(Dispatchers.IO) { _ytDlpVersion.value = engine.ytDlpVersion() }
    }

    // ---- URL card ------------------------------------------------------

    fun onUrlChange(text: String) {
        _uiState.update { it.copy(urlText = text) }
    }

    fun pasteFromClipboard() {
        val text = readClipboard() ?: return
        _uiState.update { it.copy(urlText = extractUrl(text) ?: text.trim(), clipboardLink = null) }
    }

    private fun readClipboard(): String? {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = try {
            clipboard.primaryClip
        } catch (_: SecurityException) {
            null
        } ?: return null
        return (0 until clip.itemCount)
            .mapNotNull { clip.getItemAt(it)?.text?.toString() }
            .firstOrNull { extractUrl(it) != null }
            ?: clip.getItemAt(0)?.text?.toString()
    }

    /**
     * Called when the window gains focus (Android 10+ only allows clipboard
     * reads then). Offers a copied link once, without fetching on its own.
     */
    fun checkClipboard() {
        if (!settings.clipboardDetect.value) return
        val state = _uiState.value
        if (state.fetchState !is FetchState.Idle || state.urlText.isNotBlank()) return
        val link = extractUrl(readClipboard()) ?: return
        if (link == lastOfferedClip) return
        lastOfferedClip = link
        _uiState.update { it.copy(clipboardLink = link) }
    }

    fun acceptClipboardLink() {
        val link = _uiState.value.clipboardLink ?: return
        _uiState.update { it.copy(urlText = link, clipboardLink = null) }
        fetchInfo()
    }

    fun dismissClipboardLink() {
        _uiState.update { it.copy(clipboardLink = null) }
    }

    /** Called for a share intent, a search result or the browser button. */
    fun openUrl(url: String) {
        lastOfferedClip = url
        _uiState.update { it.copy(urlText = url, clipboardLink = null) }
        _navigate.value = Tab.HOME
        fetchInfo()
    }

    /** The Retry button under a fetch error. */
    fun retryFetch() {
        retryTorrent?.let { it(); return }
        fetchInfo()
    }

    fun fetchInfo() {
        retryTorrent = null
        val raw = _uiState.value.urlText.trim()
        if (raw.isEmpty()) return
        val candidate = extractUrl(raw) ?: raw
        if (isMagnet(candidate)) {
            fetchTorrent(candidate, magnet = true) { torrents.fetchMagnet(candidate) }
            return
        }
        if (isTorrentUrl(candidate)) {
            fetchTorrent(candidate, magnet = false) { torrents.fetchTorrentUrl(candidate) }
            return
        }
        if (!looksLikeUrl(candidate)) {
            // Not a link: treat it as a YouTube search, like Snaptube's box.
            searchFor(raw)
            return
        }
        val url = normalizeUrl(candidate)
        fetchJob?.cancel()
        _uiState.update { it.copy(urlText = url, fetchState = FetchState.Loading(), clipboardLink = null) }
        fetchJob = viewModelScope.launch {
            try {
                // v1.0.0 failed with "not initialised" when a link was shared
                // to a cold-started app; now we wait for the engine.
                val result = engine.fetch(url)
                _uiState.update { state ->
                    val defaults = settings.defaultQuality.value
                    val audio = settings.audioOnlyDefault.value || defaults is FormatChoice.Audio
                    var format = if (audio) {
                        defaultAudio()
                    } else {
                        defaults
                    }
                    if (result is FetchResult.Single && !result.details.hasVideo && format !is FormatChoice.Audio) {
                        format = FormatChoice.Best()
                    }
                    state.copy(
                        fetchState = FetchState.Loaded(result),
                        selectedFormat = format,
                        audioOnly = format is FormatChoice.Audio,
                        selectedEntries = (result as? FetchResult.Playlist)?.entries?.map { it.url }?.toSet()
                            ?: emptySet(),
                        probingPlaylist = false
                    )
                }
                if (result is FetchResult.Playlist && result.entries.any { !it.titleKnown }) {
                    probePlaylist(result)
                }
            } catch (e: EngineException) {
                if (e.message == "cancelled") return@launch
                _uiState.update { it.copy(fetchState = FetchState.Error(e.message ?: "fetch_failed")) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(fetchState = FetchState.Error(e.message ?: "fetch_failed")) }
            }
        }
    }

    /**
     * A flat listing without titles (every SoundCloud set) is probed once
     * more, in full: real titles / artwork, and which items can never be
     * downloaded (DRM, private, removed). Those are unticked and shown with
     * a reason instead of being queued to fail. Runs inside the fetch job,
     * so a new link or Clear stops it (and its yt-dlp process).
     */
    private suspend fun probePlaylist(playlist: FetchResult.Playlist) {
        _uiState.update { it.copy(probingPlaylist = true) }
        val probed = try {
            engine.probe(playlist.url)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline / site error: keep the flat list; downloads still work
            // and report their own errors.
            _uiState.update { it.copy(probingPlaylist = false) }
            return
        }
        val byId = probed.filter { it.id.isNotEmpty() }.associateBy { it.id }
        val byUrl = probed.associateBy { it.url }
        val urlMap = HashMap<String, String>()
        val entries = playlist.entries.map { e ->
            val p = byId[e.id] ?: byUrl[e.url] ?: return@map e
            val newUrl = p.url.takeIf { it.startsWith("http") && !it.contains("api-v2.") } ?: e.url
            urlMap[e.url] = newUrl
            e.copy(
                url = newUrl,
                title = p.title?.takeIf { it.isNotBlank() } ?: e.title,
                titleKnown = e.titleKnown || !p.title.isNullOrBlank(),
                thumbnailUrl = e.thumbnailUrl ?: p.thumbnailUrl,
                uploader = e.uploader ?: p.uploader,
                durationSec = if (e.durationSec > 0) e.durationSec else p.durationSec,
                problem = p.problem
            )
        }.distinctBy { it.url }
        _uiState.update { state ->
            val loaded = (state.fetchState as? FetchState.Loaded)?.result as? FetchResult.Playlist
            if (loaded == null || loaded.url != playlist.url) return@update state.copy(probingPlaylist = false)
            val blocked = entries.filter { it.problem != null }.map { it.url }.toSet()
            state.copy(
                fetchState = FetchState.Loaded(loaded.copy(entries = entries)),
                selectedEntries = state.selectedEntries.map { urlMap[it] ?: it }.toSet() - blocked,
                probingPlaylist = false
            )
        }
    }

    fun clearFetchedInfo() {
        fetchJob?.cancel()
        retryTorrent = null
        _uiState.update {
            it.copy(fetchState = FetchState.Idle, urlText = "", selectedEntries = emptySet(), selectedFiles = emptySet(), probingPlaylist = false)
        }
    }

    // ---- torrents (1.3.0) ------------------------------------------------

    /** A .torrent from the file picker, "Open with" or a shared file. */
    fun openTorrentFile(uri: Uri) {
        _navigate.value = Tab.HOME
        fetchTorrent(uri.lastPathSegment?.substringAfterLast('/') ?: "torrent", magnet = false) {
            torrents.fetchTorrentFile(uri)
        }
    }

    /** A .torrent link the browser wants to download (sent with its cookies). */
    fun openTorrentUrl(url: String, userAgent: String?) {
        _navigate.value = Tab.HOME
        fetchTorrent(url, magnet = false) { torrents.fetchTorrentUrl(url, userAgent) }
    }

    private fun fetchTorrent(label: String, magnet: Boolean, block: suspend () -> com.amyrmo.ddl.model.TorrentMeta) {
        fetchJob?.cancel()
        retryTorrent = { fetchTorrent(label, magnet, block) }
        lastOfferedClip = label
        _uiState.update {
            it.copy(urlText = label, fetchState = FetchState.Loading(torrent = magnet), clipboardLink = null)
        }
        fetchJob = viewModelScope.launch {
            try {
                val meta = block()
                _uiState.update {
                    it.copy(
                        fetchState = FetchState.Loaded(FetchResult.Torrent(meta)),
                        selectedFiles = meta.files.map { f -> f.index }.toSet()
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(fetchState = FetchState.Error(e.message ?: "torrent_failed")) }
            }
        }
    }

    fun toggleTorrentFile(index: Int) {
        _uiState.update { s ->
            val sel = if (index in s.selectedFiles) s.selectedFiles - index else s.selectedFiles + index
            s.copy(selectedFiles = sel)
        }
    }

    fun setAllTorrentFiles(selected: Boolean) {
        _uiState.update { s ->
            val all = ((s.fetchState as? FetchState.Loaded)?.result as? FetchResult.Torrent)
                ?.meta?.files?.map { it.index }?.toSet() ?: emptySet()
            s.copy(selectedFiles = if (selected) all else emptySet())
        }
    }

    fun selectFormat(format: FormatChoice) {
        _uiState.update { it.copy(selectedFormat = format, audioOnly = format is FormatChoice.Audio) }
    }

    fun setAudioOnly(enabled: Boolean) {
        _uiState.update { state ->
            val format = when {
                enabled -> defaultAudio((state.selectedFormat as? FormatChoice.Audio)?.audioFormat)
                state.selectedFormat is FormatChoice.Audio ->
                    settings.defaultQuality.value.takeUnless { it is FormatChoice.Audio } ?: FormatChoice.Best()
                else -> state.selectedFormat
            }
            state.copy(audioOnly = enabled, selectedFormat = format)
        }
    }

    fun toggleEntry(url: String) {
        _uiState.update { s ->
            val entry = ((s.fetchState as? FetchState.Loaded)?.result as? FetchResult.Playlist)
                ?.entries?.firstOrNull { it.url == url }
            if (entry?.problem != null) return@update s
            val sel = if (url in s.selectedEntries) s.selectedEntries - url else s.selectedEntries + url
            s.copy(selectedEntries = sel)
        }
    }

    fun setAllEntries(selected: Boolean) {
        _uiState.update { s ->
            val all = ((s.fetchState as? FetchState.Loaded)?.result as? FetchResult.Playlist)
                ?.entries?.filter { it.problem == null }?.map { it.url }?.toSet() ?: emptySet()
            s.copy(selectedEntries = if (selected) all else emptySet())
        }
    }

    fun startDownload() {
        val state = _uiState.value
        val result = (state.fetchState as? FetchState.Loaded)?.result ?: return
        val format = state.selectedFormat
        when (result) {
            is FetchResult.Single -> manager.enqueue(result.details, format)
            is FetchResult.Playlist -> {
                val chosen = result.entries.filter { it.url in state.selectedEntries && it.problem == null }
                if (chosen.isEmpty()) return
                // Stop a probe still running: the items are queued as they are.
                fetchJob?.cancel()
                manager.enqueueEntries(chosen, format)
            }
            is FetchResult.Torrent -> {
                if (state.selectedFiles.isEmpty()) return
                if (!torrents.start(result.meta, state.selectedFiles)) {
                    _messages.tryEmit("torrent_exists")
                    return
                }
            }
        }
        DownloadService.start(getApplication())
        _uiState.update {
            it.copy(fetchState = FetchState.Idle, urlText = "", selectedEntries = emptySet(), selectedFiles = emptySet(), probingPlaylist = false)
        }
    }

    /** The default audio choice: the format from Settings (MP3 if none) at the Settings bitrate. */
    fun defaultAudio(format: String? = null): FormatChoice.Audio = FormatChoice.Audio(
        format ?: (settings.defaultQuality.value as? FormatChoice.Audio)?.audioFormat ?: "mp3",
        settings.audioBitrate.value
    )

    /** The default video choice (Best when the default quality is an audio one). */
    fun defaultVideo(): FormatChoice =
        settings.defaultQuality.value.takeUnless { it is FormatChoice.Audio } ?: FormatChoice.Best()

    /**
     * One-tap download from a search result: [asAudio] null uses the
     * defaults, true / false forces audio / video (the quick menu).
     */
    fun quickDownload(entry: PlaylistEntry, asAudio: Boolean? = null) {
        val audio = asAudio ?: (settings.audioOnlyDefault.value || settings.defaultQuality.value is FormatChoice.Audio)
        val format = if (audio) defaultAudio() else defaultVideo()
        manager.enqueueEntries(listOf(entry), format)
        DownloadService.start(getApplication())
        _messages.tryEmit("queued")
    }

    // ---- queue ---------------------------------------------------------

    fun pauseDownload(id: String) = manager.pause(id)
    fun resumeDownload(id: String) {
        manager.resume(id)
        DownloadService.start(getApplication())
    }
    fun retryDownload(id: String) = resumeDownload(id)
    fun cancelDownload(id: String, keepFiles: Boolean = false) = manager.cancel(id, keepFiles)
    fun dismissDownload(id: String) = manager.dismiss(id)
    fun clearFinished() = manager.clearFinished()
    fun clearFailed() = manager.clearFailed()
    fun dismissDownloads(ids: List<String>) = manager.dismissAll(ids)

    // ---- search --------------------------------------------------------

    fun onSearchQueryChange(q: String) {
        _search.update { it.copy(query = q) }
    }

    fun searchFor(query: String) {
        _search.update { it.copy(query = query) }
        _navigate.value = Tab.SEARCH
        runSearch()
    }

    fun runSearch() {
        val q = _search.value.query.trim()
        if (q.isEmpty()) return
        extractUrl(q)?.takeIf { looksLikeUrl(q) }?.let {
            openUrl(it)
            return
        }
        searchJob?.cancel()
        _search.update { it.copy(loading = true, error = null) }
        searchJob = viewModelScope.launch {
            try {
                val results = engine.search(q, 20)
                _search.update { it.copy(loading = false, results = results, searched = true) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.update { it.copy(loading = false, error = e.message ?: "search_failed", searched = true) }
            }
        }
    }

    // ---- library -------------------------------------------------------

    fun deleteFromLibrary(record: DownloadRecord, deleteFile: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (deleteFile) MediaPublisher.delete(getApplication(), record)
            historyDao.deleteById(record.id)
        }
    }

    /** Clears the library list only; files stay on the phone. */
    fun clearLibrary() {
        viewModelScope.launch(Dispatchers.IO) { historyDao.deleteAllCompleted() }
    }

    fun openWith(record: DownloadRecord) = MediaPublisher.openWith(getApplication(), record)
    fun share(record: DownloadRecord) = MediaPublisher.share(getApplication(), record)

    suspend fun getRecord(id: String): DownloadRecord? = withContext(Dispatchers.IO) { historyDao.get(id) }

    // ---- browser -------------------------------------------------------

    fun downloadFromBrowser(url: String) {
        if (settings.useBrowserCookies.value) engine.exportWebViewCookies(url)
        openUrl(url)
    }

    // ---- settings ------------------------------------------------------

    suspend fun updateYtDlp(): String {
        return try {
            val updated = engine.updateYtDlp()
            refreshVersion()
            if (updated) "updated" else "up_to_date"
        } catch (e: Exception) {
            "failed: ${e.message}"
        }
    }

    fun importCookies(uri: Uri) {
        viewModelScope.launch {
            try {
                engine.importCookies(uri)
                _messages.emit("cookies_imported")
            } catch (e: Exception) {
                _messages.emit("cookies_failed")
            }
        }
    }

    fun clearCookies() {
        engine.clearCookies()
        _messages.tryEmit("cookies_cleared")
    }

    fun setTreeUri(uri: Uri?) {
        val ctx = getApplication<Application>()
        // The old folder's grant is deliberately kept: 1.2.0 released it, so
        // every file already saved there showed "file missing" in the
        // Library and could no longer be played, shared or deleted.
        if (uri == null) {
            settings.setTreeUri("")
            return
        }
        runCatching {
            ctx.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        settings.setTreeUri(uri.toString())
    }
}
