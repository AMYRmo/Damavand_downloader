@file:OptIn(ExperimentalLayoutApi::class)

package com.amyrmo.ddl.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrmo.ddl.R
import com.amyrmo.ddl.data.EngineState
import com.amyrmo.ddl.data.ErrorClassifier
import com.amyrmo.ddl.data.ErrorKind
import com.amyrmo.ddl.util.TitleFallback
import com.amyrmo.ddl.data.SettingsStore
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.model.FetchResult
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.PlaylistEntry
import com.amyrmo.ddl.model.TorrentFileEntry
import com.amyrmo.ddl.model.TorrentMeta
import com.amyrmo.ddl.model.TorrentPhase
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.ui.theme.DdlColors
import com.amyrmo.ddl.util.formatDuration
import com.amyrmo.ddl.util.formatEta
import com.amyrmo.ddl.util.formatFileSize
import com.amyrmo.ddl.util.formatPercent
import com.amyrmo.ddl.util.ltr

/**
 * Home: the glass URL card on top (paste / share / clipboard link → info →
 * quality → download, or a playlist/channel with per-item selection), then
 * the download queue. Library, search and browser live in the bottom bar.
 */
@Composable
fun HomeScreen(viewModel: DownloadViewModel, onOpenSettings: () -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val active by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val engineState by viewModel.engineState.collectAsStateWithLifecycle()
    val playlist = ((uiState.fetchState as? FetchState.Loaded)?.result as? FetchResult.Playlist)
    val torrent = ((uiState.fetchState as? FetchState.Loaded)?.result as? FetchResult.Torrent)?.meta
    var cancelTorrent by remember { mutableStateOf<ActiveDownload?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DdlColors.Background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenTitle(title = "D_DL", subtitle = stringResource(R.string.app_tagline)) {
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Settings, stringResource(R.string.settings), tint = DdlColors.TextSecondary)
                }
            }
        }

        uiState.clipboardLink?.let { link ->
            item(key = "clip") {
                ClipboardBanner(
                    link = link,
                    onAccept = viewModel::acceptClipboardLink,
                    onDismiss = viewModel::dismissClipboardLink
                )
            }
        }

        item(key = "card") {
            GlassDownloadCard(uiState = uiState, engineState = engineState, viewModel = viewModel)
        }

        if (playlist != null) {
            val available = playlist.entries.count { it.problem == null }
            item(key = "pl-header") {
                val allSelected = available > 0 && uiState.selectedEntries.size >= available
                SectionHeader(
                    title = stringResource(R.string.playlist_items, playlist.entries.size),
                    actionLabel = when {
                        available == 0 -> null
                        allSelected -> stringResource(R.string.select_none)
                        else -> stringResource(R.string.select_all)
                    },
                    onAction = { viewModel.setAllEntries(!allSelected) }
                )
            }
            if (uiState.probingPlaylist || available < playlist.entries.size) {
                item(key = "pl-summary") {
                    PlaylistProbeSummary(playlist, uiState.probingPlaylist)
                }
            }
            items(playlist.entries, key = { "pl-" + it.url }) { entry ->
                PlaylistEntryRow(
                    entry = entry,
                    checked = entry.url in uiState.selectedEntries,
                    onToggle = { viewModel.toggleEntry(entry.url) }
                )
            }
        }

        if (torrent != null) {
            item(key = "t-header") {
                val allSelected = uiState.selectedFiles.size == torrent.files.size
                SectionHeader(
                    title = stringResource(R.string.torrent_files, torrent.files.size),
                    actionLabel = stringResource(if (allSelected) R.string.select_none else R.string.select_all),
                    onAction = { viewModel.setAllTorrentFiles(!allSelected) }
                )
            }
            items(torrent.files, key = { "tf-" + it.index }) { file ->
                TorrentFileRow(
                    file = file,
                    checked = file.index in uiState.selectedFiles,
                    onToggle = { viewModel.toggleTorrentFile(file.index) }
                )
            }
        }

        if (active.isNotEmpty()) {
            item(key = "q-header") {
                SectionHeader(
                    title = stringResource(R.string.section_active),
                    badge = active.count { it.status == DownloadStatus.RUNNING }.takeIf { it > 0 }?.toString(),
                    actionLabel = if (active.any { it.status == DownloadStatus.COMPLETED }) {
                        stringResource(R.string.clear_finished)
                    } else {
                        null
                    },
                    onAction = viewModel::clearFinished,
                    secondaryLabel = if (active.any { it.status == DownloadStatus.FAILED }) {
                        stringResource(R.string.clear_failed)
                    } else {
                        null
                    },
                    onSecondary = viewModel::clearFailed
                )
            }
            items(queueRows(active), key = { it.key }) { row ->
                if (row is QueueRow.Group) {
                    FailedBatchCard(row, onRemove = { viewModel.dismissDownloads(row.items.map { it.id }) })
                    return@items
                }
                val item = (row as QueueRow.Single).item
                ActiveDownloadRow(
                    item = item,
                    onPause = { viewModel.pauseDownload(item.id) },
                    onResume = { viewModel.resumeDownload(item.id) },
                    onRetry = { viewModel.retryDownload(item.id) },
                    onCancel = {
                        // A torrent asks whether to keep the finished files.
                        if (item.isTorrent && !item.seeding && item.doneBytes > 0) {
                            cancelTorrent = item
                        } else {
                            viewModel.cancelDownload(item.id)
                        }
                    },
                    onDismiss = { viewModel.dismissDownload(item.id) }
                )
            }
        } else if (playlist == null && torrent == null) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Default.Download,
                    title = stringResource(R.string.queue_empty_title),
                    hint = stringResource(R.string.queue_empty_hint)
                )
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }

    cancelTorrent?.let { item ->
        AlertDialog(
            onDismissRequest = { cancelTorrent = null },
            title = { Text(stringResource(R.string.torrent_remove_title)) },
            text = { Text(stringResource(R.string.torrent_remove_body, item.title)) },
            confirmButton = {
                TextButton(onClick = {
                    cancelTorrent = null
                    viewModel.cancelDownload(item.id, keepFiles = false)
                }) { Text(stringResource(R.string.torrent_remove_delete), color = DdlColors.AccentRed) }
            },
            dismissButton = {
                TextButton(onClick = {
                    cancelTorrent = null
                    viewModel.cancelDownload(item.id, keepFiles = true)
                }) { Text(stringResource(R.string.torrent_remove_keep)) }
            },
            containerColor = DdlColors.SurfaceRaised
        )
    }
}

