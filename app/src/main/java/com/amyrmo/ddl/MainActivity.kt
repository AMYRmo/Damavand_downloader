package com.amyrmo.ddl

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.amyrmo.ddl.ui.theme.paletteFor
import kotlinx.coroutines.launch
import com.amyrmo.ddl.ui.AppRoot
import com.amyrmo.ddl.ui.DownloadViewModel
import com.amyrmo.ddl.ui.Tab
import com.amyrmo.ddl.ui.theme.DdlColors
import com.amyrmo.ddl.ui.theme.DdlTheme
import com.amyrmo.ddl.util.LocaleHelper
import com.amyrmo.ddl.util.extractUrl

class MainActivity : ComponentActivity() {

    private val viewModel: DownloadViewModel by viewModels()

    private val permissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Best-effort: downloads work without notifications. */ }

    override fun attachBaseContext(newBase: Context) {
        // In-app language (Settings → Language).
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = (application as DdlApplication).settingsStore
        // Theme before the first frame (dark by default), then follow the
        // setting live. uiMode is in configChanges, so a system dark/light
        // switch arrives in onConfigurationChanged instead of a recreate.
        applyTheme(settings.theme.value)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                settings.theme.collect { applyTheme(it) }
            }
        }
        requestRuntimePermissions()
        // Only on a fresh start: v1.0.0 re-handled the same share intent on
        // every rotation / recreation and fetched the link again.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            DdlTheme {
                Surface(
                    color = DdlColors.Background,
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    AppRoot(viewModel = viewModel, onLanguageChanged = { recreate() })
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme((application as DdlApplication).settingsStore.theme.value)
    }

    private fun applyTheme(setting: String) {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val palette = paletteFor(setting, systemDark)
        DdlColors.palette = palette
        val bg = palette.background.toArgb()
        window.decorView.setBackgroundColor(bg)
        @Suppress("DEPRECATION")
        window.statusBarColor = bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = bg
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !palette.isDark
            isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10+ only allows reading the clipboard while focused.
        if (hasFocus) viewModel.checkClipboard()
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_SEND -> {
                // A shared .torrent file (1.3.0).
                if (intent.type?.startsWith("text/") != true) {
                    @Suppress("DEPRECATION")
                    val stream = intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
                    if (stream != null) viewModel.openTorrentFile(stream)
                    return
                }
                // EXTRA_TEXT may be a CharSequence and the type may carry a
                // charset ("text/plain; charset=utf-8"); v1.0.0 handled neither.
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                    ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
                val url = extractUrl(text) ?: return
                viewModel.openUrl(url)
            }
            Intent.ACTION_VIEW -> {
                // Deep link: ddl://download?url=<encoded link> (or any
                // ddl:// / http(s) link that carries a URL).
                val data = intent.data ?: return
                when (data.scheme?.lowercase()) {
                    // magnet: links from a browser or another app (1.3.0).
                    "magnet" -> {
                        viewModel.openUrl(data.toString())
                        return
                    }
                    // A .torrent file opened from a file manager / downloads.
                    "content", "file" -> {
                        viewModel.openTorrentFile(data)
                        return
                    }
                }
                val url = runCatching { data.getQueryParameter("url") }.getOrNull()
                    ?.let { extractUrl(it) }
                    ?: extractUrl(data.toString().removePrefix("ddl://"))
                    ?: return
                viewModel.openUrl(url)
            }
            ACTION_OPEN_DOWNLOADS -> viewModel.requestTab(Tab.HOME)
            ACTION_OPEN_PLAYER -> viewModel.requestTab(Tab.LIBRARY)
        }
    }

    private fun requestRuntimePermissions() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            // Android 8-9: saving into Download/ needs the storage
            // permission at runtime; v1.0.0 declared it but never asked.
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (wanted.isNotEmpty()) permissionRequest.launch(wanted.toTypedArray())
    }

    companion object {
        const val ACTION_OPEN_DOWNLOADS = "com.amyrmo.ddl.OPEN_DOWNLOADS"
        const val ACTION_OPEN_PLAYER = "com.amyrmo.ddl.OPEN_PLAYER"
    }
}
