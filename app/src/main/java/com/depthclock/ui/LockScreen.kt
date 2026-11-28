package com.depthclock.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.depthclock.ClockColor
import com.depthclock.ClockConfig
import com.depthclock.ClockStyle
import com.depthclock.media.Track
import com.depthclock.wallpaper.DepthWallpaper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** Everything the lock screen can ask its host to do. */
interface LockActions {
    fun unlock()
    fun toggleTorch()
    fun openCamera()
    fun openPlayer(track: Track)
}

@Composable
fun LockScreen(
    wallpaper: DepthWallpaper,
    clock: ClockConfig,
    track: Track?,
    torchOn: Boolean,
    editing: Boolean,
    actions: LockActions,
    modifier: Modifier = Modifier,
    editPanel: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000 - value % 1000)
        }
    }
    val is24 = DateFormat.is24HourFormat(context)
    val timeText = remember(now / 60_000, is24) {
        DateFormat.format(if (is24) "HH:mm" else "h:mm", now).toString()
    }
    val dateText = remember(now / 60_000) {
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")
        DateFormat.format(pattern, Date(now)).toString()
    }

    val painter = remember { ClockPainter(density.density) }
    val background = remember(wallpaper) { wallpaper.background.asImageBitmap() }
    val foreground = remember(wallpaper) { wallpaper.foreground?.asImageBitmap() }
    val frosted = remember(wallpaper) { wallpaper.frosted.asImageBitmap() }
    val clockColor = when (clock.color) {
        ClockColor.Auto -> wallpaper.accent
        else -> clock.color.argb.toInt()
    }
    val typeface = remember(clock.font) { clock.font.typeface(context) }

    val rootCoords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val drag = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { rootCoords.value = it }
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        // Cover-crop the screen-sized wallpaper into this box.
        val scale = max(w / wallpaper.background.width, h / wallpaper.background.height)
        val dw = wallpaper.background.width * scale
        val dh = wallpaper.background.height * scale
        val dst = Rect((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2)
        val clockTop = clock.top * h
        val unlockDistance = h * 0.18f

        CompositionLocalProvider(LocalBackdrop provides Backdrop(frosted, dst) { rootCoords.value }) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = drag.value
                        alpha = 1f - (abs(drag.value) / (h * 0.5f)).coerceIn(0f, 1f)
                    }
                    .then(
                        if (editing) Modifier else Modifier.pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    scope.launch {
                                        if (-drag.value > unlockDistance) {
                                            drag.animateTo(-h * 0.5f, tween(180))
                                            actions.unlock()
                                            drag.snapTo(0f)
                                        } else drag.animateTo(0f, spring(dampingRatio = 0.7f))
                                    }
                                },
                                onDragCancel = { scope.launch { drag.animateTo(0f) } },
                            ) { change, dy ->
                                change.consume()
                                scope.launch { drag.snapTo((drag.value + dy).coerceAtMost(0f)) }
                            }
                        }
                    )
            ) {
                // Wallpaper, clock, then the subject on top so the clock tucks behind it.
                Canvas(Modifier.fillMaxSize()) {
                    drawImage(
                        background,
                        dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(dst.width.toInt(), dst.height.toInt()),
                    )
                    painter.layout(
                        timeText, typeface,
                        centerX = size.width / 2, top = clockTop,
                        maxWidth = size.width - 48.dp.toPx(), height = clock.height * size.height,
                    )
                    drawIntoCanvas { c ->
                        painter.draw(
                            c.nativeCanvas, clock.style, clockColor, clock.opacity, wallpaper.blurred,
                            android.graphics.RectF(dst.left, dst.top, dst.right, dst.bottom),
                        )
                    }
                    if (clock.depth && foreground != null) {
                        drawImage(
                            foreground,
                            dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(dst.width.toInt(), dst.height.toInt()),
                        )
                    }
                }

                // Date line above the clock.
                Text(
                    dateText,
                    color = if (clock.style == ClockStyle.Solid && clock.color == ClockColor.Black) Color(0xFF111111)
                    else if (clock.color == ClockColor.White) Color.White.copy(alpha = 0.92f)
                    else Color(clockColor),
                    fontFamily = Inter,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 21.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(0, (clockTop - 40.dp.toPx()).toInt()) },
                )

                if (editing) {
                    Box(Modifier.align(Alignment.BottomCenter)) { editPanel() }
                } else {
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimatedVisibility(
                            visible = track != null,
                            enter = fadeIn() + slideInVertically { it / 4 },
                            exit = fadeOut() + slideOutVertically { it / 4 },
                        ) {
                            val t = track
                            if (t != null) {
                                NowPlayingCard(
                                    t, onOpenApp = { actions.openPlayer(t) },
                                    modifier = Modifier.padding(horizontal = 14.dp).padding(bottom = 22.dp),
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            RoundButton(Icons.Rounded.FlashlightOn, torchOn) {
                                actions.toggleTorch()
                            }
                            RoundButton(Icons.Rounded.PhotoCamera, false) { actions.openCamera() }
                        }
                        Spacer(Modifier.height(20.dp))
                        // Home indicator: swipe up anywhere to unlock.
                        Box(
                            Modifier
                                .width(136.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.9f))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(60.dp)
            .then(
                if (active) Modifier.clip(CircleShape).background(Color.White)
                else Modifier.glass(CircleShape, Color(0x40000000))
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(26.dp))
    }
}
