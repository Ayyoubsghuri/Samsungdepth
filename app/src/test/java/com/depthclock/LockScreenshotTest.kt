package com.depthclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.depthclock.media.Track
import com.depthclock.ui.EditPanel
import com.depthclock.ui.LockActions
import com.depthclock.ui.LockScreen
import com.depthclock.wallpaper.Blur
import com.depthclock.wallpaper.DepthWallpaper
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h880dp-xxhdpi")
class LockScreenshotTest {

    @get:Rule val rule = createComposeRule()

    private val w = 1200
    private val h = 2640

    /** A dusk sky with a dark rock rising into the clock: background plus the rock alone. */
    private fun scene(): DepthWallpaper {
        val bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(Color.rgb(52, 74, 104), Color.rgb(150, 120, 150), Color.rgb(240, 150, 90), Color.rgb(30, 26, 34)),
            floatArrayOf(0f, 0.45f, 0.62f, 0.75f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(w * 0.7f, h * 0.18f, w * 0.5f, Color.argb(90, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)

        val rnd = java.util.Random(7)
        repeat(60) {
            val bx = rnd.nextFloat() * w; val by = rnd.nextFloat() * h * 0.5f; val br = 20f + rnd.nextFloat() * 70f
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(bx, by, br, Color.argb(150, 255, 230 - rnd.nextInt(80), 200), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            }
            c.drawCircle(bx, by, br, bp)
        }
        val stripe = Paint().apply { color = Color.argb(110, 10, 10, 14) }
        for (i in 0 until 8) c.drawRect(i * 160f, h * 0.55f, i * 160f + 60f, h.toFloat(), stripe)
        val rock = Path().apply {
            moveTo(w * 0.22f, h * 0.80f)
            cubicTo(w * 0.15f, h * 0.55f, w * 0.30f, h * 0.30f, w * 0.48f, h * 0.27f)
            cubicTo(w * 0.66f, h * 0.25f, w * 0.80f, h * 0.40f, w * 0.78f, h * 0.60f)
            cubicTo(w * 0.76f, h * 0.75f, w * 0.60f, h * 0.84f, w * 0.22f, h * 0.80f)
            close()
        }
        val fg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * 0.3f, h * 0.3f, w * 0.7f, h * 0.8f,
                intArrayOf(Color.rgb(70, 66, 72), Color.rgb(28, 24, 30), Color.rgb(120, 40, 20)), null, Shader.TileMode.CLAMP)
        }
        Canvas(fg).drawPath(rock, rp)
        c.drawBitmap(fg, 0f, 0f, null)
        val blurred = Blur.small(bg)
        return DepthWallpaper(bg, fg, blurred, Blur.accent(blurred))
    }

    /** A light studio portrait (3:4, not phone-shaped) whose head is near the top, like the user's photo. */
    private fun studio(): DepthWallpaper {
        val pw = 1500; val ph = 2000
        val bg = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val c = Canvas(bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, ph.toFloat(), Color.rgb(236, 234, 240), Color.rgb(170, 170, 176), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, pw.toFloat(), ph.toFloat(), p)
        val fg = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val f = Canvas(fg)
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22, 20, 22) }
        f.drawOval(pw * 0.36f, ph * 0.06f, pw * 0.64f, ph * 0.34f, body)       // head
        f.drawRoundRect(pw * 0.12f, ph * 0.36f, pw * 0.88f, ph * 1.1f, 220f, 220f, body) // torso
        c.drawBitmap(fg, 0f, 0f, null)
        val blurred = Blur.small(bg)
        return DepthWallpaper(bg, fg, blurred, Blur.accent(blurred))
    }

    private val noActions = object : LockActions {
        override fun unlock() {}
        override fun toggleTorch() {}
        override fun openCamera() {}
        override fun openPlayer(track: Track) {}
    }

    private val cover: Bitmap by lazy {
        Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also {
            val c = Canvas(it)
            c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 300f, 300f, Color.rgb(20, 60, 110), Color.rgb(8, 14, 30), Shader.TileMode.CLAMP) })
            c.drawCircle(150f, 170f, 70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 170, 220) })
        }
    }

    private val track get() = Track(
        title = "Is There Someone Else?", artist = "The Weeknd", art = cover,
        durationMs = 202_000, positionMs = 52_000, updatedAt = SystemClock.elapsedRealtime(), speed = 0f,
        playing = true, packageName = "com.aurora.player", sessionActivity = null,
    )

    private fun shot(name: String, clock: ClockConfig, track: Track? = null, editing: Boolean = false, wp: DepthWallpaper = scene()) {
        rule.mainClock.autoAdvance = false // the lock screen clock ticks forever
        rule.setContent {
            LockScreen(wp, clock, track, torchOn = false, editing = editing, actions = noActions,
                editPanel = { EditPanel(clock, true, wp.accent) {} })
        }
        rule.mainClock.advanceTimeBy(500)
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    @Test fun glassThin() = shot("glass_thin", ClockConfig())
    @Test fun glassBoldMusic() = shot("glass_bold_music", ClockConfig(font = ClockFont.Bold), track.copy(shuffle = true))
    @Test fun solidBlack() = shot("solid_black", ClockConfig(style = ClockStyle.Solid, color = ClockColor.Black, font = ClockFont.Regular))
    @Test fun tintedAuto() = shot("tinted_auto", ClockConfig(style = ClockStyle.Tinted, color = ClockColor.Auto))
    @Test fun studioFill() = shot("studio_fill", ClockConfig(font = ClockFont.Light), track, wp = studio())
    @Test fun studioAutoFit() {
        val wp = studio()
        val s = com.depthclock.wallpaper.PhotoLayout.autoScale(wp, w.toFloat(), h.toFloat())
        shot("studio_autofit", ClockConfig( photoScale = s), track, wp = wp)
    }
    @Test fun studioSolid() {
        val wp = studio()
        val s = com.depthclock.wallpaper.PhotoLayout.autoScale(wp, w.toFloat(), h.toFloat())
        shot("studio_solid", ClockConfig(style = ClockStyle.Solid, color = ClockColor.Black, photoScale = s), track, wp = wp)
    }
    @Test fun liquid() = shot("liquid", ClockConfig(), track)
    @Test fun liquidBold() = shot("liquid_bold", ClockConfig(font = ClockFont.Bold))
    @Test fun liquidStudio() {
        val wp = studio()
        val s = com.depthclock.wallpaper.PhotoLayout.autoScale(wp, w.toFloat(), h.toFloat())
        shot("liquid_studio", ClockConfig(photoScale = s, font = ClockFont.Bold), track, wp = wp)
    }
    @Test fun editor() = shot("editor", ClockConfig(), editing = true)
}