@Composable
private fun ClipboardBanner(link: String, onAccept: () -> Unit, onDismiss: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .clickable(onClick = onAccept)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Link, contentDescription = null, tint = DdlColors.AccentRed)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.clipboard_detected),
                style = MaterialTheme.typography.titleSmall,
                color = DdlColors.TextPrimary
            )
            Text(
                ltr(link),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onAccept) { Text(stringResource(R.string.fetch_short), color = DdlColors.AccentRed) }
        IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Close, stringResource(R.string.dismiss), tint = DdlColors.TextSecondary)
        }
    }
}

/**
 * The main download card — the ONLY glass surface in the app.
 * Frosted fill, hairline luminous top edge, faint red ambient shadow.
 */
@Composable
private fun GlassDownloadCard(uiState: HomeUiState, engineState: EngineState, viewModel: DownloadViewModel) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 24.dp,
                shape = RoundedCornerShape(24.dp),
                ambientColor = DdlColors.AccentRed.copy(alpha = 0.10f),
                spotColor = DdlColors.AccentRed.copy(alpha = 0.08f)
            )
            .clip(RoundedCornerShape(24.dp))
            .background(DdlColors.GlassFill.copy(alpha = DdlColors.palette.glassFillAlpha))
            .border(1.dp, DdlColors.GlassHighlight.copy(alpha = DdlColors.palette.glassBorderAlpha), RoundedCornerShape(24.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(DdlColors.GlassHighlight.copy(alpha = DdlColors.palette.glassEdgeAlpha))
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = uiState.urlText,
                onValueChange = viewModel::onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.url_hint), color = DdlColors.TextDisabled) },
                trailingIcon = {
                    if (uiState.urlText.isNotEmpty()) {
                        IconButton(onClick = viewModel::clearFetchedInfo, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, stringResource(R.string.clear), tint = DdlColors.TextSecondary)
                        }
                    } else {
                        IconButton(onClick = viewModel::pasteFromClipboard, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.ContentPaste, stringResource(R.string.paste), tint = DdlColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                // Links are always left-to-right, even in the Persian UI.
                textStyle = MaterialTheme.typography.bodyLarge.merge(TextStyle(textDirection = TextDirection.Ltr)),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { viewModel.fetchInfo() }),
                shape = RoundedCornerShape(16.dp),
                colors = ddlFieldColors()
            )

            when (val state = uiState.fetchState) {
                is FetchState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = DdlColors.AccentRed, strokeWidth = 2.dp)
                        Text(
                            text = stringResource(
                                when {
                                    state.torrent -> R.string.torrent_fetching
                                    engineState is EngineState.Starting -> R.string.engine_starting
                                    else -> R.string.fetching
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DdlColors.TextSecondary
                        )
                    }
                }
                is FetchState.Error -> {
                    // Friendly text (1.3.1 showed raw yt-dlp / socket errors),
                    // the raw one under Details, Retry only when it can help.
                    ErrorBlock(
                        message = state.message,
                        onRetry = viewModel::retryFetch,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        maxLines = 4
                    )
                }
                is FetchState.Loaded -> when (val r = state.result) {
                    is FetchResult.Single -> {
                        VideoInfoBlock(details = r.details)
                        QualityPicker(
                            selected = uiState.selectedFormat,
                            audioOnly = uiState.audioOnly,
                            heights = r.details.heights,
                            sizes = r.details.sizeByHeight,
                            audioSize = r.details.audioSize,
                            durationSec = r.details.durationSec,
                            onSelectFormat = viewModel::selectFormat,
                            onAudioOnlyChange = viewModel::setAudioOnly
                        )
                        DownloadButton(text = stringResource(R.string.download), enabled = true, onClick = viewModel::startDownload)
                    }
                    is FetchResult.Playlist -> {
                        PlaylistInfoBlock(r)
                        QualityPicker(
                            selected = uiState.selectedFormat,
                            audioOnly = uiState.audioOnly,
                            // One preset for the whole batch (yt-dlp falls back
                            // to the nearest lower quality per video).
                            heights = PLAYLIST_HEIGHTS,
                            sizes = emptyMap(),
                            audioSize = null,
                            durationSec = 0,
                            onSelectFormat = viewModel::selectFormat,
                            onAudioOnlyChange = viewModel::setAudioOnly
                        )
                        DownloadButton(
                            text = stringResource(R.string.download_selected, uiState.selectedEntries.size),
                            enabled = uiState.selectedEntries.isNotEmpty(),
                            onClick = viewModel::startDownload
                        )
                    }
                    is FetchResult.Torrent -> {
                        val selectedSize = r.meta.files.filter { it.index in uiState.selectedFiles }.sumOf { it.size }
                        TorrentInfoBlock(r.meta, selectedSize, uiState.selectedFiles.size)
                        DownloadButton(
                            text = stringResource(R.string.torrent_download_selected, uiState.selectedFiles.size) +
                                (formatFileSize(selectedSize).takeIf { it.isNotEmpty() }?.let { " · " + ltr(it) } ?: ""),
                            enabled = uiState.selectedFiles.isNotEmpty(),
                            onClick = viewModel::startDownload
                        )
                    }
                }
                is FetchState.Idle -> {
                    Button(
                        onClick = viewModel::fetchInfo,
                        enabled = uiState.urlText.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ddlSecondaryButtonColors()
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.fetch_info), style = MaterialTheme.typography.labelLarge)
                    }
                    // Torrents (1.3.0): a magnet link goes in the box above;
                    // a .torrent file is picked here.
                    val pickTorrent = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
                        if (uri != null) viewModel.openTorrentFile(uri)
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                pickTorrent.launch(arrayOf("application/x-bittorrent", "application/octet-stream", "*/*"))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, tint = DdlColors.TextSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.torrent_open_file), color = DdlColors.TextSecondary)
                    }
                    when (engineState) {
                        is EngineState.Starting -> Text(
                            stringResource(R.string.engine_starting),
                            style = MaterialTheme.typography.bodySmall,
                            color = DdlColors.TextDisabled
                        )
                        is EngineState.Failed -> Text(
                            stringResource(R.string.engine_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = DdlColors.AccentRed
                        )
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ddlPrimaryButtonColors()
    ) {
        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun VideoInfoBlock(details: VideoDetails) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (details.thumbnailUrl != null) {
            Thumb(
                url = details.thumbnailUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
                placeholder = Icons.Default.VideoLibrary,
                badge = details.durationSec.takeIf { it > 0 }?.let { formatDuration(it) },
                radius = 16
            )
        }
        Text(
            text = details.title,
            style = MaterialTheme.typography.titleMedium,
            color = DdlColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val meta = buildList {
            details.uploader?.takeIf { it.isNotBlank() }?.let { add(it) }
            details.extractor?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("  ·  ")
        if (meta.isNotEmpty()) {
            Text(meta, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (details.isLive) {
            Text(stringResource(R.string.live_warning), style = MaterialTheme.typography.bodySmall, color = DdlColors.AccentRed)
        }
    }
}

@Composable
private fun PlaylistInfoBlock(p: FetchResult.Playlist) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Thumb(
            url = p.entries.firstOrNull()?.thumbnailUrl,
            modifier = Modifier.size(64.dp),
            placeholder = Icons.AutoMirrored.Filled.PlaylistPlay
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, style = MaterialTheme.typography.titleMedium, color = DdlColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(p.uploader, stringResource(R.string.playlist_count, p.entries.size)).joinToString("  ·  "),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QualityPicker(
    selected: FormatChoice,
    audioOnly: Boolean,
    heights: List<Int>,
    sizes: Map<Int, Long>,
    audioSize: Long?,
    durationSec: Int,
    onSelectFormat: (FormatChoice) -> Unit,
    onAudioOnlyChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!audioOnly) {
            Text(stringResource(R.string.quality), style = MaterialTheme.typography.titleSmall, color = DdlColors.TextPrimary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DdlChip(
                    text = stringResource(R.string.quality_best),
                    selected = selected is FormatChoice.Best,
                    onClick = { onSelectFormat(FormatChoice.Best()) }
                )
                // Only the heights this video really has (v1.0.0 always
                // offered 2160p..360p, even for a 480p clip).
                // Up to 8K (4320p) when the video has it.
                for (h in heights.filter { it >= 144 }.distinct()) {
                    val size = sizes[h]?.let { formatFileSize(it) }
                    DdlChip(
                        text = if (size.isNullOrEmpty()) "${h}p" else ltr("${h}p · $size"),
                        selected = (selected as? FormatChoice.VideoHeight)?.height == h,
                        onClick = { onSelectFormat(FormatChoice.VideoHeight(h)) }
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.audio_only),
                style = MaterialTheme.typography.bodyMedium,
                color = DdlColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = audioOnly, onCheckedChange = onAudioOnlyChange, colors = ddlSwitchColors())
        }
        if (audioOnly) {
            val audio = selected as? FormatChoice.Audio ?: FormatChoice.Audio("mp3")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (audioFormat in listOf("mp3", "m4a")) {
                    DdlChip(
                        text = audioFormat.uppercase(),
                        selected = audio.audioFormat == audioFormat,
                        onClick = { onSelectFormat(audio.copy(audioFormat = audioFormat)) }
                    )
                }
            }
            Text(stringResource(R.string.audio_bitrate), style = MaterialTheme.typography.titleSmall, color = DdlColors.TextPrimary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (kbps in SettingsStore.AUDIO_BITRATES) {
                    // Size estimate from duration x bitrate (CBR), like Snaptube.
                    val est = if (durationSec > 0) formatFileSize(durationSec.toLong() * kbps * 1000 / 8) else ""
                    DdlChip(
                        text = if (est.isEmpty()) "${kbps}k" else ltr("${kbps}k · ~$est"),
                        selected = audio.bitrate == kbps,
                        onClick = { onSelectFormat(audio.copy(bitrate = kbps)) }
                    )
                }
            }
        }
    }
}

private val PLAYLIST_HEIGHTS = listOf(4320, 2160, 1440, 1080, 720, 480, 360, 240, 144)

@Composable
private fun PlaylistEntryRow(entry: PlaylistEntry, checked: Boolean, onToggle: () -> Unit) {
    val blocked = entry.problem != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .clickable(enabled = !blocked, onClick = onToggle)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked && !blocked,
            enabled = !blocked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = DdlColors.AccentRed,
                uncheckedColor = DdlColors.TextSecondary,
                checkmarkColor = DdlColors.OnAccent
            )
        )
        Thumb(
            url = entry.thumbnailUrl,
            modifier = Modifier
                .width(96.dp)
                .aspectRatio(16f / 9f),
            placeholder = Icons.Default.VideoLibrary,
            badge = entry.durationSec.takeIf { it > 0 }?.let { formatDuration(it) }
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (blocked) DdlColors.TextDisabled else DdlColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            entry.uploader?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            entry.problem?.let { p ->
                val drm = ErrorClassifier.classify(p) == ErrorKind.DRM
                Text(
                    if (drm) stringResource(R.string.entry_drm) else stringResource(R.string.entry_unavailable),
                    style = MaterialTheme.typography.labelSmall,
                    color = DdlColors.AccentRed
                )
            }
        }
    }
}

