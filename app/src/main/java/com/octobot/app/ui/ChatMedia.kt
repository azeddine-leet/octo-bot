package com.octobot.app.ui

import android.media.MediaPlayer
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.octobot.app.data.Message
import com.octobot.app.data.mediaPublicUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

const val MAX_VIDEO_SECONDS = 30 // "short videos" — recommended cap

// Pause icon (not in the core icon set — embedded directly).
private val PauseIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Pause",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes("M6 19h4V5H6v14zm8-14v14h4V5h-4z"),
        fill = SolidColor(Color.Black),
    ).build()
}

/** One chat message: reply quote, tombstone, or media (image/GIF/video/audio). */
@Composable
fun ChatMessageContent(
    message: Message,
    mine: Boolean,
    myId: String?,
    peerName: String?,
    position: BubblePosition,
    onLongPress: () -> Unit,
    selected: Boolean = false,
    /** Label for a masked (anonymous) sender, e.g. "👽 Unknown #4821". */
    maskedLabel: String? = null,
) {
    val dark = isSystemInDarkTheme()
    val bubbleColor = if (mine) MaterialTheme.colorScheme.primaryContainer else LanternTide.blushRose()
    val contentColor =
        if (mine) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val shape = bubbleCorners(mine, position)

    // Selected state: a soft primary wash instead of a hard border.
    val selectedWash by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = if (dark) 0.10f else 0.08f)
        else androidx.compose.ui.graphics.Color.Transparent,
        label = "selectedWash",
    )

    Column(
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        modifier = Modifier
            .widthIn(max = 280.dp)
            .clip(shape)
            .background(bubbleColor)
            .then(if (mine) Modifier.background(LanternTide.inkBloom()) else Modifier)
            .background(selectedWash)
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        if (message.replyToId != null && !message.deletedForEveryone) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        when {
                            message.replySenderId == null -> maskedLabel ?: "Anonymous"
                            message.replySenderId == myId -> "You"
                            else -> peerName ?: "Reply"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        when {
                            message.replyDeleted -> "🚫 Message deleted"
                            message.mediaKind == "image" -> "📷 Photo"
                            message.mediaKind == "video" -> "🎬 Video"
                            message.mediaKind == "audio" -> "🎤 Voice message"
                            else -> message.replyText.orEmpty()
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.8f),
                        maxLines = 2,
                    )
                }
            }
            Spacer(Modifier.size(5.dp))
        }

        when {
            message.deletedForEveryone -> Text(
                "🚫 Message deleted",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )

            message.mediaKind == "image" && message.mediaPath != null ->
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(mediaPublicUrl(message.mediaPath!!))
                        .crossfade(true)
                        .build(),
                    contentDescription = "Photo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .width(230.dp)
                        .height(190.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )

            message.mediaKind == "video" && message.mediaPath != null ->
                VideoBubble(url = mediaPublicUrl(message.mediaPath!!))

            message.mediaKind == "audio" && message.mediaPath != null ->
                AudioBubble(url = mediaPublicUrl(message.mediaPath!!), accent = contentColor)

            else -> Text(
                message.text,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
            )
        }
    }
}

/** Small inline video player (repeat, muted controls). */
@Composable
private fun VideoBubble(url: String) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            repeatMode = ExoPlayer.REPEAT_MODE_ONE
            prepare()
        }
    }
    DisposableEffect(Unit) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                this.player = player
                useController = true
                setShowNextButton(false)
                setShowPreviousButton(false)
            }
        },
        modifier = Modifier
            .width(230.dp)
            .height(200.dp)
            .clip(RoundedCornerShape(12.dp)),
    )
}

/** One voice message can play at a time — shared across all bubbles. */
object AudioPlaybackManager {
    private val _activeUrl = MutableStateFlow<String?>(null)
    val activeUrl: StateFlow<String?> = _activeUrl
    private var activePlayer: MediaPlayer? = null

    /** Starts [player] for [url], pausing whatever was playing before. */
    fun play(url: String, player: MediaPlayer) {
        activePlayer?.let { old -> runCatching { old.pause() } }
        activePlayer = player
        _activeUrl.value = url
        runCatching { player.seekTo(0) }
        runCatching { player.start() }
    }

    fun stop() {
        activePlayer?.let { runCatching { it.pause() } }
        activePlayer = null
        _activeUrl.value = null
    }

    /** Called when a player finishes naturally — the icon relaxes to play. */
    fun finished(url: String) {
        if (_activeUrl.value == url) stop()
    }
}

/** Voice message bubble: play/pause + progress + duration. */
@Composable
private fun AudioBubble(url: String, accent: androidx.compose.ui.graphics.Color) {
    val context = LocalContext.current
    val activeUrl by AudioPlaybackManager.activeUrl.collectAsState()
    val playing = activeUrl == url
    var progressMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }

    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        try {
            player.setDataSource(url)
            player.prepare()
            durationMs = player.duration
        } catch (e: Exception) {
            // offline / unplayable — leave the button inert
        }
        player.setOnCompletionListener {
            progressMs = durationMs
            AudioPlaybackManager.finished(url)
        }
        onDispose {
            if (AudioPlaybackManager.activeUrl.value == url) AudioPlaybackManager.stop()
            runCatching { player.release() }
        }
    }
    LaunchedEffect(playing) {
        if (playing) progressMs = 0
        while (playing) {
            progressMs = runCatching { player.currentPosition }.getOrDefault(0)
            delay(200)
        }
    }

    fun toggle() {
        if (playing) AudioPlaybackManager.stop() else AudioPlaybackManager.play(url, player)
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(210.dp)) {
        IconButton(onClick = { toggle() }, modifier = Modifier.size(36.dp)) {
            Icon(
                if (playing) PauseIcon else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = accent,
            )
        }
        LinearProgressIndicator(
            progress = { if (durationMs > 0) progressMs.toFloat() / durationMs else 0f },
            modifier = Modifier
                .weight(1f)
                .clip(CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            if (durationMs > 0) "${(durationMs / 1000)}s" else "…",
            style = MaterialTheme.typography.labelSmall,
            color = accent.copy(alpha = 0.8f),
        )
    }
}
