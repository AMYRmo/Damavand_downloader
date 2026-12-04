package com.amyrmo.ddl.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amyrmo.ddl.DdlApplication
import com.amyrmo.ddl.data.DownloadRecord
import com.amyrmo.ddl.data.YtDlpEngine
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.service.DownloadService
import com.amyrmo.ddl.util.looksLikeUrl
import com.amyrmo.ddl.util.normalizeUrl
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the URL card is doing right now. */
sealed interface FetchState {
    data object Idle : FetchState
    data object Loading : FetchState
    data class Loaded(val details: VideoDetails) : FetchState
    data class Error(val message: String) : FetchState
}

data class HomeUiState(
    val urlText: String = "",
    val fetchState: FetchState = FetchState.Idle,
    val selectedFormat: FormatChoice = FormatChoice.Best(),
    val audioOnly: Boolean = false,
    val engineReady: Boolean = false,
    val engineError: String? = null
)

class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as DdlApplication
    private val engine: YtDlpEngine = app.engine
    private val manager = app.downloadManager
    private val historyDao = app.database.historyDao()

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val activeDownloads: StateFlow<List<ActiveDownload>> = manager.activeDownloads

    val history: StateFlow<List<DownloadRecord>> = historyDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val defaultQuality: StateFlow<FormatChoice> = app.settingsStore.defaultQuality
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FormatChoice.Best())

    val audioOnlyDefault: StateFlow<Boolean> = app.settingsStore.audioOnlyDefault
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    init {
        viewModelScope.launch {
            // Wait for the engine init that started in the Application.
            // Poll cheaply: init flips a volatile flag when done.
            var waited = 0
            while (!engine.initialized && engine.initError == null && waited < 120) {
                kotlinx.coroutines.delay(250)
                waited++
            }
            _uiState.update {
                it.copy(engineReady = engine.initialized, engineError = engine.initError)
            }
        }
        viewModelScope.launch {
            combine(defaultQuality, audioOnlyDefault) { quality, audioOnly ->
                quality to audioOnly
            }.collect { (quality, audioOnly) ->
                _uiState.update { state ->
                    // Only adopt the stored defaults while nothing is loaded yet.
                    if (state.fetchState is FetchState.Idle) {
                        state.copy(selectedFormat = quality, audioOnly = audioOnly)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun onUrlChange(text: String) {
        _uiState.update { it.copy(urlText = text) }
    }

    fun pasteFromClipboard() {
        val clipboard = getApplication<Application>()
            .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip: ClipData? = clipboard.primaryClip
        val text = (0 until (clip?.itemCount ?: 0))
            .asSequence()
            .mapNotNull { clip?.getItemAt(it)?.text?.toString() }
            .firstOrNull { looksLikeUrl(it) }
            ?: clip?.getItemAt(0)?.text?.toString().orEmpty()
        if (text.isNotBlank()) {
            _uiState.update { it.copy(urlText = text.trim()) }
        }
    }

    /** Called when the app was opened from a share intent. */
    fun onSharedUrl(url: String) {
        _uiState.update { it.copy(urlText = url) }
        fetchInfo()
    }

    fun fetchInfo() {
        val raw = _uiState.value.urlText.trim()
        if (raw.isEmpty()) return
        if (!looksLikeUrl(raw)) {
            _uiState.update { it.copy(fetchState = FetchState.Error("invalid_url")) }
            return
        }
        val url = normalizeUrl(raw)
        _uiState.update { it.copy(urlText = url, fetchState = FetchState.Loading) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val details = engine.getInfo(url)
                _uiState.update { state ->
                    val format = if (state.audioOnly) {
                        FormatChoice.Audio("mp3")
                    } else {
                        state.selectedFormat
                    }
                    state.copy(fetchState = FetchState.Loaded(details), selectedFormat = format)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(fetchState = FetchState.Error(e.message ?: "fetch_failed"))
                }
            }
        }
    }

    fun clearFetchedInfo() {
        _uiState.update { it.copy(fetchState = FetchState.Idle) }
    }

    fun selectFormat(format: FormatChoice) {
        _uiState.update { it.copy(selectedFormat = format, audioOnly = format is FormatChoice.Audio) }
    }

    fun setAudioOnly(enabled: Boolean) {
        _uiState.update { state ->
            val format = if (enabled) {
                FormatChoice.Audio("mp3")
            } else if (state.selectedFormat is FormatChoice.Audio) {
                FormatChoice.Best()
            } else {
                state.selectedFormat
            }
            state.copy(audioOnly = enabled, selectedFormat = format)
        }
    }

    fun startDownload() {
        val state = _uiState.value
        val details = (state.fetchState as? FetchState.Loaded)?.details ?: return
        val format = if (state.audioOnly && state.selectedFormat !is FormatChoice.Audio) {
            FormatChoice.Audio("mp3")
        } else {
            state.selectedFormat
        }
        manager.startDownload(details, format)
        DownloadService.start(getApplication())
        _uiState.update { it.copy(fetchState = FetchState.Idle, urlText = "") }
    }

    fun pauseDownload(id: String) = manager.pause(id)
    fun resumeDownload(id: String) {
        manager.resume(id)
        DownloadService.start(getApplication())
    }
    fun retryDownload(id: String) {
        manager.retry(id)
        DownloadService.start(getApplication())
    }
    fun cancelDownload(id: String) = manager.cancel(id)
    fun dismissDownload(id: String) = manager.dismissFinished(id)

    fun openFile(record: DownloadRecord) {
        val path = record.filePath ?: return
        val file = File(path)
        if (!file.isFile) return
        val uri = FileProvider.getUriForFile(
            getApplication(), "com.amyrmo.ddl.fileprovider", file
        )
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase())
            ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        getApplication<Application>().startActivity(intent)
    }

    fun shareFile(record: DownloadRecord) {
        val path = record.filePath ?: return
        val file = File(path)
        if (!file.isFile) return
        val uri = FileProvider.getUriForFile(
            getApplication(), "com.amyrmo.ddl.fileprovider", file
        )
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase())
            ?: "*/*"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        getApplication<Application>().startActivity(chooser)
    }

    fun deleteHistoryItem(record: DownloadRecord) {
        viewModelScope.launch(Dispatchers.IO) {
            record.filePath?.let { File(it).takeIf { f -> f.isFile }?.delete() }
            historyDao.deleteById(record.id)
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) { historyDao.deleteAll() }
    }

    fun setDefaultQuality(choice: FormatChoice) {
        viewModelScope.launch { app.settingsStore.setDefaultQuality(choice) }
    }

    fun setAudioOnlyDefault(enabled: Boolean) {
        viewModelScope.launch { app.settingsStore.setAudioOnlyDefault(enabled) }
    }

    fun ytDlpVersion(): String? = engine.ytDlpVersion()

    suspend fun updateYtDlp(): String {
        return try {
            val status = engine.updateYtDlp()
            when (status) {
                com.yausername.youtubedl_android.YoutubeDL.UpdateStatus.DONE -> "updated"
                com.yausername.youtubedl_android.YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "up_to_date"
                else -> "unknown"
            }
        } catch (e: Exception) {
            "failed: ${e.message}"
        }
    }
}
