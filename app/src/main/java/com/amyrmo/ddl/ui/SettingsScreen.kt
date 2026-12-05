@file:OptIn(ExperimentalLayoutApi::class)

package com.amyrmo.ddl.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrmo.ddl.BuildConfig
import com.amyrmo.ddl.R
import com.amyrmo.ddl.data.SettingsStore
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.ui.theme.DdlColors
import com.amyrmo.ddl.util.ltr
import kotlinx.coroutines.launch

/** Settings, reached from the gear on Home; back returns there. */
@Composable
fun SettingsScreen(
    viewModel: DownloadViewModel,
    onBack: () -> Unit,
    onLanguageChanged: () -> Unit
) {
    val s = viewModel.settings
    val language by s.language.collectAsStateWithLifecycle()
    val defaultQuality by s.defaultQuality.collectAsStateWithLifecycle()
    val audioOnlyDefault by s.audioOnlyDefault.collectAsStateWithLifecycle()
    val maxConcurrent by s.maxConcurrent.collectAsStateWithLifecycle()
    val clipboard by s.clipboardDetect.collectAsStateWithLifecycle()
    val folderName by s.folderName.collectAsStateWithLifecycle()
    val treeUri by s.treeUri.collectAsStateWithLifecycle()
    val subtitles by s.subtitles.collectAsStateWithLifecycle()
    val subLangs by s.subLangs.collectAsStateWithLifecycle()
    val embedThumb by s.embedThumbnail.collectAsStateWithLifecycle()
    val embedMeta by s.embedMetadata.collectAsStateWithLifecycle()
    val aria2c by s.useAria2c.collectAsStateWithLifecycle()
    val proxy by s.proxy.collectAsStateWithLifecycle()
    val browserCookies by s.useBrowserCookies.collectAsStateWithLifecycle()
    val cookiesImported by s.cookiesImported.collectAsStateWithLifecycle()
    val nightly by s.nightlyYtDlp.collectAsStateWithLifecycle()
    val theme by s.theme.collectAsStateWithLifecycle()
    val audioBitrate by s.audioBitrate.collectAsStateWithLifecycle()
    val preferH264 by s.preferH264.collectAsStateWithLifecycle()
    val version by viewModel.ytDlpVersion.collectAsStateWithLifecycle()
    val tMaxDown by s.torrentMaxDown.collectAsStateWithLifecycle()
    val tMaxUp by s.torrentMaxUp.collectAsStateWithLifecycle()
    val tSeed by s.torrentSeed.collectAsStateWithLifecycle()
    val tWifi by s.torrentWifiOnly.collectAsStateWithLifecycle()
    val tDht by s.torrentDht.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    val pickCookies = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.importCookies(uri)
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) viewModel.setTreeUri(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DdlColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = DdlColors.TextPrimary)
            }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineMedium, color = DdlColors.TextPrimary)
        }

        SettingsSection(title = stringResource(R.string.settings_language)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((key, label) in listOf("fa" to "فارسی", "en" to "English", "system" to stringResource(R.string.language_system))) {
                    DdlChip(label, language == key) {
                        if (language != key) {
                            s.setLanguage(key)
                            onLanguageChanged()
                        }
                    }
                }
            }
        }

        SettingsSection(title = stringResource(R.string.settings_theme)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((key, label) in listOf(
                    "dark" to stringResource(R.string.theme_dark),
                    "light" to stringResource(R.string.theme_light),
                    "system" to stringResource(R.string.theme_system)
                )) {
                    DdlChip(label, theme == key) { s.setTheme(key) }
                }
            }
        }

        SettingsSection(title = stringResource(R.string.settings_downloads)) {
            SettingsRow(
                title = stringResource(R.string.download_folder),
                subtitle = if (treeUri.isNotBlank()) {
                    ltr(Uri.parse(treeUri).lastPathSegment ?: treeUri)
                } else {
                    ltr("Download/$folderName")
                }
            )
            if (treeUri.isBlank()) {
                SettingTextField(
                    label = stringResource(R.string.folder_name),
                    value = folderName,
                    ltrText = true,
                    onSave = s::setFolderName
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { runCatching { pickFolder.launch(null) } }) {
                    Text(stringResource(R.string.choose_folder), color = DdlColors.TextPrimary)
                }
                if (treeUri.isNotBlank()) {
                    TextButton(onClick = { viewModel.setTreeUri(null) }) {
                        Text(stringResource(R.string.reset_folder), color = DdlColors.TextSecondary)
                    }
                }
            }
            QualityDropdown(selected = defaultQuality, onSelect = s::setDefaultQuality)
            SwitchRow(stringResource(R.string.audio_only), stringResource(R.string.audio_only_hint), audioOnlyDefault, s::setAudioOnlyDefault)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.audio_bitrate), style = MaterialTheme.typography.bodyMedium, color = DdlColors.TextPrimary)
                Text(stringResource(R.string.audio_bitrate_hint), style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (b in SettingsStore.AUDIO_BITRATES) DdlChip(ltr("${b}k"), audioBitrate == b) { s.setAudioBitrate(b) }
                }
            }
            SwitchRow(stringResource(R.string.prefer_h264), stringResource(R.string.prefer_h264_hint), preferH264, s::setPreferH264)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.max_concurrent), style = MaterialTheme.typography.bodyMedium, color = DdlColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (n in 1..SettingsStore.MAX_CONCURRENT) DdlChip(n.toString(), maxConcurrent == n) { s.setMaxConcurrent(n) }
                }
            }
            SwitchRow(stringResource(R.string.clipboard_detect), stringResource(R.string.clipboard_detect_hint), clipboard, s::setClipboardDetect)
        }

        SettingsSection(title = stringResource(R.string.settings_postprocess)) {
            SwitchRow(stringResource(R.string.subtitles), stringResource(R.string.subtitles_hint), subtitles, s::setSubtitles)
            if (subtitles) {
                SettingTextField(stringResource(R.string.subtitle_langs), subLangs, ltrText = true, onSave = s::setSubLangs)
            }
            SwitchRow(stringResource(R.string.embed_thumbnail), stringResource(R.string.embed_thumbnail_hint), embedThumb, s::setEmbedThumbnail)
            SwitchRow(stringResource(R.string.embed_metadata), stringResource(R.string.embed_metadata_hint), embedMeta, s::setEmbedMetadata)
        }

        SettingsSection(title = stringResource(R.string.settings_torrents)) {
            SpeedChips(stringResource(R.string.torrent_max_down), tMaxDown, s::setTorrentMaxDown)
            SpeedChips(stringResource(R.string.torrent_max_up), tMaxUp, s::setTorrentMaxUp)
            SwitchRow(stringResource(R.string.torrent_seed), stringResource(R.string.torrent_seed_hint), tSeed, s::setTorrentSeed)
            SwitchRow(stringResource(R.string.torrent_wifi_only), stringResource(R.string.torrent_wifi_only_hint), tWifi, s::setTorrentWifiOnly)
            SwitchRow(stringResource(R.string.torrent_dht), stringResource(R.string.torrent_dht_hint), tDht, s::setTorrentDht)
        }

        SettingsSection(title = stringResource(R.string.settings_network)) {
            SwitchRow(stringResource(R.string.aria2c), stringResource(R.string.aria2c_hint), aria2c, s::setUseAria2c)
            SettingTextField(
                label = stringResource(R.string.proxy),
                value = proxy,
                ltrText = true,
                placeholder = "socks5://127.0.0.1:1080",
                onSave = s::setProxy
            )
            SwitchRow(stringResource(R.string.browser_cookies), stringResource(R.string.browser_cookies_hint), browserCookies, s::setUseBrowserCookies)
            SettingsRow(
                title = stringResource(R.string.cookies_file),
                subtitle = stringResource(if (cookiesImported) R.string.cookies_loaded else R.string.cookies_none)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { runCatching { pickCookies.launch(arrayOf("text/*", "application/octet-stream", "*/*")) } }) {
                    Text(stringResource(R.string.import_cookies), color = DdlColors.TextPrimary)
                }
                TextButton(onClick = viewModel::clearCookies) {
                    Text(stringResource(R.string.clear_cookies), color = DdlColors.TextSecondary)
                }
            }
        }

        SettingsSection(title = stringResource(R.string.settings_engine)) {
            SettingsRow(title = stringResource(R.string.ytdlp_version), subtitle = version ?: stringResource(R.string.unknown))
            SwitchRow(stringResource(R.string.nightly), stringResource(R.string.nightly_hint), nightly, s::setNightlyYtDlp)
            Button(
                onClick = {
                    updating = true
                    updateMessage = null
                    scope.launch {
                        updateMessage = viewModel.updateYtDlp()
                        updating = false
                    }
                },
                enabled = !updating,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ddlSecondaryButtonColors()
            ) {
                if (updating) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = DdlColors.AccentRed, strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                }
                Text(stringResource(R.string.update_ytdlp), style = MaterialTheme.typography.labelLarge)
            }
            updateMessage?.let { msg ->
                Text(
                    text = updateResultText(msg),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (msg.startsWith("failed")) DdlColors.AccentRed else DdlColors.TextSecondary
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_data)) {
            Button(
                onClick = { showClearDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ddlSecondaryButtonColors()
            ) {
                Text(stringResource(R.string.clear_history), style = MaterialTheme.typography.labelLarge, color = DdlColors.AccentRed)
            }
        }

        SettingsSection(title = stringResource(R.string.settings_about)) {
            SettingsRow(title = stringResource(R.string.app_name), subtitle = ltr("D_DL ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"))
            SettingsRow(title = stringResource(R.string.about_engine), subtitle = stringResource(R.string.about_engine_value))
            Text(stringResource(R.string.about_note), style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.clear_history_title)) },
            text = { Text(stringResource(R.string.clear_history_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    viewModel.clearLibrary()
                }) { Text(stringResource(R.string.clear_all), color = DdlColors.AccentRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
            containerColor = DdlColors.SurfaceRaised
        )
    }
}

