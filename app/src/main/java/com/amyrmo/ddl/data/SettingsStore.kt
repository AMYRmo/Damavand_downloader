package com.amyrmo.ddl.data

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.amyrmo.ddl.model.FormatChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/** v1.0.0 kept two settings in DataStore; read once to migrate them. */
private val Context.legacyDataStore: DataStore<Preferences> by preferencesDataStore(name = "ddl_settings")

/**
 * User preferences. Backed by SharedPreferences (not DataStore) because the
 * engine reads them synchronously while building a yt-dlp request and the
 * Activity needs the app language before its first frame. Every value is
 * also exposed as a StateFlow for Compose.
 */
class SettingsStore(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun str(key: String, def: String) = MutableStateFlow(prefs.getString(key, def) ?: def)
    private fun bool(key: String, def: Boolean) = MutableStateFlow(prefs.getBoolean(key, def))
    private fun int(key: String, def: Int) = MutableStateFlow(prefs.getInt(key, def))

    private val _defaultQuality = MutableStateFlow(FormatChoice.fromKey(prefs.getString(K_QUALITY, "best")))
    val defaultQuality: StateFlow<FormatChoice> = _defaultQuality.asStateFlow()

    private val _audioOnlyDefault = bool(K_AUDIO_ONLY, false)
    val audioOnlyDefault: StateFlow<Boolean> = _audioOnlyDefault.asStateFlow()

    private val _maxConcurrent = MutableStateFlow(prefs.getInt(K_MAX_CONCURRENT, 2).coerceIn(1, MAX_CONCURRENT))
    val maxConcurrent: StateFlow<Int> = _maxConcurrent.asStateFlow()

    private val _subtitles = bool(K_SUBTITLES, false)
    val subtitles: StateFlow<Boolean> = _subtitles.asStateFlow()

    private val _subLangs = str(K_SUB_LANGS, "fa,en.*")
    val subLangs: StateFlow<String> = _subLangs.asStateFlow()

    private val _embedThumbnail = bool(K_EMBED_THUMB, false)
    val embedThumbnail: StateFlow<Boolean> = _embedThumbnail.asStateFlow()

    private val _embedMetadata = bool(K_EMBED_META, true)
    val embedMetadata: StateFlow<Boolean> = _embedMetadata.asStateFlow()

    private val _useAria2c = bool(K_ARIA2C, false)
    val useAria2c: StateFlow<Boolean> = _useAria2c.asStateFlow()

    private val _proxy = str(K_PROXY, "")
    val proxy: StateFlow<String> = _proxy.asStateFlow()

    private val _useBrowserCookies = bool(K_BROWSER_COOKIES, true)
    val useBrowserCookies: StateFlow<Boolean> = _useBrowserCookies.asStateFlow()

    private val _cookiesImported = bool(K_COOKIES_IMPORTED, false)
    val cookiesImported: StateFlow<Boolean> = _cookiesImported.asStateFlow()

    /** Sub-folder of the public Download folder ("D_DL" by default). */
    private val _folderName = str(K_FOLDER, DEFAULT_FOLDER)
    val folderName: StateFlow<String> = _folderName.asStateFlow()

    /** Optional SAF tree picked by the user; overrides [folderName] when set. */
    private val _treeUri = str(K_TREE_URI, "")
    val treeUri: StateFlow<String> = _treeUri.asStateFlow()

    private val _clipboardDetect = bool(K_CLIPBOARD, true)
    val clipboardDetect: StateFlow<Boolean> = _clipboardDetect.asStateFlow()

    /** "system", "fa" or "en". */
    private val _language = str(K_LANGUAGE, "system")
    val language: StateFlow<String> = _language.asStateFlow()

    private val _nightlyYtDlp = bool(K_NIGHTLY, false)
    val nightlyYtDlp: StateFlow<Boolean> = _nightlyYtDlp.asStateFlow()

    /** "dark" (default, the D_DL look), "light" or "system". */
    private val _theme = str(K_THEME, "dark")
    val theme: StateFlow<String> = _theme.asStateFlow()

    /** MP3 / M4A bitrate in kbit/s: 128, 192, 256 or 320. */
    private val _audioBitrate = int(K_AUDIO_BITRATE, 192)
    val audioBitrate: StateFlow<Int> = _audioBitrate.asStateFlow()

    /** Prefer H.264 (AVC) video so files play on every phone/TV. */
    private val _preferH264 = bool(K_PREFER_H264, true)
    val preferH264: StateFlow<Boolean> = _preferH264.asStateFlow()

    // ---- torrents (1.3.0) ----

    /** Max torrent download / upload speed in KB/s; 0 = unlimited. */
    private val _torrentMaxDown = int(K_T_MAX_DOWN, 0)
    val torrentMaxDown: StateFlow<Int> = _torrentMaxDown.asStateFlow()
    private val _torrentMaxUp = int(K_T_MAX_UP, 0)
    val torrentMaxUp: StateFlow<Int> = _torrentMaxUp.asStateFlow()

    /** Keep uploading after the download is done (off: stop when done). */
    private val _torrentSeed = bool(K_T_SEED, false)
    val torrentSeed: StateFlow<Boolean> = _torrentSeed.asStateFlow()

    /** Torrents only run on Wi-Fi / unmetered networks. */
    private val _torrentWifiOnly = bool(K_T_WIFI, false)
    val torrentWifiOnly: StateFlow<Boolean> = _torrentWifiOnly.asStateFlow()

    private val _torrentDht = bool(K_T_DHT, true)
    val torrentDht: StateFlow<Boolean> = _torrentDht.asStateFlow()

    fun setTorrentMaxDown(kb: Int) = putInt(K_T_MAX_DOWN, kb.coerceAtLeast(0), _torrentMaxDown)
    fun setTorrentMaxUp(kb: Int) = putInt(K_T_MAX_UP, kb.coerceAtLeast(0), _torrentMaxUp)
    fun setTorrentSeed(v: Boolean) = putBool(K_T_SEED, v, _torrentSeed)
    fun setTorrentWifiOnly(v: Boolean) = putBool(K_T_WIFI, v, _torrentWifiOnly)
    fun setTorrentDht(v: Boolean) = putBool(K_T_DHT, v, _torrentDht)

    private fun putInt(key: String, v: Int, flow: MutableStateFlow<Int>) {
        prefs.edit().putInt(key, v).apply()
        flow.value = v
    }

    fun setDefaultQuality(choice: FormatChoice) {
        prefs.edit().putString(K_QUALITY, choice.key).apply()
        _defaultQuality.value = choice
    }

    fun setAudioOnlyDefault(v: Boolean) = putBool(K_AUDIO_ONLY, v, _audioOnlyDefault)
    fun setMaxConcurrent(v: Int) {
        val n = v.coerceIn(1, MAX_CONCURRENT)
        prefs.edit().putInt(K_MAX_CONCURRENT, n).apply()
        _maxConcurrent.value = n
    }
    fun setSubtitles(v: Boolean) = putBool(K_SUBTITLES, v, _subtitles)
    fun setSubLangs(v: String) = putStr(K_SUB_LANGS, v.trim(), _subLangs)
    fun setEmbedThumbnail(v: Boolean) = putBool(K_EMBED_THUMB, v, _embedThumbnail)
    fun setEmbedMetadata(v: Boolean) = putBool(K_EMBED_META, v, _embedMetadata)
    fun setUseAria2c(v: Boolean) = putBool(K_ARIA2C, v, _useAria2c)
    fun setProxy(v: String) = putStr(K_PROXY, v.trim(), _proxy)
    fun setUseBrowserCookies(v: Boolean) = putBool(K_BROWSER_COOKIES, v, _useBrowserCookies)
    fun setCookiesImported(v: Boolean) = putBool(K_COOKIES_IMPORTED, v, _cookiesImported)
    fun setFolderName(v: String) {
        val clean = sanitizeFolder(v)
        putStr(K_FOLDER, clean, _folderName)
    }
    fun setTreeUri(v: String) = putStr(K_TREE_URI, v, _treeUri)
    fun setClipboardDetect(v: Boolean) = putBool(K_CLIPBOARD, v, _clipboardDetect)
    fun setLanguage(v: String) {
        // commit(), not apply(): the Activity is recreated right after and
        // reads the value synchronously in attachBaseContext.
        prefs.edit().putString(K_LANGUAGE, v).commit()
        _language.value = v
    }
    fun setNightlyYtDlp(v: Boolean) = putBool(K_NIGHTLY, v, _nightlyYtDlp)
    fun setTheme(v: String) = putStr(K_THEME, if (v in THEMES) v else "dark", _theme)
    fun setAudioBitrate(v: Int) {
        val b = if (v in AUDIO_BITRATES) v else 192
        prefs.edit().putInt(K_AUDIO_BITRATE, b).apply()
        _audioBitrate.value = b
    }
    fun setPreferH264(v: Boolean) = putBool(K_PREFER_H264, v, _preferH264)

    private fun putBool(key: String, v: Boolean, flow: MutableStateFlow<Boolean>) {
        prefs.edit().putBoolean(key, v).apply()
        flow.value = v
    }

    private fun putStr(key: String, v: String, flow: MutableStateFlow<String>) {
        prefs.edit().putString(key, v).apply()
        flow.value = v
    }

    /** Copies the v1.0.0 DataStore values once, so an update keeps the user's choices. */
    suspend fun migrateFromDataStore() {
        if (prefs.getBoolean(K_MIGRATED, false)) return
        try {
            val old = context.legacyDataStore.data.first()
            old[stringPreferencesKey("default_quality")]?.let { setDefaultQuality(FormatChoice.fromKey(it)) }
            old[booleanPreferencesKey("audio_only_default")]?.let { setAudioOnlyDefault(it) }
        } catch (_: Exception) {
            // Nothing to migrate (fresh install) or unreadable: keep defaults.
        }
        prefs.edit().putBoolean(K_MIGRATED, true).apply()
    }

    companion object {
        const val PREFS_NAME = "ddl_prefs"
        const val DEFAULT_FOLDER = "D_DL"
        const val K_LANGUAGE = "language"
        const val MAX_CONCURRENT = 5
        val THEMES = listOf("dark", "light", "system")
        val AUDIO_BITRATES = listOf(128, 192, 256, 320)

        private const val K_QUALITY = "default_quality"
        private const val K_AUDIO_ONLY = "audio_only_default"
        private const val K_MAX_CONCURRENT = "max_concurrent"
        private const val K_SUBTITLES = "subtitles"
        private const val K_SUB_LANGS = "sub_langs"
        private const val K_EMBED_THUMB = "embed_thumbnail"
        private const val K_EMBED_META = "embed_metadata"
        private const val K_ARIA2C = "aria2c"
        private const val K_PROXY = "proxy"
        private const val K_BROWSER_COOKIES = "browser_cookies"
        private const val K_COOKIES_IMPORTED = "cookies_imported"
        private const val K_FOLDER = "folder_name"
        private const val K_TREE_URI = "tree_uri"
        private const val K_CLIPBOARD = "clipboard_detect"
        private const val K_NIGHTLY = "nightly_ytdlp"
        private const val K_THEME = "theme"
        private const val K_AUDIO_BITRATE = "audio_bitrate"
        private const val K_PREFER_H264 = "prefer_h264"
        private const val K_MIGRATED = "migrated_from_datastore"
        private const val K_T_MAX_DOWN = "torrent_max_down_kb"
        private const val K_T_MAX_UP = "torrent_max_up_kb"
        private const val K_T_SEED = "torrent_seed"
        private const val K_T_WIFI = "torrent_wifi_only"
        private const val K_T_DHT = "torrent_dht"

        /** Speed-limit presets in KB/s (0 = unlimited). */
        val TORRENT_SPEEDS = listOf(0, 256, 512, 1024, 2048, 5120, 10240)

        fun sanitizeFolder(v: String): String =
            v.trim().replace(Regex("""[\\:*?"<>|]"""), "").trim('/').replace(Regex("/+"), "/")
                .ifBlank { DEFAULT_FOLDER }

        /** Synchronous read for attachBaseContext (before the Application is ready). */
        fun readLanguage(context: Context): String =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(K_LANGUAGE, "system") ?: "system"
    }
}