@Composable
private fun ActiveDownloadRow(
    item: ActiveDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(
                url = item.thumbnailUrl,
                modifier = Modifier.size(56.dp),
                placeholder = if (item.isTorrent) Icons.Default.Hub else Icons.Default.Download
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    displayTitle(item.title, item.url),
                    style = MaterialTheme.typography.titleSmall,
                    color = DdlColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    statusLine(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = DdlColors.TextSecondary,
                    maxLines = if (item.isTorrent) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when (item.status) {
                DownloadStatus.RUNNING, DownloadStatus.QUEUED -> if (item.seeding) {
                    IconButton(onClick = onPause, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Stop, stringResource(R.string.torrent_stop_seeding), tint = DdlColors.TextPrimary)
                    }
                } else {
                    IconButton(onClick = onPause, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Pause, stringResource(R.string.pause), tint = DdlColors.TextPrimary)
                    }
                }
                DownloadStatus.PAUSED -> IconButton(onClick = onResume, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.PlayArrow, stringResource(R.string.resume), tint = DdlColors.TextPrimary)
                }
                // No Retry for DRM / private / removed / unsupported: it can never work.
                DownloadStatus.FAILED -> if (item.isTorrent || ErrorClassifier.isRetryable(item.error)) {
                    IconButton(onClick = onRetry, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.retry), tint = DdlColors.TextPrimary)
                    }
                }
                DownloadStatus.COMPLETED -> Icon(Icons.Default.Check, null, tint = DdlColors.AccentRed, modifier = Modifier.size(24.dp))
                DownloadStatus.CANCELLED -> Unit
            }
            // X cancels an unfinished download and dismisses a finished/failed row.
            val finished = item.status == DownloadStatus.COMPLETED
            IconButton(onClick = if (finished) onDismiss else onCancel, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Default.Close,
                    stringResource(if (finished) R.string.dismiss else R.string.cancel),
                    tint = DdlColors.TextSecondary
                )
            }
        }
        if (item.status == DownloadStatus.RUNNING && item.seeding) {
            // Already in the library: no bar while seeding.
        } else if (item.status == DownloadStatus.RUNNING && (item.postProcessing ||
                item.torrentPhase == TorrentPhase.METADATA || item.torrentPhase == TorrentPhase.CHECKING)
        ) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = DdlColors.AccentRed, trackColor = DdlColors.Outline)
        } else if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.PAUSED) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier.fillMaxWidth(),
                color = DdlColors.AccentRed,
                trackColor = DdlColors.Outline
            )
        }
        if (item.status == DownloadStatus.FAILED && item.error != null) {
            ErrorBlock(message = item.error, onRetry = null)
        }
    }
}

