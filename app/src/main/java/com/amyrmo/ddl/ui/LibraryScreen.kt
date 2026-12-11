package com.amyrmo.ddl.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrmo.ddl.R
import com.amyrmo.ddl.data.DownloadRecord
import com.amyrmo.ddl.ui.theme.DdlColors
import com.amyrmo.ddl.util.LocaleHelper
import com.amyrmo.ddl.util.formatDuration
import com.amyrmo.ddl.util.formatFileSize
import com.amyrmo.ddl.util.ltr
import java.util.Date
import java.util.Locale

/** Library of finished downloads, filterable, with the built-in player. */
@Composable
fun LibraryScreen(viewModel: DownloadViewModel, onPlay: (String) -> Unit) {
    val items by viewModel.library.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 video, 2 audio
    var confirmClear by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<DownloadRecord?>(null) }

    val shown = items.filter {
        when (filter) {
            1 -> !it.record.isAudio && it.record.isMedia
            2 -> it.record.isAudio
            else -> true
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DdlColors.Background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            ScreenTitle(
                title = stringResource(R.string.tab_library),
                subtitle = stringResource(R.string.library_count, items.size)
            ) {
                if (items.isNotEmpty()) {
                    TextButton(onClick = { confirmClear = true }) {
                        Text(stringResource(R.string.clear_all), color = DdlColors.TextSecondary)
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DdlChip(stringResource(R.string.filter_all), filter == 0) { filter = 0 }
                DdlChip(stringResource(R.string.filter_video), filter == 1) { filter = 1 }
                DdlChip(stringResource(R.string.filter_audio), filter == 2) { filter = 2 }
            }
        }
        if (shown.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.VideoLibrary,
                    title = stringResource(R.string.history_empty_title),
                    hint = stringResource(R.string.history_empty_hint)
                )
            }
        } else {
            items(shown, key = { it.record.id }) { item ->
                LibraryRow(
                    item = item,
                    // Non-media files (kept from 1.3.x torrents) open with another app.
                    onPlay = { if (item.record.isMedia) onPlay(item.record.id) else viewModel.openWith(item.record) },
                    onShare = { viewModel.share(item.record) },
                    onOpenWith = { viewModel.openWith(item.record) },
                    onDelete = { toDelete = item.record }
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.clear_history_title)) },
            text = { Text(stringResource(R.string.clear_history_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearLibrary()
                }) { Text(stringResource(R.string.clear_all), color = DdlColors.AccentRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) }
            },
            containerColor = DdlColors.SurfaceRaised
        )
    }

    toDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(record.title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    viewModel.deleteFromLibrary(record, deleteFile = true)
                }) { Text(stringResource(R.string.delete_file), color = DdlColors.AccentRed) }
            },
            dismissButton = {
                TextButton(onClick = {
                    toDelete = null
                    viewModel.deleteFromLibrary(record, deleteFile = false)
                }) { Text(stringResource(R.string.remove_from_list)) }
            },
            containerColor = DdlColors.SurfaceRaised
        )
    }
}

@Composable
private fun LibraryRow(
    item: LibraryItem,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onDelete: () -> Unit
) {
    val record = item.record
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .clickable(enabled = item.available, onClick = onPlay)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Thumb(
            url = record.thumbnailUrl,
            modifier = Modifier.size(64.dp),
            placeholder = when {
                record.isAudio -> Icons.Default.MusicNote
                record.isMedia -> Icons.Default.VideoLibrary
                else -> Icons.AutoMirrored.Filled.InsertDriveFile
            },
            badge = record.durationSec.takeIf { it > 0 }?.let { formatDuration(it) }
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(record.title, style = MaterialTheme.typography.titleSmall, color = DdlColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                ltr(if (record.formatKey == "best") stringResource(R.string.quality_best) else record.formatLabel),
                record.uploader?.takeIf { record.formatKey == DownloadRecord.LEGACY_FORMAT_KEY_TORRENT && it != record.title },
                formatFileSize(record.fileSizeBytes).takeIf { it.isNotEmpty() }?.let { ltr(it) },
                formatDate(context, record.createdAt)
            ).joinToString(" · ")
            Text(meta, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!item.available) {
                Text(stringResource(R.string.file_missing), style = MaterialTheme.typography.labelSmall, color = DdlColors.AccentRed)
            }
        }
        if (item.available) {
            IconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                if (record.isMedia) {
                    Icon(Icons.Default.PlayArrow, stringResource(R.string.play), tint = DdlColors.TextPrimary)
                } else {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open_with), tint = DdlColors.TextPrimary)
                }
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.more), tint = DdlColors.TextSecondary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (item.available) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.share)) },
                        leadingIcon = { Icon(Icons.Default.Share, null) },
                        onClick = { menu = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.open_with)) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
                        onClick = { menu = false; onOpenWith() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete)) },
                    leadingIcon = { Icon(Icons.Default.Delete, null) },
                    onClick = { menu = false; onDelete() }
                )
            }
        }
    }
}

/** Solar Hijri date in the Persian UI (v1.0.0 showed Gregorian dates with Persian digits). */
private fun formatDate(context: Context, millis: Long): String {
    return try {
        if (LocaleHelper.isPersian(context)) {
            val fmt = android.icu.text.DateFormat.getDateInstance(
                android.icu.text.DateFormat.MEDIUM,
                android.icu.util.ULocale("fa_IR@calendar=persian")
            )
            fmt.format(Date(millis))
        } else {
            java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, Locale.getDefault()).format(Date(millis))
        }
    } catch (_: Exception) {
        java.text.SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(millis))
    }
}
