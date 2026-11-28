package com.depthclock.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Turns a photo into a depth wallpaper: crop it to the screen, find the subject with
 * ML Kit and cut it out with soft edges so it can be drawn on top of the clock.
 */
object DepthProcessor {

    sealed interface Result {
        data class Done(val subjectFound: Boolean) : Result
        data class Failed(val message: String) : Result
    }

    suspend fun process(context: Context, uri: Uri, setSystemWallpaper: Boolean): Result = withContext(Dispatchers.Default) {
        val (sw, sh) = ScreenSize.of(context)
        val photo = try {
            decode(context, uri)
        } catch (e: Exception) {
            return@withContext Result.Failed("Couldn't open that picture (${e.message})")
        }
        // Keep the whole photo (scaled so it can just fill the screen) so it can be zoomed out later.
        val background = fitToCover(photo, sw, sh)

        val foreground = try {
            cutOutSubject(context, background)
        } catch (e: Exception) {
            null.also { WallpaperStore.save(background, null) }
            return@withContext Result.Failed(
                "The clock will show in front: subject detection needs Google Play services (${e.message})"
            )
        }
        WallpaperStore.save(background, foreground)

        if (setSystemWallpaper) runCatching {
            WallpaperManager.getInstance(context).setBitmap(background, null, true, WallpaperManager.FLAG_LOCK)
        }
        Result.Done(subjectFound = foreground != null)
    }

    private fun decode(context: Context, uri: Uri): Bitmap =
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val s = info.size
                val limit = 4096
                if (max(s.width, s.height) > limit) {
                    val f = limit.toFloat() / max(s.width, s.height)
                    d.setTargetSize((s.width * f).toInt(), (s.height * f).toInt())
                }
            }
        } else {
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }
                ?: error("unsupported image")
        }.copy(Bitmap.Config.ARGB_8888, false)

    private fun fitToCover(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = max(w.toFloat() / src.width, h.toFloat() / src.height).coerceAtMost(1f)
        val out = Bitmap.createBitmap((src.width * scale).toInt(), (src.height * scale).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, Matrix().apply { setScale(scale, scale) }, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Returns the screen-sized subject on a transparent background, or null when the photo has none. */
    private suspend fun cutOutSubject(context: Context, background: Bitmap): Bitmap? {
        val segmenter = SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder().enableForegroundConfidenceMask().build()
        )
        try {
            // The model is an optional Play services module; make sure it is on the phone first.
            ModuleInstall.getClient(context)
                .installModules(ModuleInstallRequest.newBuilder().addApi(segmenter).build())
                .await()

            // Segment a smaller copy; the soft mask is scaled back up.
            val f = 1024f / max(background.width, background.height)
            val small = if (f < 1f) background.scale((background.width * f).toInt(), (background.height * f).toInt()) else background
            val result = segmenter.process(InputImage.fromBitmap(small, 0)).await()
            val mask = result.foregroundConfidenceMask ?: return null

            val mw = small.width; val mh = small.height
            val conf = FloatArray(mw * mh)
            mask.rewind()
            for (i in conf.indices) conf[i] = mask.get()
            // Shrink the cut-out by one pixel so edge pixels that still contain the photo's
            // background (a light fringe around hair and arms) don't show against the clock.
            val eroded = FloatArray(conf.size)
            for (y in 0 until mh) for (x in 0 until mw) {
                var m = conf[y * mw + x]
                if (x > 0) m = minOf(m, conf[y * mw + x - 1])
                if (x < mw - 1) m = minOf(m, conf[y * mw + x + 1])
                if (y > 0) m = minOf(m, conf[(y - 1) * mw + x])
                if (y < mh - 1) m = minOf(m, conf[(y + 1) * mw + x])
                eroded[y * mw + x] = m
            }
            val alpha = IntArray(mw * mh)
            var covered = 0
            for (i in alpha.indices) {
                // Firm edge with a short soft ramp.
                val a = ((eroded[i] - 0.4f) / 0.35f).coerceIn(0f, 1f)
                if (a > 0.5f) covered++
                alpha[i] = (a * 255).toInt() shl 24
            }
            if (covered < alpha.size / 200) return null

            val maskBmp = Bitmap.createBitmap(alpha, mw, mh, Bitmap.Config.ARGB_8888)
                .scale(background.width, background.height, filter = true)
            val out = Bitmap.createBitmap(background.width, background.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.drawBitmap(background, 0f, 0f, null)
            c.drawBitmap(maskBmp, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
            return out
        } finally {
            segmenter.close()
        }
    }
}