@Composable
private fun torrentStatusLine(item: ActiveDownload): String {
    val sizes = if (item.totalBytes > 0) {
        " · " + ltr("${formatFileSize(item.doneBytes).ifEmpty { "0 B" }} / ${formatFileSize(item.totalBytes)}")
    } else {
        ""
    }
    val peers = stringResource(R.string.torrent_peers, item.peers, item.seeds)
    return when (item.status) {
        DownloadStatus.QUEUED -> stringResource(R.string.status_queued)
        DownloadStatus.RUNNING -> when {
            item.seeding -> stringResource(R.string.torrent_seeding) + " · " + ltr("↑ ${item.uploadSpeedText ?: "0 B/s"}") + " · " + peers
            item.postProcessing || item.torrentPhase == TorrentPhase.FINISHING -> stringResource(R.string.torrent_saving)
            item.torrentPhase == TorrentPhase.WAITING_WIFI -> stringResource(R.string.torrent_waiting_wifi) + sizes
            item.torrentPhase == TorrentPhase.METADATA -> stringResource(R.string.torrent_metadata) + " · " + peers
            item.torrentPhase == TorrentPhase.CHECKING || item.torrentPhase == null -> stringResource(R.string.torrent_checking)
            else -> {
                val eta = if (item.etaSeconds >= 0) " · ${formatEta(item.etaSeconds)}" else ""
                ltr("${formatPercent(item.progress)} · ↓ ${item.speedText ?: "0 B/s"} · ↑ ${item.uploadSpeedText ?: "0 B/s"}$eta") +
                    " · " + peers + sizes
            }
        }
        DownloadStatus.PAUSED -> stringResource(R.string.status_paused, ltr(formatPercent(item.progress))) + sizes
        DownloadStatus.COMPLETED -> stringResource(R.string.status_done)
        DownloadStatus.FAILED -> stringResource(R.string.status_failed)
        DownloadStatus.CANCELLED -> stringResource(R.string.status_cancelled)
    }
}