@Composable
private fun updateResultText(result: String): String = when {
    result == "updated" -> stringResource(R.string.update_done)
    result == "up_to_date" -> stringResource(R.string.update_up_to_date)
    result.startsWith("failed") -> stringResource(R.string.update_failed) + "\n" + result.removePrefix("failed: ")
    else -> result
}

@Composable
private fun SpeedChips(title: String, selectedKb: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = DdlColors.TextPrimary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (kb in SettingsStore.TORRENT_SPEEDS) {
                val label = when {
                    kb == 0 -> stringResource(R.string.speed_unlimited)
                    kb >= 1024 -> ltr("${kb / 1024} MB/s")
                    else -> ltr("$kb KB/s")
                }
                DdlChip(label, selectedKb == kb) { onSelect(kb) }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = DdlColors.TextPrimary)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .ddlCard()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) { content() }
    }
}

@Composable
private fun SettingsRow(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = DdlColors.TextPrimary)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
    }
}

@Composable
private fun SwitchRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = DdlColors.TextPrimary)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, colors = ddlSwitchColors())
    }
}

/** Text setting that is saved with the check button or the keyboard's Done. */
@Composable
private fun SettingTextField(
    label: String,
    value: String,
    ltrText: Boolean = false,
    placeholder: String? = null,
    onSave: (String) -> Unit
) {
    var text by remember(value) { mutableStateOf(value) }
    val focus = LocalFocusManager.current
    val dirty = text != value
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(label) },
        placeholder = if (placeholder != null) {
            { Text(placeholder, color = DdlColors.TextDisabled) }
        } else {
            null
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        textStyle = if (ltrText) {
            MaterialTheme.typography.bodyMedium.merge(TextStyle(textDirection = TextDirection.Ltr))
        } else {
            MaterialTheme.typography.bodyMedium
        },
        trailingIcon = {
            if (dirty) {
                IconButton(onClick = {
                    onSave(text)
                    focus.clearFocus()
                }) { Icon(Icons.Default.Check, stringResource(R.string.save), tint = DdlColors.AccentRed) }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            onSave(text)
            focus.clearFocus()
        }),
        shape = RoundedCornerShape(16.dp),
        colors = ddlFieldColors()
    )
}

