package com.depthclock.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.scale

object Blur {
    /** A heavily blurred copy at 1/8 size; it is drawn scaled up with filtering, which smooths it further. */
    fun small(src: Bitmap): Bitmap {
        val w = (src.width / 8).coerceAtLeast(8)
        val h = (src.height / 8).coerceAtLeast(8)
        val small = src.scale(w, h, filter = true).copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(3) { boxBlur(px, w, h, 3) }
        small.setPixels(px, 0, w, 0, 0, w, h)
        return small
    }

    /** Very soft, slightly desaturated copy at 1/24 size for the glass cards and buttons. */
    fun frosted(src: Bitmap): Bitmap {
        val w = (src.width / 24).coerceAtLeast(8)
        val h = (src.height / 24).coerceAtLeast(8)
        val small = src.scale(w, h, filter = true).copy(Bitmap.Config.ARGB_8888, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        repeat(4) { boxBlur(px, w, h, 3) }
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            val l = (r * 299 + g * 587 + b * 114) / 1000
            // Pull colours 35% toward grey: iOS frosted glass is calm, not muddy.
            fun mix(v: Int) = (v * 65 + l * 35) / 100
            px[i] = (0xFF shl 24) or (mix(r) shl 16) or (mix(g) shl 8) or mix(b)
        }
        small.setPixels(px, 0, w, 0, 0, w, h)
        return small
    }

    /** A light, slightly saturated colour from the top half of the picture, where the clock sits. */
    fun accent(blurred: Bitmap): Int {
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (y in 0 until blurred.height / 2) for (x in 0 until blurred.width) {
            val c = blurred.getPixel(x, y)
            r += Color.red(c); g += Color.green(c); b += Color.blue(c); n++
        }
        val hsv = FloatArray(3)
        Color.RGBToHSV((r / n).toInt(), (g / n).toInt(), (b / n).toInt(), hsv)
        hsv[1] = (hsv[1] * 1.4f).coerceIn(0.15f, 0.45f)
        hsv[2] = 0.97f
        return Color.HSVToColor(hsv)
    }

    private fun boxBlur(px: IntArray, w: Int, h: Int, r: Int) {
        val tmp = IntArray(px.size)
        pass(px, tmp, w, h, r, horizontal = true)
        pass(tmp, px, w, h, r, horizontal = false)
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        for (line in 0 until lines) {
            for (i in 0 until len) {
                var a = 0; var rr = 0; var gg = 0; var bb = 0; var n = 0
                for (k in -r..r) {
                    val j = (i + k).coerceIn(0, len - 1)
                    val c = if (horizontal) src[line * w + j] else src[j * w + line]
                    a += c ushr 24; rr += (c shr 16) and 0xFF; gg += (c shr 8) and 0xFF; bb += c and 0xFF; n++
                }
                val idx = if (horizontal) line * w + i else i * w + line
                dst[idx] = ((a / n) shl 24) or ((rr / n) shl 16) or ((gg / n) shl 8) or (bb / n)
            }
        }
    }
}
