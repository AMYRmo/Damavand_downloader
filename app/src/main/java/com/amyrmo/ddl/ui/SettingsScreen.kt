package com.amyrmo.ddl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amyrmo.ddl.BuildConfig
import com.amyrmo.ddl.R
import com.amyrmo.ddl.model.FormatChoice
import com.amyrmo.ddl.ui.theme.DdlColors
import kotlinx.coroutines.launch

/**
 * Settings: download folder, default quality, audio-only default, yt-dlp
 * update, clear history, about. Reached from the gear icon; back returns
 * to the one main screen.
 */
@Composable
fun SettingsScreen(
    viewModel: DownloadViewModel,
    onBack: () -> Unit
) {
    val defaultQuality by viewModel.defaultQuality.collectAsStateWithLifecycle()
    val audioOnlyDefault by viewModel.audioOnlyDefault.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var updateMessage by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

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
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = DdlColors.TextPrimary
                )
            }
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.headlineMedium,
                color = DdlColors.TextPrimary
            )
        }

        SettingsSection(title = stringResource(R.string.settings_downloads)) {
            SettingsRow(
                title = stringResource(R.string.download_folder),
                subtitle = stringResource(R.string.download_folder_value)
            )
            QualityDropdown(
                selected = defaultQuality,
                onSelect = { viewModel.setDefaultQuality(it) }
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.audio_only),
                        style = MaterialTheme.typography.bodyMedium,
                        color = DdlColors.TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.audio_only_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = DdlColors.TextSecondary
                    )
                }
                Switch(
                    checked = audioOnlyDefault,
                    onCheckedChange = { viewModel.setAudioOnlyDefault(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = DdlColors.OnAccent,
                        checkedTrackColor = DdlColors.AccentRed,
                        uncheckedThumbColor = DdlColors.TextSecondary,
                        uncheckedTrackColor = DdlColors.SurfaceRaised,
                        uncheckedBorderColor = DdlColors.Outline
                    )
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_engine)) {
            SettingsRow(
                title = stringResource(R.string.ytdlp_version),
                subtitle = viewModel.ytDlpVersion() ?: stringResource(R.string.unknown)
            )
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = DdlColors.SurfaceRaised,
                    contentColor = DdlColors.TextPrimary,
                    disabledContainerColor = DdlColors.SurfaceRaised.copy(alpha = 0.5f),
                    disabledContentColor = DdlColors.TextDisabled
                )
            ) {
                if (updating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = DdlColors.AccentRed,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.size(8.dp))
                }
                Text(
                    text = stringResource(R.string.update_ytdlp),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            if (updateMessage != null) {
                Text(
                    text = updateResultText(updateMessage!!),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (updateMessage!!.startsWith("failed")) {
                        DdlColors.AccentRed
                    } else {
                        DdlColors.TextSecondary
                    }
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = DdlColors.SurfaceRaised,
                    contentColor = DdlColors.AccentRed
                )
            ) {
                Text(
                    text = stringResource(R.string.clear_history),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        SettingsSection(title = stringResource(R.string.settings_about)) {
            SettingsRow(
                title = stringResource(R.string.app_name),
                subtitle = "D_DL ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
            SettingsRow(
                title = stringResource(R.string.about_engine),
                subtitle = stringResource(R.string.about_engine_value)
            )
            Text(
                text = stringResource(R.string.about_note),
                style = MaterialTheme.typography.bodySmall,
                color = DdlColors.TextSecondary
            )
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.clear_history_title)) },
            text = { Text(stringResource(R.string.clear_history_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearHistory()
                    }
                ) { Text(stringResource(R.string.clear_all), color = DdlColors.AccentRed) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun updateResultText(result: String): String {
    return when {
        result == "updated" -> stringResource(R.string.update_done)
        result == "up_to_date" -> stringResource(R.string.update_up_to_date)
        result.startsWith("failed") -> stringResource(R.string.update_failed)
        else -> result
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = DdlColors.TextPrimary
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(DdlColors.Surface)
                .border(1.dp, DdlColors.Outline, RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsRow(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = DdlColors.TextPrimary
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = DdlColors.TextSecondary
        )
    }
}

@Composable
private fun QualityDropdown(
    selected: FormatChoice,
    onSelect: (FormatChoice) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val options: List<FormatChoice> = listOf(
        FormatChoice.Best(),
        FormatChoice.VideoHeight(1080),
        FormatChoice.VideoHeight(720),
        FormatChoice.VideoHeight(480),
        FormatChoice.VideoHeight(360),
        FormatChoice.Audio("mp3"),
        FormatChoice.Audio("m4a")
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.default_quality),
            style = MaterialTheme.typography.bodyMedium,
            color = DdlColors.TextPrimary
        )
        // A plain DropdownMenu under a read-only field: no experimental
        // ExposedDropdownMenu API, so nothing here can break on a BOM bump.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true }
        ) {
            OutlinedTextField(
                value = qualityLabel(selected),
                onValueChange = {},
                readOnly = true,
                enabled = false,
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        tint = DdlColors.TextSecondary
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DdlColors.SurfaceInset,
                    unfocusedContainerColor = DdlColors.SurfaceInset,
                    disabledContainerColor = DdlColors.SurfaceInset,
                    focusedBorderColor = DdlColors.OutlineStrong,
                    unfocusedBorderColor = DdlColors.Outline,
                    disabledBorderColor = DdlColors.Outline,
                    focusedTextColor = DdlColors.TextPrimary,
                    unfocusedTextColor = DdlColors.TextPrimary,
                    disabledTextColor = DdlColors.TextPrimary
                )
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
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
private fun qualityLabel(choice: FormatChoice): String {
    return when (choice) {
        is FormatChoice.Best -> stringResource(R.string.quality_best)
        is FormatChoice.VideoHeight -> "${choice.height}p"
        is FormatChoice.Audio -> stringResource(
            R.string.quality_audio,
            choice.audioFormat.uppercase()
        )
    }
}
