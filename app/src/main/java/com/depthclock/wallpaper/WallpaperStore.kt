package com.depthclock.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * The three layers of a depth wallpaper, all cropped to the screen:
 * the photo, the cut-out subject (null when none was found) and a small blurred copy
 * that the glass clock and the glass cards sample from.
 */
class DepthWallpaper(
    val background: Bitmap,
    val foreground: Bitmap?,
    val blurred: Bitmap,
    /** A light colour taken from the photo, used by [com.depthclock.ClockColor.Auto]. */
    val accent: Int,
) {
    /** An even more blurred copy for the glass cards, so no shapes show through (like iOS). */
    val frosted: Bitmap by lazy { Blur.frosted(background) }

    /** Top of the subject as a fraction of the photo height, or null when there is no subject. */
    val subjectTop: Float? by lazy {
        val fg = foreground ?: return@lazy null
        val small = Bitmap.createScaledBitmap(fg, (fg.width / 8).coerceAtLeast(1), (fg.height / 8).coerceAtLeast(1), true)
        val minCount = (small.width / 40).coerceAtLeast(2)
        for (y in 0 until small.height) {
            var n = 0
            for (x in 0 until small.width) if ((small.getPixel(x, y) ushr 24) > 128) n++
            if (n >= minCount) return@lazy y.toFloat() / small.height
        }
        null
    }
}

object WallpaperStore {
    private lateinit var dir: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _wallpaper = MutableStateFlow<DepthWallpaper?>(null)
    val wallpaper: StateFlow<DepthWallpaper?> = _wallpaper.asStateFlow()

    private val bgFile get() = File(dir, "background.png")
    private val fgFile get() = File(dir, "foreground.png")

    fun init(context: Context) {
        dir = File(context.filesDir, "wallpaper").apply { mkdirs() }
        scope.launch { runCatching { load(context) }.onSuccess { if (_wallpaper.value == null) _wallpaper.value = it } }
    }

    /** Synchronous variant for the lock screen, which must have a picture on its first frame. */
    fun ensureLoaded(context: Context): DepthWallpaper {
        _wallpaper.value?.let { return it }
        return load(context).also { _wallpaper.value = it }
    }

    fun save(background: Bitmap, foreground: Bitmap?) {
        bgFile.outputStream().use { background.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (foreground != null) fgFile.outputStream().use { foreground.compress(Bitmap.CompressFormat.PNG, 100, it) }
        else fgFile.delete()
        _wallpaper.value = build(background, foreground)
    }

    private fun load(context: Context): DepthWallpaper {
        val bg = if (bgFile.exists()) BitmapFactory.decodeFile(bgFile.path) else null
        val fg = if (bg != null && fgFile.exists()) BitmapFactory.decodeFile(fgFile.path) else null
        return build(bg ?: defaultBackground(context), fg)
    }

    private fun build(bg: Bitmap, fg: Bitmap?): DepthWallpaper {
        val blurred = Blur.small(bg)
        return DepthWallpaper(bg, fg, blurred, Blur.accent(blurred))
    }

    private fun defaultBackground(context: Context): Bitmap {
        val (w, h) = ScreenSize.of(context)
        val bmp = Bitmap.createBitmap((w / 2).coerceAtLeast(540), (h / 2).coerceAtLeast(1170), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.shader = LinearGradient(
            0f, 0f, 0f, bmp.height.toFloat(),
            intArrayOf(Color.rgb(44, 58, 92), Color.rgb(96, 70, 120), Color.rgb(16, 18, 30)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat(), p)
        return bmp
    }
}
