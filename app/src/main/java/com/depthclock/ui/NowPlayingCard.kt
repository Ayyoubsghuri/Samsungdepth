package com.depthclock.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.depthclock.media.NowPlaying
import com.depthclock.media.Track
import kotlinx.coroutines.delay

/** The glass "Now Playing" card, modelled on the iOS lock screen player. */
@Composable
fun NowPlayingCard(track: Track, onOpenApp: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(30.dp)
    Column(
        modifier
            .fillMaxWidth()
            .glass(shape, Color(0x59000000))
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpenApp,
            ),
        ) {
            val artShape = RoundedCornerShape(10.dp)
            Box(
                Modifier.size(58.dp).clip(artShape).background(Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                val art = remember(track.art) { track.art?.asImageBitmap() }
                if (art != null) Image(art, null, Modifier.size(58.dp), contentScale = ContentScale.Crop)
                else Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(0.7f), modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, color = Color.White, fontFamily = Inter, fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track.artist, color = Color.White.copy(alpha = 0.62f), fontFamily = Inter,
                    fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Rounded.GraphicEq, null,
                tint = Color.White.copy(alpha = if (track.playing) 0.55f else 0.25f),
                modifier = Modifier.size(22.dp),
            )
        }

        Spacer(Modifier.height(16.dp))
        Progress(track)
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(Icons.Rounded.FastRewind, 38, alpha = 0.75f) { NowPlaying.previous() }
            ControlButton(if (track.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, 50) { NowPlaying.playPause() }
            ControlButton(Icons.Rounded.FastForward, 38) { NowPlaying.next() }
        }
    }
}

@Composable
private fun ControlButton(icon: ImageVector, sizeDp: Int, alpha: Float = 1f, onClick: () -> Unit) {
    Box(
        Modifier
            .size((sizeDp + 18).dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(sizeDp.dp))
    }
}

@Composable
private fun Progress(track: Track) {
    var now by remember { mutableLongStateOf(track.positionNow()) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(track) {
        while (true) {
            now = track.positionNow()
            delay(250)
        }
    }
    val duration = track.durationMs.coerceAtLeast(1)
    val fraction = if (dragging) dragFraction else (now.toFloat() / duration).coerceIn(0f, 1f)
    val shown = if (dragging) (dragFraction * duration).toLong() else now

    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(22.dp)
                .pointerInput(track.durationMs) {
                    detectTapGestures { o ->
                        if (track.durationMs > 0) NowPlaying.seekTo((o.x / size.width * duration).toLong())
                    }
                }
                .pointerInput(track.durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragging = true; dragFraction = (o.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            if (track.durationMs > 0) NowPlaying.seekTo((dragFraction * duration).toLong())
                            dragging = false
                        },
                        onDragCancel = { dragging = false },
                    ) { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    }
                },
        ) {
            val h = if (dragging) 10.dp.toPx() else 6.dp.toPx()
            val y = (size.height - h) / 2
            val r = CornerRadius(h / 2)
            drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(0f, y), Size(size.width, h), r)
            drawRoundRect(Color.White.copy(alpha = 0.75f), Offset(0f, y), Size(size.width * fraction, h), r)
        }
        Row(Modifier.fillMaxWidth()) {
            Text(time(shown), color = Color.White.copy(0.55f), fontFamily = Inter, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            if (track.durationMs > 0) {
                Text("−" + time(track.durationMs - shown), color = Color.White.copy(0.55f), fontFamily = Inter, fontSize = 12.sp)
            }
        }
    }
}

private fun time(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
