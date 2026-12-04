package com.amyrmo.ddl

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.amyrmo.ddl.ui.DownloadViewModel
import com.amyrmo.ddl.ui.HomeScreen
import com.amyrmo.ddl.ui.SettingsScreen
import com.amyrmo.ddl.ui.theme.DdlTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DownloadViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notification is best-effort; downloads work without it. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        handleShareIntent(intent)
        setContent {
            DdlTheme {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "home") {
                    composable("home") {
                        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                        val active by viewModel.activeDownloads.collectAsStateWithLifecycle()
                        val history by viewModel.history.collectAsStateWithLifecycle()
                        HomeScreen(
                            uiState = uiState,
                            activeDownloads = active,
                            history = history,
                            onUrlChange = viewModel::onUrlChange,
                            onPaste = viewModel::pasteFromClipboard,
                            onFetch = viewModel::fetchInfo,
                            onClearFetched = viewModel::clearFetchedInfo,
                            onSelectFormat = viewModel::selectFormat,
                            onAudioOnlyChange = viewModel::setAudioOnly,
                            onDownload = viewModel::startDownload,
                            onPause = viewModel::pauseDownload,
                            onResume = viewModel::resumeDownload,
                            onRetry = viewModel::retryDownload,
                            onCancel = viewModel::cancelDownload,
                            onDismiss = viewModel::dismissDownload,
                            onOpenFile = viewModel::openFile,
                            onShareFile = viewModel::shareFile,
                            onDeleteHistory = viewModel::deleteHistoryItem,
                            onOpenSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        if (intent.type != "text/plain") return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        if (text.isEmpty()) return
        // A shared message may contain more than the link; take the first
        // http(s) URL, otherwise the whole text if it looks like a link.
        val url = Regex("""https?://\S+""").find(text)?.value ?: text
        viewModel.onSharedUrl(url)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
