@file:OptIn(ExperimentalLayoutApi::class)

package com.amyrmo.ddl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.amyrmo.ddl.R
import com.amyrmo.ddl.data.DownloadRecord
import com.amyrmo.ddl.model.ActiveDownload
import com.amyrmo.ddl.model.DownloadStatus
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.model.VideoDetails
import com.amyrmo.ddl.ui.theme.DdlColors
import com.amyrmo.ddl.util.formatDuration
import com.amyrmo.ddl.util.formatEta
import com.amyrmo.ddl.util.formatFileSize
import com.amyrmo.ddl.util.formatPercent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The one main screen. Everything is reachable without hunting:
 * URL card on top, active downloads below it, history at the bottom.
 * Settings lives behind the gear icon in the top bar.
 */
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    activeDownloads: List<ActiveDownload>,
    history: List<DownloadRecord>,
    onUrlChange: (String) -> Unit,
    onPaste: () -> Unit,
    onFetch: () -> Unit,
    onClearFetched: () -> Unit,
    onSelectFormat: (FormatChoice) -> Unit,
    onAudioOnlyChange: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onOpenFile: (DownloadRecord) -> Unit,
    onShareFile: (DownloadRecord) -> Unit,
    onDeleteHistory: (DownloadRecord) -> Unit,
    onOpenSettings: () -> Unit
) {
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DdlColors.Background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        item {
            TopBar(onOpenSettings = onOpenSettings)
        }

        item {
            GlassDownloadCard(
                uiState = uiState,
                onUrlChange = onUrlChange,
                onPaste = onPaste,
                onFetch = onFetch,
                onClearFetched = onClearFetched,
                onSelectFormat = onSelectFormat,
                onAudioOnlyChange = onAudioOnlyChange,
                onDownload = onDownload
            )
        }

        if (activeDownloads.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(R.string.section_active),
                    badge = activeDownloads.count { it.status == DownloadStatus.RUNNING }
                        .takeIf { it > 0 }?.toString()
                )
            }
            items(activeDownloads, key = { it.id }) { item ->
                ActiveDownloadRow(
                    item = item,
                    onPause = { onPause(item.id) },
                    onResume = { onResume(item.id) },
                    onRetry = { onRetry(item.id) },
                    onCancel = { onCancel(item.id) },
                    onDismiss = { onDismiss(item.id) }
                )
            }
        }

        item {
            SectionHeader(
                title = stringResource(R.string.section_history),
                actionLabel = if (history.isNotEmpty()) stringResource(R.string.clear_all) else null,
                onAction = { showClearHistoryDialog = true }
            )
        }

        if (history.isEmpty()) {
            item { EmptyHistory() }
        } else {
            items(history, key = { it.id }) { record ->
                HistoryRow(
                    record = record,
                    onOpen = { onOpenFile(record) },
                    onShare = { onShareFile(record) },
                    onDelete = { onDeleteHistory(record) }
                )
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text(stringResource(R.string.clear_history_title)) },
            text = { Text(stringResource(R.string.clear_history_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearHistoryDialog = false
                        history.forEach { onDeleteHistory(it) }
                    }
                ) { Text(stringResource(R.string.clear_all), color = DdlColors.AccentRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun TopBar(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "D_DL",
                style = MaterialTheme.typography.headlineMedium,
                color = DdlColors.TextPrimary
            )
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary
            )
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = stringResource(R.string.settings),
                tint = DdlColors.TextSecondary
            )
        }
    }
}

/**
 * The main download card — the ONLY Liquid Glass surface in the app.
 * Frosted fill, hairline luminous top edge, faint red ambient shadow.
 * Everything else on the screen is flat matte surfaces.
 */
