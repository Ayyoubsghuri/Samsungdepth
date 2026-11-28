package com.depthclock.wallpaper

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.scale
import com.depthclock.ClockConfig
import kotlin.math.max

/**
 * Where the photo sits on screen. Scale 1 fills the screen; below 1 the photo shrinks toward the
 * bottom centre (so feet stay on the ground, like iOS) and a blur of the photo fills the gap.
 */
object PhotoLayout {

    fun photoRect(photoW: Int, photoH: Int, w: Float, h: Float, c: ClockConfig): RectF {
        val cover = max(w / photoW, h / photoH)
        val bw = photoW * cover
        val bh = photoH * cover
        val baseLeft = (w - bw) / 2
        val baseBottom = (h + bh) / 2
        val s = c.photoScale
        val left = w / 2 - (w / 2 - baseLeft) * s + c.photoX * w
        val bottom = h - (h - baseBottom) * s + c.photoY * h
        return RectF(left, bottom - bh * s, left + bw * s, bottom)
    }

    /** Zoom that puts the top of the subject about a quarter of the way down, leaving room for the clock. */
    fun autoScale(wp: DepthWallpaper, w: Float, h: Float): Float {
        val top = wp.subjectTop ?: return 1f
        val r = photoRect(wp.background.width, wp.background.height, w, h, ClockConfig(photoScale = 1f, photoX = 0f, photoY = 0f))
        val y = r.top + top * r.height()
        val target = 0.26f * h
        if (y >= target) return 1f
        return ((h - target) / (h - y)).coerceIn(0.5f, 1f)
    }

    /**
     * A small screen-aligned blur (1/8 size) of exactly what's on screen: the blurred photo at
     * its place, over a stretched blur that fills any uncovered area.
     */
    fun backdrop(blurred: Bitmap, photo: RectF, w: Float, h: Float): Bitmap {
        val bw = (w / 8).toInt().coerceAtLeast(8)
        val bh = (h / 8).toInt().coerceAtLeast(8)
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.BLACK)
        c.scale(bw / w, bh / h)
        // The photo's edge colours are stretched outward to fill any uncovered area (like iOS).
        val shader = BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(Matrix().apply {
            setRectToRect(RectF(0f, 0f, blurred.width.toFloat(), blurred.height.toFloat()), photo, Matrix.ScaleToFit.FILL)
        })
        c.drawRect(0f, 0f, w, h, Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
        return out
    }

    /** Share (0..1) of a horizontal band of a backdrop that is light; the band is given as fractions of its height. */
    fun lightShare(backdrop: Bitmap, from: Float, to: Float): Float {
        val y0 = (from * backdrop.height).toInt().coerceIn(0, backdrop.height - 1)
        val y1 = (to * backdrop.height).toInt().coerceIn(y0 + 1, backdrop.height)
        var sum = 0L; var n = 0
        for (y in y0 until y1) for (x in 0 until backdrop.width) {
            val c = backdrop.getPixel(x, y)
            val l = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
            if (l > 175) sum++
            n++
        }
        return if (n == 0) 0f else sum.toFloat() / n
    }

    /** Frosted glass source for cards, made from a screen backdrop. */
    fun frosted(backdrop: Bitmap): Bitmap = Blur.frosted(backdrop.scale(backdrop.width * 3, backdrop.height * 3))
}