@Composable
private fun QualityDropdown(selected: FormatChoice, onSelect: (FormatChoice) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options: List<FormatChoice> = listOf(
        FormatChoice.Best(),
        FormatChoice.VideoHeight(4320),
        FormatChoice.VideoHeight(2160),
        FormatChoice.VideoHeight(1440),
        FormatChoice.VideoHeight(1080),
        FormatChoice.VideoHeight(720),
        FormatChoice.VideoHeight(480),
        FormatChoice.VideoHeight(360),
        FormatChoice.VideoHeight(240),
        FormatChoice.VideoHeight(144),
        FormatChoice.Audio("mp3"),
        FormatChoice.Audio("m4a")
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.default_quality), style = MaterialTheme.typography.bodyMedium, color = DdlColors.TextPrimary)
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = qualityLabel(selected),
                onValueChange = {},
                readOnly = true,
                enabled = false,
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, tint = DdlColors.TextSecondary) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = ddlFieldColors()
            )
            // Click layer over the read-only field.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable { expanded = true }
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (option in options) {
                    DropdownMenuItem(
                        text = { Text(qualityLabel(option)) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun qualityLabel(choice: FormatChoice): String = when (choice) {
    is FormatChoice.Best -> stringResource(R.string.quality_best)
    is FormatChoice.VideoHeight -> "${choice.height}p"
    is FormatChoice.Audio -> stringResource(R.string.quality_audio, choice.audioFormat.uppercase())
}
