package com.amyrmo.ddl.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.widget.Toast
import com.amyrmo.ddl.R
import com.amyrmo.ddl.data.ErrorClassifier
import com.amyrmo.ddl.data.ErrorKind
import com.amyrmo.ddl.ui.theme.DdlColors

/** The short, translated message for an error class (null: show the raw text). */
@StringRes
fun ErrorKind.messageRes(): Int? = when (this) {
    ErrorKind.DRM -> R.string.error_drm
    ErrorKind.PRIVATE -> R.string.error_private
    ErrorKind.REMOVED -> R.string.error_removed
    ErrorKind.UNSUPPORTED -> R.string.error_unsupported
    ErrorKind.GEO_RESTRICTED -> R.string.error_geo
    ErrorKind.LOGIN_REQUIRED -> R.string.error_needs_login
    ErrorKind.RATE_LIMITED -> R.string.error_rate_limited
    ErrorKind.FORBIDDEN -> R.string.error_forbidden
    ErrorKind.DNS -> R.string.error_dns
    ErrorKind.NETWORK_TIMEOUT -> R.string.error_timeout
    ErrorKind.NETWORK -> R.string.error_network
    ErrorKind.OTHER -> null
}

/** App-internal error keys (thrown as EngineException messages). */
@StringRes
private fun internalRes(message: String): Int? = when (message) {
    "invalid_url" -> R.string.error_invalid_url
    "fetch_failed", "unknown_error" -> R.string.error_fetch_failed
    "empty_playlist" -> R.string.error_empty_playlist
    "no_output_file" -> R.string.error_no_output
    "search_failed" -> R.string.error_search_failed
    "torrent_bad_magnet" -> R.string.error_torrent_bad_magnet
    "torrent_bad_file" -> R.string.error_torrent_bad_file
    "torrent_no_metadata" -> R.string.error_torrent_no_metadata
    "torrent_unsupported" -> R.string.error_torrent_unsupported
    "torrent_wifi_only" -> R.string.error_torrent_wifi_only
    "torrent_download_failed" -> R.string.error_torrent_download_failed
    "torrent_failed" -> R.string.error_torrent_failed
    else -> null
}

/** Friendly text for any error string; plain Context version (notifications). */
fun errorMessage(context: Context, message: String): String {
    internalRes(message)?.let { return context.getString(it) }
    ErrorClassifier.classify(message).messageRes()?.let { return context.getString(it) }
    return message
}

/** True when the friendly text hides the raw one (so "Details" is worth showing). */
fun hasDetails(message: String): Boolean =
    internalRes(message) == null && ErrorClassifier.classify(message) != ErrorKind.OTHER

@Composable
fun errorText(message: String): String {
    internalRes(message)?.let { return stringResource(it) }
    ErrorClassifier.classify(message).messageRes()?.let { return stringResource(it) }
    return message
}

/**
 * A friendly error message with the raw yt-dlp text behind "Details" (with
 * Copy), and Retry only when trying again can help (never for DRM,
 * private, removed or unsupported links).
 */
@Composable
fun ErrorBlock(
    message: String,
    onRetry: (() -> Unit)?,
    textStyle: TextStyle = MaterialTheme.typography.bodySmall,
    maxLines: Int = 3
) {
    var expanded by rememberSaveable(message) { mutableStateOf(false) }
    val context = LocalContext.current
    val retryable = ErrorClassifier.isRetryable(message)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            errorText(message),
            style = textStyle,
            color = DdlColors.AccentRed,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
        val details = hasDetails(message)
        if (details || (onRetry != null && retryable)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (details) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(
                            stringResource(if (expanded) R.string.error_hide_details else R.string.error_details),
                            color = DdlColors.TextSecondary,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                if (onRetry != null && retryable) {
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.retry), color = DdlColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(DdlColors.SurfaceRaised, RoundedCornerShape(8.dp))
                    .padding(8.dp)
            ) {
                // Raw yt-dlp output is English and left-to-right, even in Persian.
                SelectionContainer {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall.merge(
                            TextStyle(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr)
                        ),
                        color = DdlColors.TextSecondary
                    )
                }
                val copiedText = stringResource(R.string.copied)
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    runCatching { cm?.setPrimaryClip(ClipData.newPlainText("D_DL error", message)) }
                    Toast.makeText(context, copiedText, Toast.LENGTH_SHORT).show()
                }) {
                    Text(stringResource(R.string.copy), color = DdlColors.TextPrimary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
