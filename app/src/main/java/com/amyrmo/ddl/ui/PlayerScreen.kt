package com.amyrmo.ddl.ui

import android.content.ComponentName
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.amyrmo.ddl.R
import com.amyrmo.ddl.data.DownloadRecord
import com.amyrmo.ddl.data.MediaPublisher
import com.amyrmo.ddl.player.PlaybackService
import com.amyrmo.ddl.ui.theme.DdlColors

/**
 * Built-in Media3 player. Audio keeps playing in the background (media
 * notification + lock screen); video pauses on leave unless the headphones
 * button (background play) is on.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(recordId: String, viewModel: DownloadViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    var record by remember { mutableStateOf<DownloadRecord?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var background by remember { mutableStateOf(false) }

    LaunchedEffect(recordId) {
        record = viewModel.getRecord(recordId)
        loaded = true
    }

    val current = record
    val isAudio = current?.isAudio == true
    val keepPlaying by rememberUpdatedState(isAudio || background)

    DisposableEffect(current?.id) {
        val rec = current ?: return@DisposableEffect onDispose { }
        val uri: Uri = MediaPublisher.uriFor(context, rec) ?: run {
            Toast.makeText(context, R.string.file_missing, Toast.LENGTH_SHORT).show()
            return@DisposableEffect onDispose { }
        }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        // Set on dispose: a controller arriving after the screen is gone is
        // ignored (1.2.0 then started playback / showed an error toast).
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            try {
                val c = future.get()
                controller = c
                val meta = MediaMetadata.Builder()
                    .setTitle(rec.title)
                    .setArtist(rec.uploader)
                    .apply { rec.thumbnailUrl?.let { setArtworkUri(Uri.parse(it)) } }
                    .build()
                val item = MediaItem.Builder()
                    .setMediaId(rec.id)
                    .setUri(uri)
                    .setMediaMetadata(meta)
                    .apply { rec.mimeType?.let { setMimeType(it) } }
                    .build()
                if (c.currentMediaItem?.mediaId != item.mediaId) {
                    c.setMediaItem(item)
                    c.prepare()
                }
                c.play()
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Player error", Toast.LENGTH_SHORT).show()
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            val c = controller
            if (c != null && !keepPlaying) c.pause()
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    // Leaving the app (Home button / another app) pauses a video too, unless
    // background play is on; 1.2.0 kept playing the sound of a video with no
    // way back except the media notification.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !keepPlaying) controller?.pause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(DdlColors.Background)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = DdlColors.TextPrimary)
            }
            Text(
                current?.title.orEmpty(),
                style = MaterialTheme.typography.titleSmall,
                color = DdlColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (current != null) {
                if (!isAudio) {
                    IconButton(onClick = {
                        background = !background
                        Toast.makeText(
                            context,
                            if (background) R.string.background_play_on else R.string.background_play_off,
                            Toast.LENGTH_SHORT
                        ).show()
                    }) {
                        Icon(
                            Icons.Default.Headphones,
                            stringResource(R.string.background_play),
                            tint = if (background) DdlColors.AccentRed else DdlColors.TextSecondary
                        )
                    }
                }
                IconButton(onClick = { viewModel.share(current) }) {
                    Icon(Icons.Default.Share, stringResource(R.string.share), tint = DdlColors.TextSecondary)
                }
                IconButton(onClick = { viewModel.openWith(current) }) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open_with), tint = DdlColors.TextSecondary)
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        controllerShowTimeoutMs = 3000
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_FIT
                    }
                },
                update = { view -> view.player = controller },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize()
            )
            if (loaded && current == null) {
                Text(stringResource(R.string.file_missing), color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}
