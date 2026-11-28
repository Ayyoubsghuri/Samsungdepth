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
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.graphics.FilterQuality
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
import com.depthclock.Prefs
import com.depthclock.wallpaper.PhotoLayout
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
        val photo = PhotoLayout.photoRect(wallpaper.background.width, wallpaper.background.height, w, h, clock)
        val dst = Rect(photo.left, photo.top, photo.right, photo.bottom)
        // What's on screen, blurred: feeds the glass clock, and (blurred more) the cards.
        val backdropBmp = remember(wallpaper, photo, w, h) { PhotoLayout.backdrop(wallpaper.blurred, photo, w, h) }
        val backdrop = remember(backdropBmp) { backdropBmp.asImageBitmap() }
        val frosted = remember(backdropBmp) { PhotoLayout.frosted(backdropBmp).asImageBitmap() }
        // Light photo behind the clock (white studio, sky...): use dark numerals and text, like iOS.
        val light = remember(backdropBmp, clock.top, clock.height) {
            PhotoLayout.lightShare(backdropBmp, clock.top, clock.top + clock.height) > 0.35f
        }
        // "Auto": a deep charcoal clock on light photos (like the iOS example), liquid glass on dark ones.
        val autoDark = clock.style == ClockStyle.Auto && light && clock.color == ClockColor.White
        val style = when {
            clock.style != ClockStyle.Auto -> clock.style
            light -> ClockStyle.Solid
            else -> ClockStyle.Liquid
        }
        val clockColor = when {
            autoDark -> android.graphics.Color.rgb(40, 40, 42)
            clock.color == ClockColor.Auto -> if (light) darken(wallpaper.accent) else wallpaper.accent
            else -> clock.color.argb.toInt()
        }
        val clockOpacity = if (autoDark) 0.96f else clock.opacity
        val screen = Rect(0f, 0f, w, h)
        // Always a little dimmed (Customize › Dim); a bit more while music plays, like iOS.
        val dim by androidx.compose.animation.core.animateFloatAsState(
            (clock.dim + if (track != null && !editing) 0.35f else 0f).coerceIn(0f, 1.2f), tween(450), label = "dim",
        )
        val clockTop = clock.top * h
        val unlockDistance = h * 0.18f

        CompositionLocalProvider(LocalBackdrop provides Backdrop(frosted, screen) { rootCoords.value }) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = drag.value
                        alpha = 1f - (abs(drag.value) / (h * 0.5f)).coerceIn(0f, 1f)
                    }
                    .then(
                        if (editing) Modifier.pointerInput(w, h) {
                            // Pinch to zoom the photo, drag to move it.
                            detectTransformGestures { _, pan, zoom, _ ->
                                Prefs.updateClock {
                                    it.copy(
                                        photoScale = (it.photoScale * zoom).coerceIn(0.4f, 3f),
                                        photoX = (it.photoX + pan.x / w).coerceIn(-1f, 1f),
                                        photoY = (it.photoY + pan.y / h).coerceIn(-1f, 1f),
                                    )
                                }
                            }
                        } else Modifier.pointerInput(Unit) {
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
                    // Blur fills any area the zoomed-out photo doesn't cover.
                    drawImage(
                        backdrop,
                        srcOffset = IntOffset.Zero,
                        srcSize = androidx.compose.ui.unit.IntSize(backdrop.width, backdrop.height),
                        dstOffset = IntOffset.Zero,
                        dstSize = androidx.compose.ui.unit.IntSize(w.toInt(), h.toInt()),
                        filterQuality = FilterQuality.Low,
                    )
                    photoPaint.colorFilter = mute(dim)
                    drawIntoCanvas { c -> drawPhoto(c.nativeCanvas, wallpaper.background, photo, w, h) }
                    // While music plays, dim the wallpaper (more toward the bottom) like iOS; the clock stays bright.
                    if (dim > 0f) drawRect(dimBrush(size.height, dim))
                    painter.layout(
                        timeText, typeface,
                        centerX = size.width / 2, top = clockTop,
                        maxWidth = size.width - 32.dp.toPx(), height = clock.height * size.height,
                        // Rounded: inflate a hairline font with round joins for even strokes and soft ends.
                        // The iOS-like fonts already have round dots; the older square-dotted ones get round ones drawn in.
                        roundDots = clock.font == com.depthclock.ClockFont.Condensed || clock.font == com.depthclock.ClockFont.Classic,
                    )
                    drawIntoCanvas { c ->
                        painter.draw(
                            c.nativeCanvas, style, clockColor, clockOpacity, backdropBmp,
                            android.graphics.RectF(0f, 0f, w, h), light,
                            photo = wallpaper.background, photoRect = photo,
                        )
                    }
                    if (clock.depth && foreground != null) {
                        // The subject is part of the wallpaper, so it gets the same dimming (only where it's opaque).
                        drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), androidx.compose.ui.graphics.Paint())
                        drawImage(
                            foreground,
                            dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(dst.width.toInt(), dst.height.toInt()),
                            colorFilter = muteCompose(dim),
                        )
                        if (dim > 0f) drawRect(dimBrush(size.height, dim), blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                        drawContext.canvas.restore()
                    }
                }

                // Date line above the clock.
                Text(
                    dateText,
                    color = when {
                        clock.color == ClockColor.Black || autoDark -> Color(0xFF1C1C1E)
                        clock.color == ClockColor.White && light -> Color(0xFF1C1C1E)
                        clock.color == ClockColor.White -> Color.White.copy(alpha = 0.92f)
                        else -> Color(clockColor)
                    },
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
                else Modifier.glass(CircleShape, Color(0x1F000000), milk = 0.16f, glossyEdge = true)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(26.dp))
    }
}