@Composable
private fun TorrentInfoBlock(meta: TorrentMeta, selectedSize: Long, selectedCount: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(DdlColors.SurfaceRaised),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Hub, contentDescription = null, tint = DdlColors.AccentRed)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(meta.name, style = MaterialTheme.typography.titleMedium, color = DdlColors.TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.torrent_summary, meta.files.size, ltr(formatFileSize(meta.totalSize))),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary
            )
            Text(
                stringResource(R.string.torrent_selected, selectedCount, ltr(formatFileSize(selectedSize).ifEmpty { "0 B" })),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary
            )
        }
    }
}

@Composable
private fun TorrentFileRow(file: TorrentFileEntry, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .clickable(onClick = onToggle)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = DdlColors.AccentRed,
                uncheckedColor = DdlColors.TextSecondary,
                checkmarkColor = DdlColors.OnAccent
            )
        )
        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, contentDescription = null, tint = DdlColors.TextDisabled, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            // File names are shown left-to-right, like links.
            Text(
                ltr(file.path.substringAfterLast('/')),
                style = MaterialTheme.typography.titleSmall,
                color = DdlColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val folder = file.path.substringBeforeLast('/', "")
            Text(
                ltr(listOf(formatFileSize(file.size), folder).filter { it.isNotEmpty() }.joinToString(" · ")),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun statusLine(item: ActiveDownload): String {
    if (item.isTorrent) return torrentStatusLine(item)
    val fmt = if (item.format is FormatChoice.Best) stringResource(R.string.quality_best) else item.format.label
    return when (item.status) {
        DownloadStatus.QUEUED -> stringResource(R.string.status_queued) + " · " + ltr(fmt)
        DownloadStatus.RUNNING -> if (item.postProcessing) {
            stringResource(R.string.status_processing)
        } else {
            val eta = if (item.etaSeconds >= 0) " · ${formatEta(item.etaSeconds)}" else ""
            val speed = item.speedText?.let { " · $it" } ?: ""
            ltr("${formatPercent(item.progress)}$speed$eta")
        }
        DownloadStatus.PAUSED -> stringResource(R.string.status_paused, ltr(formatPercent(item.progress)))
        DownloadStatus.COMPLETED -> stringResource(R.string.status_done)
        DownloadStatus.FAILED -> stringResource(R.string.status_failed)
        DownloadStatus.CANCELLED -> stringResource(R.string.status_cancelled)
    }
}

/** A row of the Downloads list: one download, or a batch's failures folded into one notice. */
private sealed interface QueueRow {
    val key: String

    data class Single(val item: ActiveDownload) : QueueRow {
        override val key: String get() = item.id
    }

    data class Group(val batchId: String, val kind: ErrorKind, val items: List<ActiveDownload>) : QueueRow {
        override val key: String get() = "grp-$batchId-$kind"
    }
}

/**
 * Failed items of one playlist batch that all failed for the same permanent
 * reason (DRM, private, removed, unsupported) become one notice, shown where
 * the first of them was; 1.3.1 showed 13 identical DRM errors.
 */
private fun queueRows(active: List<ActiveDownload>): List<QueueRow> {
    val groups = active
        .filter { it.batchId != null && it.status == DownloadStatus.FAILED && !it.isTorrent }
        .groupBy { it.batchId!! to ErrorClassifier.classify(it.error) }
        .filter { (k, v) -> k.second.permanent && v.size >= 2 }
    if (groups.isEmpty()) return active.map { QueueRow.Single(it) }
    val grouped = groups.values.flatten().map { it.id }.toSet()
    val emitted = HashSet<Pair<String, ErrorKind>>()
    val rows = ArrayList<QueueRow>()
    for (item in active) {
        if (item.id !in grouped) {
            rows += QueueRow.Single(item)
            continue
        }
        val k = item.batchId!! to ErrorClassifier.classify(item.error)
        if (emitted.add(k)) rows += QueueRow.Group(k.first, k.second, groups.getValue(k))
    }
    return rows
}

@Composable
private fun FailedBatchCard(group: QueueRow.Group, onRemove: () -> Unit) {
    var expanded by remember(group.key) { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(
                url = group.items.firstNotNullOfOrNull { it.thumbnailUrl },
                modifier = Modifier.size(56.dp),
                placeholder = Icons.AutoMirrored.Filled.PlaylistPlay
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (group.kind == ErrorKind.DRM) {
                        stringResource(R.string.batch_failed_drm, group.items.size)
                    } else {
                        stringResource(R.string.batch_failed_same, group.items.size)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = DdlColors.TextPrimary
                )
                if (group.kind != ErrorKind.DRM) {
                    group.kind.messageRes()?.let {
                        Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = DdlColors.AccentRed)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    stringResource(if (expanded) R.string.batch_hide_items else R.string.batch_show_items),
                    color = DdlColors.TextSecondary
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onRemove) {
                Text(stringResource(R.string.remove), color = DdlColors.AccentRed)
            }
        }
        if (expanded) {
            group.items.forEach { item ->
                Text(
                    "• " + displayTitle(item.title, item.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = DdlColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ErrorBlock(message = group.items.first().error.orEmpty(), onRetry = null)
        }
    }
}

/** "Checking tracks…" while a probe runs, then how many items were skipped and why. */
@Composable
private fun PlaylistProbeSummary(playlist: FetchResult.Playlist, probing: Boolean) {
    val total = playlist.entries.size
    val blocked = playlist.entries.filter { it.problem != null }
    val allDrm = blocked.isNotEmpty() && blocked.all { ErrorClassifier.classify(it.problem) == ErrorKind.DRM }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (probing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), color = DdlColors.AccentRed, strokeWidth = 2.dp)
                Text(stringResource(R.string.playlist_checking), style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
            }
        }
        if (blocked.isNotEmpty()) {
            val text = when {
                blocked.size == total && allDrm -> stringResource(R.string.playlist_all_drm, total)
                blocked.size == total -> stringResource(R.string.playlist_all_unavailable, total)
                allDrm -> stringResource(R.string.playlist_skipped_drm, blocked.size, total)
                else -> stringResource(R.string.playlist_skipped, blocked.size, total)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = DdlColors.AccentRed)
        }
    }
}

/** Never show a raw URL as a title (flat SoundCloud entries had only an api-v2 link). */
private fun displayTitle(title: String, url: String): String =
    if (TitleFallback.isUrlLike(title)) TitleFallback.fromUrl(url) else title
