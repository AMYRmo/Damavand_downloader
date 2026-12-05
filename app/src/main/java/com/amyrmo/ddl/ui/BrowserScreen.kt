@file:OptIn(ExperimentalLayoutApi::class)

package com.amyrmo.ddl.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.amyrmo.ddl.R
import com.amyrmo.ddl.ui.theme.DdlColors

private data class QuickSite(val name: String, val url: String, val mark: String)

private val quickSites = listOf(
    QuickSite("YouTube", "https://m.youtube.com", "YT"),
    QuickSite("Instagram", "https://www.instagram.com", "IG"),
    QuickSite("TikTok", "https://www.tiktok.com", "TT"),
    QuickSite("X", "https://x.com", "X"),
    QuickSite("Facebook", "https://m.facebook.com", "f"),
    QuickSite("SoundCloud", "https://m.soundcloud.com", "SC"),
    QuickSite("Aparat", "https://www.aparat.com", "آ"),
    QuickSite("Vimeo", "https://vimeo.com", "V"),
    QuickSite("Twitch", "https://m.twitch.tv", "TW"),
    QuickSite("Reddit", "https://www.reddit.com", "R"),
    QuickSite("Dailymotion", "https://www.dailymotion.com", "D"),
    QuickSite("Google", "https://www.google.com", "G")
)

/** One WebView for the whole app session, so switching tabs keeps the page. */
@SuppressLint("SetJavaScriptEnabled")
fun createBrowserWebView(context: Context): WebView = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.mediaPlaybackRequiresUserGesture = true
    settings.loadWithOverviewMode = true
    settings.useWideViewPort = true
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    setBackgroundColor(DdlColors.Background.toArgb())
}

/**
 * Built-in browser: quick site links, an address bar (also searches), and a
 * floating Download button that sends the current page to the URL card.
 * Direct file links the page tries to download are sent there too.
 */
@Composable
fun BrowserScreen(
    webView: WebView,
    onDownload: (String) -> Unit,
    onTorrentFile: (url: String, userAgent: String?) -> Unit
) {
    val focus = LocalFocusManager.current
    var address by remember { mutableStateOf(webView.url ?: "") }
    var currentUrl by remember { mutableStateOf(webView.url) }
    var progress by remember { mutableFloatStateOf(0f) }
    var canBack by remember { mutableStateOf(webView.canGoBack()) }
    var canForward by remember { mutableStateOf(webView.canGoForward()) }
    var showHome by remember { mutableStateOf(webView.url == null) }

    DisposableEffect(webView) {
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme ?: return false
                // Magnet links on torrent sites open the torrent preview (1.3.0).
                if (scheme.equals("magnet", ignoreCase = true)) {
                    onDownload(request.url.toString())
                    return true
                }
                // Keep http(s) inside; ignore intent:// and app deep links.
                return scheme != "http" && scheme != "https"
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                currentUrl = url
                address = url ?: ""
                canBack = view.canGoBack()
                canForward = view.canGoForward()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                // Single-page sites (YouTube, Instagram) change the URL without a page load.
                currentUrl = url
                address = url ?: ""
                canBack = view.canGoBack()
                canForward = view.canGoForward()
            }

            override fun onPageFinished(view: WebView, url: String?) {
                currentUrl = url
                canBack = view.canGoBack()
                canForward = view.canGoForward()
                CookieManager.getInstance().flush()
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress = newProgress / 100f
            }
        }
        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val isTorrent = mimeType?.startsWith("application/x-bittorrent") == true ||
                url.substringBefore('?').endsWith(".torrent", ignoreCase = true) ||
                contentDisposition?.contains(".torrent", ignoreCase = true) == true
            when {
                isTorrent && (url.startsWith("http://") || url.startsWith("https://")) -> onTorrentFile(url, userAgent)
                // blob: / data: links cannot be fetched by yt-dlp.
                url.startsWith("http://") || url.startsWith("https://") -> onDownload(url)
            }
        }
        onDispose { }
    }

    fun load(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains('.') && !t.contains(' ') -> "https://$t"
            else -> "https://www.google.com/search?q=" + Uri.encode(t)
        }
        showHome = false
        focus.clearFocus()
        webView.loadUrl(url)
    }

    BackHandler(enabled = !showHome) {
        if (webView.canGoBack()) webView.goBack() else showHome = true
    }

    Column(Modifier.fillMaxSize().background(DdlColors.Background)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (webView.canGoBack()) webView.goBack() else showHome = true },
                enabled = canBack || !showHome
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = DdlColors.TextPrimary)
            }
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                singleLine = true,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.browser_hint), color = DdlColors.TextDisabled, maxLines = 1) },
                textStyle = MaterialTheme.typography.bodyMedium.merge(TextStyle(textDirection = TextDirection.Ltr)),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { load(address) }),
                shape = RoundedCornerShape(16.dp),
                colors = ddlFieldColors()
            )
            IconButton(onClick = { webView.goForward() }, enabled = canForward) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.forward), tint = DdlColors.TextPrimary)
            }
            IconButton(onClick = { if (showHome) showHome = currentUrl == null else webView.reload() }) {
                Icon(Icons.Default.Refresh, stringResource(R.string.reload), tint = DdlColors.TextSecondary)
            }
            IconButton(onClick = { showHome = true }) {
                Icon(Icons.Default.Apps, stringResource(R.string.quick_links), tint = DdlColors.TextSecondary)
            }
        }
        if (!showHome && progress in 0.01f..0.99f) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = DdlColors.AccentRed,
                trackColor = DdlColors.Outline
            )
        }
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = {
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    webView
                },
                modifier = Modifier.fillMaxSize()
            )
            if (showHome) {
                QuickLinks(onOpen = { load(it) })
            } else {
                val u = currentUrl
                if (u != null && u.startsWith("http")) {
                    ExtendedFloatingActionButton(
                        onClick = { onDownload(u) },
                        icon = { Icon(Icons.Default.Download, null) },
                        text = { Text(stringResource(R.string.download)) },
                        containerColor = DdlColors.AccentRed,
                        contentColor = DdlColors.OnAccent,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickLinks(onOpen: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(DdlColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionHeader(title = stringResource(R.string.quick_links))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            quickSites.forEach { site ->
                Column(
                    Modifier
                        .width(72.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpen(site.url) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Neutral monograms: Damavand Red stays the only accent.
                    Box(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(DdlColors.SurfaceRaised)
                            .border(1.dp, DdlColors.Outline, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(site.mark, color = DdlColors.TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(site.name, style = MaterialTheme.typography.labelMedium, color = DdlColors.TextSecondary, maxLines = 1)
                }
            }
        }
        Text(stringResource(R.string.browser_tip), style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
    }
}