private fun darken(color: Int): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color, hsv)
    hsv[1] = (hsv[1] * 1.2f).coerceAtMost(0.6f)
    hsv[2] = 0.22f
    return android.graphics.Color.HSVToColor(hsv)
}

private val photoPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
private val fadePaint = android.graphics.Paint().apply {
    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
}

/** Draws the sharp photo; edges that end inside the screen fade softly into the stretched fill. */
private fun drawPhoto(canvas: android.graphics.Canvas, bmp: android.graphics.Bitmap, r: android.graphics.RectF, w: Float, h: Float) {
    val fade = 0.05f * h
    if (r.top <= 0.5f && r.left <= 0.5f && r.right >= w - 0.5f) {
        canvas.drawBitmap(bmp, null, r, photoPaint)
        return
    }
    val layer = canvas.saveLayer(0f, 0f, w, h, null)
    canvas.drawBitmap(bmp, null, r, photoPaint)
    if (r.top > 0.5f) {
        fadePaint.shader = android.graphics.LinearGradient(
            0f, r.top, 0f, r.top + fade, 0, android.graphics.Color.BLACK, android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, r.top, w, r.top + fade, fadePaint)
    }
    if (r.left > 0.5f) {
        fadePaint.shader = android.graphics.LinearGradient(
            r.left, 0f, r.left + fade, 0f, 0, android.graphics.Color.BLACK, android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(r.left, 0f, r.left + fade, h, fadePaint)
    }
    if (r.right < w - 0.5f) {
        fadePaint.shader = android.graphics.LinearGradient(
            r.right, 0f, r.right - fade, 0f, 0, android.graphics.Color.BLACK, android.graphics.Shader.TileMode.CLAMP,
        )
        canvas.drawRect(r.right - fade, 0f, r.right, h, fadePaint)
    }
    canvas.restoreToCount(layer)
}

/** iOS-style dimming: a light veil over the whole wallpaper that deepens toward the bottom. */
private fun dimBrush(h: Float, amount: Float) = androidx.compose.ui.graphics.Brush.verticalGradient(
    0f to Color.Black.copy(alpha = (0.09f * amount).coerceAtMost(0.2f)),
    0.4f to Color.Black.copy(alpha = (0.16f * amount).coerceAtMost(0.3f)),
    1f to Color.Black.copy(alpha = (0.46f * amount).coerceAtMost(0.62f)),
    startY = 0f, endY = h,
)

/** Slightly mutes the photo's colours as it dims, for the calm look of the iOS lock screen. */
private fun muteMatrix(amount: Float) = android.graphics.ColorMatrix().apply {
    setSaturation(1f - 0.22f * amount.coerceIn(0f, 1f))
}

private fun mute(amount: Float): android.graphics.ColorFilter? =
    if (amount <= 0f) null else android.graphics.ColorMatrixColorFilter(muteMatrix(amount))

private fun muteCompose(amount: Float): androidx.compose.ui.graphics.ColorFilter? =
    if (amount <= 0f) null else androidx.compose.ui.graphics.ColorFilter.colorMatrix(
        androidx.compose.ui.graphics.ColorMatrix(muteMatrix(amount).array)
    )
