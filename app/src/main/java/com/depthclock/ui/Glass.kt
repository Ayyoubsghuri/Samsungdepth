package com.depthclock.ui

import androidx.compose.foundation.border
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** The blurred wallpaper and where it is drawn, in the lock screen's own coordinates. */
class Backdrop(val image: ImageBitmap, val dst: Rect, val root: () -> LayoutCoordinates?)

val LocalBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Frosted glass for cards and buttons: samples the blurred wallpaper exactly behind the element,
 * then darkens/lightens it with [tint] and adds a fine light edge.
 */
fun Modifier.glass(shape: Shape, tint: Color = Color(0x33000000), milk: Float = 0.10f, glossyEdge: Boolean = false): Modifier = composed {
    val backdrop = LocalBackdrop.current
    var offset by remember { mutableStateOf(Offset.Zero) }
    this
        .onGloballyPositioned { c ->
            val root = backdrop?.root?.invoke()
            offset = if (root != null && root.isAttached && c.isAttached) root.localPositionOf(c, Offset.Zero) else Offset.Zero
        }
        .clip(shape)
        .drawBehind {
            if (backdrop != null) {
                drawImage(
                    backdrop.image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(backdrop.image.width, backdrop.image.height),
                    dstOffset = IntOffset((backdrop.dst.left - offset.x).toInt(), (backdrop.dst.top - offset.y).toInt()),
                    dstSize = IntSize(backdrop.dst.width.toInt(), backdrop.dst.height.toInt()),
                    filterQuality = FilterQuality.Low,
                )
            }
            drawRect(tint)
            drawRect(Color.White.copy(alpha = milk))
            if (glossyEdge) {
                // A soft sheen across the top, like light on a glass sheet.
                drawRect(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.10f), 0.35f to Color.Transparent,
                    )
                )
            }
        }
        .then(
            if (glossyEdge) Modifier.border(
                1.dp,
                androidx.compose.ui.graphics.Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.55f),
                    0.45f to Color.White.copy(alpha = 0.12f),
                    1f to Color.White.copy(alpha = 0.35f),
                ),
                shape,
            ) else Modifier.border(0.8.dp, Color.White.copy(alpha = 0.22f), shape)
        )
}
