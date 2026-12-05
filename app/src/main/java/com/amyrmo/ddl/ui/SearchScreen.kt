package com.amyrmo.ddl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrmo.ddl.R
import com.amyrmo.ddl.model.PlaylistEntry
import com.amyrmo.ddl.ui.theme.DdlColors
import com.amyrmo.ddl.util.formatDuration

/** In-app YouTube search (yt-dlp "ytsearch20:"). Tap a result to pick quality, or the red button for a one-tap download. */
@Composable
fun SearchScreen(viewModel: DownloadViewModel) {
    val state by viewModel.search.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(DdlColors.Background),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenTitle(title = stringResource(R.string.tab_search), subtitle = stringResource(R.string.search_subtitle)) }
        item {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onSearchQueryChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.search_hint), color = DdlColors.TextDisabled) },
                leadingIcon = { Icon(Icons.Default.Search, null, tint = DdlColors.TextSecondary) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    focus.clearFocus()
                    viewModel.runSearch()
                }),
                shape = RoundedCornerShape(16.dp),
                colors = ddlFieldColors()
            )
        }
        when {
            state.loading -> item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = DdlColors.AccentRed)
                }
            }
            state.error != null -> item {
                Text(errorText(state.error!!), color = DdlColors.AccentRed, style = MaterialTheme.typography.bodyMedium)
            }
            state.results.isEmpty() -> item {
                EmptyState(
                    icon = Icons.Default.Search,
                    title = stringResource(if (state.searched) R.string.search_no_results else R.string.search_empty_title),
                    hint = stringResource(R.string.search_empty_hint)
                )
            }
            else -> items(state.results, key = { it.url }) { entry ->
                SearchResultRow(
                    entry = entry,
                    onOpen = { viewModel.openUrl(entry.url) },
                    onQuickDownload = { asAudio -> viewModel.quickDownload(entry, asAudio) }
                )
            }
        }
    }
}

@Composable
private fun SearchResultRow(entry: PlaylistEntry, onOpen: () -> Unit, onQuickDownload: (asAudio: Boolean) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .clickable(onClick = onOpen)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Thumb(
            url = entry.thumbnailUrl,
            modifier = Modifier
                .width(128.dp)
                .aspectRatio(16f / 9f),
            placeholder = Icons.Default.VideoLibrary,
            badge = entry.durationSec.takeIf { it > 0 }?.let { formatDuration(it) }
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.titleSmall, color = DdlColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            entry.uploader?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // Quick menu (Snaptube-style): video at the default quality, audio
        // at the default format/bitrate, or open the full quality picker.
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Download, stringResource(R.string.quick_download), tint = DdlColors.AccentRed)
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false }
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.download_as_video), color = DdlColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Default.Movie, null, tint = DdlColors.TextSecondary) },
                    onClick = { menu = false; onQuickDownload(false) }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.download_as_audio), color = DdlColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Default.MusicNote, null, tint = DdlColors.TextSecondary) },
                    onClick = { menu = false; onQuickDownload(true) }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.more_options), color = DdlColors.TextPrimary) },
                    leadingIcon = { Icon(Icons.Default.Tune, null, tint = DdlColors.TextSecondary) },
                    onClick = { menu = false; onOpen() }
                )
            }
        }
    }
}
