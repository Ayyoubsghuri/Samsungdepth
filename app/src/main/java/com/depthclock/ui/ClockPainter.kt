package com.depthclock.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.depthclock.ClockStyle

/**
 * Paints the big lock screen clock. The numerals are turned into a path and stretched to
 * fill the requested box (like the iOS clock, which grows taller rather than wider), then
 * painted as frosted glass: a blurred, brightened copy of the wallpaper clipped to the
 * numerals, a light tint, and bright bevelled rims that catch the light at the top-left.
 */
class ClockPainter(private val density: Float) {

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = BASE_SIZE }
    private val path = Path()

    /** GPU liquid glass (Android 13+); older phones fall back to frosted glass. */
    private val liquid: LiquidGlass? =
        if (android.os.Build.VERSION.SDK_INT >= 33) runCatching { LiquidGlass() }
            .onFailure { android.util.Log.w("DepthClock", "Liquid glass unavailable", it) }.getOrNull()
        else null
    private val refPath = Path()
    private val bounds = RectF()
    private val refBounds = RectF()
    private val matrix = Matrix()
    private var key: Any? = null

    private val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val frost = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
            setSaturation(0.85f)
            postConcat(ColorMatrix(floatArrayOf(
                0.72f, 0f, 0f, 0f, 72f,
                0f, 0.72f, 0f, 0f, 72f,
                0f, 0f, 0.72f, 0f, 72f,
                0f, 0f, 0f, 1f, 0f,
            )))
        })
    }
    private val milk = ColorMatrixColorFilter(ColorMatrix().apply {
        setSaturation(0.85f)
        postConcat(ColorMatrix(floatArrayOf(
            0.72f, 0f, 0f, 0f, 72f,
            0f, 0.72f, 0f, 0f, 72f,
            0f, 0f, 0.72f, 0f, 72f,
            0f, 0f, 0f, 1f, 0f,
        )))
    })
    /** Darker, smoky glass for light photos. */
    private val smoke = ColorMatrixColorFilter(ColorMatrix().apply {
        setSaturation(0.8f)
        postConcat(ColorMatrix(floatArrayOf(
            0.30f, 0f, 0f, 0f, 0f,
            0f, 0.30f, 0f, 0f, 0f,
            0f, 0f, 0.30f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )))
    })
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bgDst = RectF()

    /** The numerals' path in screen coordinates after the last [layout]. */
    val outline: Path get() = path
    val outlineBounds: RectF get() = bounds

    /**
     * Lays [text] out to be [height] px tall and at most [maxWidth] px wide, centred on [centerX],
     * with its top at [top]. Cached, so it's cheap to call every frame.
     */
    fun layout(
        text: String, typeface: Typeface, centerX: Float, top: Float, maxWidth: Float, height: Float,
        rounding: Float = 0f, roundDots: Boolean = true,
    ) {
        val k = listOf(text, typeface, centerX, top, maxWidth, height, rounding, roundDots)
        this.roundDots = roundDots
        if (k == key) return
        key = k
        textPaint.typeface = typeface

        // Size from a reference with the same shape ("00:00") so the clock doesn't change width every minute.
        val ref = text.replace(Regex("\\d"), "0")
        buildPath(ref, refPath)
        refPath.computeBounds(refBounds, true)
        buildPath(text, path)
        path.computeBounds(bounds, true)

        val sy = height / refBounds.height()
        // Natural width at that height; squeeze only if it would overflow the screen.
        val sx = minOf(sy, maxWidth / refBounds.width())
        matrix.reset()
        matrix.setTranslate(-bounds.centerX(), -refBounds.top)
        matrix.postScale(sx, sy)
        matrix.postTranslate(centerX, top)
        path.transform(matrix)
        if (rounding > 0f) {
            // Grow the strokes evenly (after stretching, so they stay round), then keep the result.
            val grow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = rounding
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            val outline = Path()
            @Suppress("DEPRECATION") grow.getFillPath(path, outline)
            path.op(outline, Path.Op.UNION)
        }
        if (hasDots) {
            matrix.mapPoints(dots)
            val r = dotR * sx * 1.15f + rounding / 2
            path.addCircle(dots[0], dots[1], r, Path.Direction.CW)
            path.addCircle(dots[2], dots[3], r, Path.Direction.CW)
        }
        path.computeBounds(bounds, true)
    }

    private val colonPath = Path()
    private val colonBounds = RectF()

    /** The time as a path, with the colon's square dots swapped for round ones like iOS. */
    private val dots = FloatArray(4)
    private var dotR = 0f
    private var hasDots = false

    private var roundDots = true

    private fun buildPath(text: String, out: Path) {
        out.reset()
        hasDots = false
        val i = text.indexOf(':')
        if (i < 0 || !roundDots) {
            textPaint.getTextPath(text, 0, text.length, 0f, 0f, out)
            return
        }
        val tmp = Path()
        textPaint.getTextPath(text, 0, i, 0f, 0f, tmp)
        out.addPath(tmp)
        val colonX = textPaint.measureText(text, 0, i)
        textPaint.getTextPath(":", 0, 1, colonX, 0f, colonPath)
        colonPath.computeBounds(colonBounds, true)
        // Remember the dots; they're added as true circles after stretching (see layout).
        dotR = colonBounds.width() * 0.62f
        dots[0] = colonBounds.centerX(); dots[1] = colonBounds.top + colonBounds.width() / 2
        dots[2] = colonBounds.centerX(); dots[3] = colonBounds.bottom - colonBounds.width() / 2
        hasDots = true
        val afterX = textPaint.measureText(text, 0, i + 1)
        textPaint.getTextPath(text, i + 1, text.length, afterX, 0f, tmp)
        out.addPath(tmp)
    }

    fun draw(
        canvas: Canvas,
        style: ClockStyle,
        color: Int,
        opacity: Float,
        backdrop: Bitmap,
        backdropDst: RectF,
        /** The photo behind the clock is light: glass turns smoky so it stays readable. */
        light: Boolean = false,
        photo: Bitmap? = null,
        photoRect: RectF? = null,
    ) {
        val d = density
        val strokeScale = (bounds.height() / (180f * d)).coerceIn(0.6f, 1.8f)

        // Soft shadow so the glass lifts off the photo.
        // Tight, soft shadow; on light photos a big glow looks like a smudge, so keep it small.
        shadow.color = Color.argb(if (light) 30 else if (style == ClockStyle.Solid) 40 else 55, 0, 0, 0)
        shadow.maskFilter = BlurMaskFilter((if (light) 6f else 14f) * d * strokeScale, BlurMaskFilter.Blur.NORMAL)
        canvas.save()
        canvas.translate(0f, (if (light) 2f else 4f) * d)
        canvas.drawPath(path, shadow)
        canvas.restore()

        if (style == ClockStyle.Liquid && photo != null && photoRect != null && liquid != null) {
            val lg = liquid!!
            lg.prepare(path, bounds, key ?: Unit)
            // White on a light photo becomes glossy black glass so it stays readable.
            val tintAmount = when {
                color == Color.WHITE -> if (light) 0.85f else 0.06f
                else -> 0.35f * opacity
            }
            val tint = if (color == Color.WHITE && light) Color.rgb(38, 38, 41) else color
            lg.draw(canvas, path, photo, photoRect, backdrop, backdropDst, tint, tintAmount, light)
            return
        }

        if (style == ClockStyle.Solid) {
            // Not flat: a gentle top-to-bottom gradient plus a faint bevel catches the light.
            fill.shader = LinearGradient(
                0f, bounds.top, 0f, bounds.bottom,
                withAlpha(shade(color, 0.10f), opacity), withAlpha(shade(color, -0.04f), opacity), Shader.TileMode.CLAMP,
            )
            canvas.drawPath(path, fill)
            canvas.save()
            canvas.clipPath(path)
            rim.strokeWidth = 2.4f * d * strokeScale
            rim.shader = LinearGradient(
                bounds.left, bounds.top, bounds.right, bounds.bottom,
                intArrayOf(0x47FFFFFF, 0x0AFFFFFF, 0x00FFFFFF, 0x1FFFFFFF),
                floatArrayOf(0f, 0.4f, 0.65f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawPath(path, rim)
            canvas.restore()
            return
        }

        // 1. Frosted glass: the blurred wallpaper, brightened, seen only through the numerals.
        val layer = canvas.saveLayer(bounds.left - 4, bounds.top - 4, bounds.right + 4, bounds.bottom + 4, null)
        canvas.drawPath(path, mask)
        bgDst.set(backdropDst)
        frost.colorFilter = if (light) smoke else milk
        canvas.drawBitmap(backdrop, null, bgDst, frost)
        canvas.restoreToCount(layer)

        // 2. Tint, a little lighter at the top like light coming through glass.
        val ink = light && style == ClockStyle.Glass
        val tintTop = if (style == ClockStyle.Tinted) 0.62f * opacity else if (ink) 0.40f else 0.22f
        val tintBottom = if (style == ClockStyle.Tinted) 0.42f * opacity else if (ink) 0.62f else 0.06f
        // On light photos the glass is dark "ink" glass: deep and glossy instead of a dim grey.
        val tint = if (ink) Color.rgb(16, 16, 20) else color
        fill.shader = LinearGradient(
            0f, bounds.top, 0f, bounds.bottom,
            withAlpha(tint, tintTop), withAlpha(tint, tintBottom), Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, fill)

        // 3. Bevelled rims, drawn inside the numerals only.
        canvas.save()
        canvas.clipPath(path)
        glow.strokeWidth = 9f * d * strokeScale
        glow.maskFilter = BlurMaskFilter(5f * d * strokeScale, BlurMaskFilter.Blur.NORMAL)
        glow.shader = LinearGradient(
            bounds.left, bounds.top, bounds.right, bounds.bottom,
            intArrayOf(0x66FFFFFF, 0x14FFFFFF, 0x08FFFFFF, 0x40FFFFFF),
            floatArrayOf(0f, 0.4f, 0.65f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, glow)

        rim.strokeWidth = 3.2f * d * strokeScale
        rim.shader = LinearGradient(
            bounds.left, bounds.top, bounds.right, bounds.bottom,
            intArrayOf(0xF2FFFFFF.toInt(), 0x59FFFFFF, 0x1AFFFFFF, 0x8CFFFFFF.toInt()),
            floatArrayOf(0f, 0.35f, 0.62f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, rim)
        canvas.restore()

        // 4. A faint outer edge so light numerals still read on light skies.
        if (!light) {
            hairline.strokeWidth = 0.8f * d
            hairline.color = Color.argb(70, 255, 255, 255)
            canvas.drawPath(path, hairline)
        }
    }

    /** Lightens (amount > 0) or darkens a colour. */
    private fun shade(color: Int, amount: Float): Int {
        fun ch(v: Int) = if (amount >= 0) (v + (255 - v) * amount).toInt() else (v * (1 + amount)).toInt()
        return Color.rgb(ch(Color.red(color)), ch(Color.green(color)), ch(Color.blue(color)))
    }

    private fun withAlpha(color: Int, a: Float): Int =
        Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))

    private companion object {
        const val BASE_SIZE = 400f
    }
}