@Composable
private fun GlassDownloadCard(
    uiState: HomeUiState,
    onUrlChange: (String) -> Unit,
    onPaste: () -> Unit,
    onFetch: () -> Unit,
    onClearFetched: () -> Unit,
    onSelectFormat: (FormatChoice) -> Unit,
    onAudioOnlyChange: (Boolean) -> Unit,
    onDownload: () -> Unit
) {
    val details = (uiState.fetchState as? FetchState.Loaded)?.details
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
            .background(DdlColors.GlassFill.copy(alpha = 0.07f))
            .border(
                width = 1.dp,
                color = DdlColors.GlassHighlight.copy(alpha = 0.10f),
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        // Luminous top edge: the one holographic touch, a hairline highlight.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(DdlColors.GlassHighlight.copy(alpha = 0.16f))
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = uiState.urlText,
                onValueChange = onUrlChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text(
                        text = stringResource(R.string.url_hint),
                        color = DdlColors.TextDisabled
                    )
                },
                trailingIcon = {
                    IconButton(onClick = onPaste, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.ContentPaste,
                            contentDescription = stringResource(R.string.paste),
                            tint = DdlColors.TextSecondary
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go
                ),
                keyboardActions = KeyboardActions(onGo = { onFetch() }),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DdlColors.SurfaceInset,
                    unfocusedContainerColor = DdlColors.SurfaceInset,
                    focusedBorderColor = DdlColors.OutlineStrong,
                    unfocusedBorderColor = DdlColors.Outline,
                    focusedTextColor = DdlColors.TextPrimary,
                    unfocusedTextColor = DdlColors.TextPrimary,
                    cursorColor = DdlColors.AccentRed
                )
            )

            when (val state = uiState.fetchState) {
                is FetchState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = DdlColors.AccentRed,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = stringResource(R.string.fetching),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DdlColors.TextSecondary
                        )
                    }
                }
                is FetchState.Error -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = errorText(state.message),
                            style = MaterialTheme.typography.bodyMedium,
                            color = DdlColors.AccentRed,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        TextButton(onClick = onFetch) {
                            Text(
                                text = stringResource(R.string.retry),
                                color = DdlColors.TextPrimary
                            )
                        }
                    }
                }
                is FetchState.Loaded -> {
                    VideoInfoBlock(details = state.details, onClear = onClearFetched)
                    QualityPicker(
                        selected = uiState.selectedFormat,
                        audioOnly = uiState.audioOnly,
                        hasVideoFormats = state.details.formats.any { it.hasVideo },
                        onSelectFormat = onSelectFormat,
                        onAudioOnlyChange = onAudioOnlyChange
                    )
                    Button(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DdlColors.AccentRed,
                            contentColor = DdlColors.OnAccent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.download),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                is FetchState.Idle -> {
                    Button(
                        onClick = onFetch,
                        enabled = uiState.urlText.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = DdlColors.SurfaceRaised,
                            contentColor = DdlColors.TextPrimary,
                            disabledContainerColor = DdlColors.SurfaceRaised.copy(alpha = 0.5f),
                            disabledContentColor = DdlColors.TextDisabled
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.fetch_info),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    if (!uiState.engineReady && uiState.engineError == null) {
                        Text(
                            text = stringResource(R.string.engine_starting),
                            style = MaterialTheme.typography.bodySmall,
                            color = DdlColors.TextDisabled
                        )
                    }
                    if (uiState.engineError != null) {
                        Text(
                            text = stringResource(R.string.engine_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = DdlColors.AccentRed
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun errorText(message: String): String {
    return when (message) {
        "invalid_url" -> stringResource(R.string.error_invalid_url)
        "fetch_failed" -> stringResource(R.string.error_fetch_failed)
        else -> message
    }
}

@Composable
private fun VideoInfoBlock(details: VideoDetails, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.video_found),
                style = MaterialTheme.typography.titleSmall,
                color = DdlColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.clear),
                    tint = DdlColors.TextSecondary
                )
            }
        }
        if (details.thumbnailUrl != null) {
            AsyncImage(
                model = details.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DdlColors.SurfaceRaised)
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
            if (details.durationSec > 0) add(formatDuration(details.durationSec))
            details.extractor?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString("  ·  ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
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
    hasVideoFormats: Boolean,
    onSelectFormat: (FormatChoice) -> Unit,
    onAudioOnlyChange: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.quality),
            style = MaterialTheme.typography.titleSmall,
            color = DdlColors.TextPrimary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val options: List<FormatChoice> = buildList {
                add(FormatChoice.Best())
                if (hasVideoFormats) {
                    add(FormatChoice.VideoHeight(2160))
                    add(FormatChoice.VideoHeight(1440))
                    add(FormatChoice.VideoHeight(1080))
                    add(FormatChoice.VideoHeight(720))
                    add(FormatChoice.VideoHeight(480))
                    add(FormatChoice.VideoHeight(360))
                }
            }
            for (option in options) {
                val isSelected = !audioOnly && selected == option
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectFormat(option) },
                    label = {
                        Text(
                            text = when (option) {
                                is FormatChoice.Best -> stringResource(R.string.quality_best)
                                is FormatChoice.VideoHeight -> "${option.height}p"
                                is FormatChoice.Audio -> option.label
                            }
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = DdlColors.AccentRed,
                        selectedLabelColor = DdlColors.OnAccent,
                        containerColor = DdlColors.SurfaceRaised,
                        labelColor = DdlColors.TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = DdlColors.Outline,
                        selectedBorderColor = Color.Transparent
                    )
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.audio_only),
                style = MaterialTheme.typography.bodyMedium,
                color = DdlColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = audioOnly,
                onCheckedChange = onAudioOnlyChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = DdlColors.OnAccent,
                    checkedTrackColor = DdlColors.AccentRed,
                    uncheckedThumbColor = DdlColors.TextSecondary,
                    uncheckedTrackColor = DdlColors.SurfaceRaised,
                    uncheckedBorderColor = DdlColors.Outline
                )
            )
        }
        if (audioOnly) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (audioFormat in listOf("mp3", "m4a")) {
                    val option = FormatChoice.Audio(audioFormat)
                    val isSelected = selected == option
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectFormat(option) },
                        label = { Text(audioFormat.uppercase()) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DdlColors.AccentRed,
                            selectedLabelColor = DdlColors.OnAccent,
                            containerColor = DdlColors.SurfaceRaised,
                            labelColor = DdlColors.TextSecondary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = DdlColors.Outline,
                            selectedBorderColor = Color.Transparent
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    badge: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = DdlColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(DdlColors.AccentRed, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = DdlColors.OnAccent
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(text = actionLabel, color = DdlColors.TextSecondary)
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
            .clip(RoundedCornerShape(24.dp))
            .background(DdlColors.Surface)
            .border(1.dp, DdlColors.Outline, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.thumbnailUrl != null) {
                AsyncImage(
                    model = item.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(DdlColors.SurfaceRaised)
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = DdlColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusLine(item),
                    style = MaterialTheme.typography.bodySmall,
                    color = DdlColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            when (item.status) {
                DownloadStatus.RUNNING -> {
                    IconButton(onClick = onPause, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.Pause,
                            contentDescription = stringResource(R.string.pause),
                            tint = DdlColors.TextPrimary
                        )
                    }
                }
                DownloadStatus.PAUSED -> {
                    IconButton(onClick = onResume, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.resume),
                            tint = DdlColors.TextPrimary
                        )
                    }
                }
                DownloadStatus.FAILED -> {
                    IconButton(onClick = onRetry, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.retry),
                            tint = DdlColors.TextPrimary
                        )
                    }
                }
                DownloadStatus.COMPLETED -> {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = DdlColors.AccentRed,
                        modifier = Modifier.size(24.dp)
                    )
                }
                DownloadStatus.CANCELLED, DownloadStatus.QUEUED -> Unit
            }
            // The X button cancels an unfinished download and dismisses a
            // finished row. A completed download is never "cancelled".
            IconButton(
                onClick = if (item.status == DownloadStatus.COMPLETED) onDismiss else onCancel,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.dismiss),
                    tint = DdlColors.TextSecondary
                )
            }
        }
        if (item.status == DownloadStatus.RUNNING || item.status == DownloadStatus.PAUSED) {
            LinearProgressIndicator(
                progress = { item.progress },
                modifier = Modifier.fillMaxWidth(),
                color = DdlColors.AccentRed,
                trackColor = DdlColors.Outline
            )
        }
        if (item.status == DownloadStatus.FAILED && item.error != null) {
            Text(
                text = item.error,
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.AccentRed,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun statusLine(item: ActiveDownload): String {
    return when (item.status) {
        DownloadStatus.QUEUED -> stringResource(R.string.status_queued)
        DownloadStatus.RUNNING -> {
            val eta = if (item.etaSeconds >= 0) " · ${formatEta(item.etaSeconds)}" else ""
            val speed = item.speedText?.let { " · $it" } ?: ""
            "${formatPercent(item.progress)}$speed$eta"
        }
        DownloadStatus.PAUSED -> stringResource(
            R.string.status_paused,
            formatPercent(item.progress)
        )
        DownloadStatus.COMPLETED -> stringResource(R.string.status_done)
        DownloadStatus.FAILED -> stringResource(R.string.status_failed)
        DownloadStatus.CANCELLED -> stringResource(R.string.status_cancelled)
    }
}

@Composable
private fun HistoryRow(
    record: DownloadRecord,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(DdlColors.Surface)
            .border(1.dp, DdlColors.Outline, RoundedCornerShape(24.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (record.thumbnailUrl != null) {
            AsyncImage(
                model = record.thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DdlColors.SurfaceRaised)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DdlColors.SurfaceRaised),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null,
                    tint = DdlColors.TextDisabled
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = record.title,
                style = MaterialTheme.typography.titleSmall,
                color = DdlColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val size = formatFileSize(record.fileSizeBytes)
            val date = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault())
                .format(Date(record.createdAt))
            val meta = listOfNotNull(
                record.formatLabel,
                size.takeIf { it.isNotEmpty() },
                date
            ).joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (record.status != "COMPLETED") {
                Text(
                    text = record.status,
                    style = MaterialTheme.typography.labelSmall,
                    color = DdlColors.AccentRed
                )
            }
        }
        val fileExists = record.filePath?.let { java.io.File(it).isFile } == true
        if (fileExists) {
            IconButton(onClick = onOpen, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Default.OpenInNew,
                    contentDescription = stringResource(R.string.open),
                    tint = DdlColors.TextPrimary
                )
            }
            IconButton(onClick = onShare, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(R.string.share),
                    tint = DdlColors.TextSecondary
                )
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(R.string.delete),
                tint = DdlColors.TextSecondary
            )
        }
    }
}

@Composable
private fun EmptyHistory() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(DdlColors.Surface)
            .border(1.dp, DdlColors.Outline, RoundedCornerShape(24.dp))
            .padding(vertical = 32.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(DdlColors.SurfaceRaised, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Download,
                contentDescription = null,
                tint = DdlColors.TextDisabled,
                modifier = Modifier.size(28.dp)
            )
        }
        Text(
            text = stringResource(R.string.history_empty_title),
            style = MaterialTheme.typography.titleSmall,
            color = DdlColors.TextPrimary
        )
        Text(
            text = stringResource(R.string.history_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = DdlColors.TextSecondary
        )
    }
}
