package com.amyrmo.ddl.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.amyrmo.ddl.R
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.ui.theme.DdlColors

/**
 * Four tabs in a bottom bar (Home / Search / Browser / Library); Settings
 * and the player are pushed on top. Kept deliberately small and tidy.
 */
@Composable
fun AppRoot(
    viewModel: DownloadViewModel,
    navController: NavHostController = rememberNavController(),
    onLanguageChanged: () -> Unit
) {
    val context = LocalContext.current
    val webView = remember { createBrowserWebView(context) }
    // Free the WebView with the Activity (1.2.0 never destroyed it, so each
    // language switch leaked a WebView holding the old Activity).
    DisposableEffect(webView) {
        onDispose {
            runCatching {
                (webView.parent as? android.view.ViewGroup)?.removeView(webView)
                webView.destroy()
            }
        }
    }
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    val active by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val runningCount = active.count { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED }

    LaunchedEffect(Unit) {
        viewModel.navigate.collect { t ->
            if (t != null) {
                tab = t
                if (navController.currentDestination?.route != "tabs") navController.popBackStack("tabs", false)
                viewModel.consumeNavigation()
            }
        }
    }
    val msgQueued = stringResource(R.string.msg_queued)
    val msgCookiesOk = stringResource(R.string.msg_cookies_imported)
    val msgCookiesBad = stringResource(R.string.msg_cookies_failed)
    val msgCookiesCleared = stringResource(R.string.msg_cookies_cleared)
    val msgTorrentExists = stringResource(R.string.msg_torrent_exists)
    LaunchedEffect(Unit) {
        viewModel.messages.collect { m ->
            val text = when (m) {
                "queued" -> msgQueued
                "cookies_imported" -> msgCookiesOk
                "cookies_failed" -> msgCookiesBad
                "cookies_cleared" -> msgCookiesCleared
                "torrent_exists" -> msgTorrentExists
                else -> m
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    NavHost(navController = navController, startDestination = "tabs") {
        composable("tabs") {
            Scaffold(
                containerColor = DdlColors.Background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar(containerColor = DdlColors.Surface, contentColor = DdlColors.TextSecondary) {
                        TabItem(Tab.HOME, tab, Icons.Default.Download, stringResource(R.string.tab_home), runningCount) { tab = it }
                        TabItem(Tab.SEARCH, tab, Icons.Default.Search, stringResource(R.string.tab_search)) { tab = it }
                        TabItem(Tab.BROWSER, tab, Icons.Default.Language, stringResource(R.string.tab_browser)) { tab = it }
                        TabItem(Tab.LIBRARY, tab, Icons.Default.VideoLibrary, stringResource(R.string.tab_library)) { tab = it }
                    }
                }
            ) { padding ->
                Box(Modifier.padding(padding).fillMaxSize()) {
                    when (tab) {
                        Tab.HOME -> HomeScreen(viewModel, onOpenSettings = { navController.navigate("settings") })
                        Tab.SEARCH -> SearchScreen(viewModel)
                        Tab.BROWSER -> BrowserScreen(
                            webView,
                            onDownload = viewModel::downloadFromBrowser,
                            onTorrentFile = viewModel::openTorrentUrl
                        )
                        Tab.LIBRARY -> LibraryScreen(viewModel, onPlay = { id -> navController.navigate("player/$id") })
                    }
                }
            }
        }
        composable("settings") {
            SettingsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onLanguageChanged = onLanguageChanged
            )
        }
        composable("player/{id}") { entry ->
            PlayerScreen(
                recordId = entry.arguments?.getString("id").orEmpty(),
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.TabItem(
    me: Tab,
    current: Tab,
    icon: ImageVector,
    label: String,
    badge: Int = 0,
    onSelect: (Tab) -> Unit
) {
    NavigationBarItem(
        selected = current == me,
        onClick = { onSelect(me) },
        icon = {
            if (badge > 0) {
                BadgedBox(badge = { Badge(containerColor = DdlColors.AccentRed, contentColor = DdlColors.OnAccent) { Text(badge.toString()) } }) {
                    Icon(icon, contentDescription = label)
                }
            } else {
                Icon(icon, contentDescription = label)
            }
        },
        label = { Text(label) },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = DdlColors.AccentRed,
            selectedTextColor = DdlColors.TextPrimary,
            indicatorColor = DdlColors.SurfaceRaised,
            unselectedIconColor = DdlColors.TextSecondary,
            unselectedTextColor = DdlColors.TextSecondary
        )
    )
}
