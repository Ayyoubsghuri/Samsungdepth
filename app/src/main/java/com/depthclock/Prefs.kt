package com.depthclock

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How the clock numerals are painted. */
enum class ClockStyle(val label: String) { Auto("Auto"), Liquid("Liquid"), Glass("Frosted"), Tinted("Tinted"), Solid("Solid") }

/** Clock typefaces, all tall and condensed like the iOS lock screen clock. */
enum class ClockFont(val label: String) { Light("Light"), Regular("Regular"), Bold("Bold"), Condensed("Condensed"), Classic("Classic") }

/** Clock colours. [Auto] takes a colour from the wallpaper. */
enum class ClockColor(val argb: Long) {
    White(0xFFFFFFFF), Auto(0), Pink(0xFFF3B6F0), Blue(0xFFB8D8FF), Mint(0xFFBFF5DA),
    Amber(0xFFFFD79A), Coral(0xFFFFB0A0), Black(0xFF111111),
}

data class ClockConfig(
    val style: ClockStyle = ClockStyle.Auto,
    val font: ClockFont = ClockFont.Light,
    val color: ClockColor = ClockColor.White,
    /** Top of the clock, as a fraction of the screen height. */
    val top: Float = 0.075f,
    /** Height of the numerals, as a fraction of the screen height. */
    val height: Float = 0.46f,
    /** Draw the photo's subject in front of the clock. */
    val depth: Boolean = true,
    /** Opacity of the clock fill (Solid and Tinted). */
    val opacity: Float = 0.9f,
    /** Photo zoom: 1 fills the screen, smaller shrinks it toward the bottom. */
    val photoScale: Float = 1f,
    /** Photo offset, as fractions of the screen size. */
    val photoX: Float = 0f,
    val photoY: Float = 0f,
    /** How much the wallpaper is dimmed (0..1), like the iOS lock screen. Music dims it a little more. */
    val dim: Float = 0.6f,
)

data class LockOptions(
    val enabled: Boolean = false,
    /** Close the lock screen as soon as the phone is unlocked by fingerprint or face. */
    val closeOnBiometric: Boolean = false,
    /** Also set the chosen photo as the Samsung lock screen wallpaper (seen behind the PIN pad). */
    val setSystemWallpaper: Boolean = true,
)

object Prefs {
    private lateinit var sp: SharedPreferences
    private val _clock = MutableStateFlow(ClockConfig())
    private val _options = MutableStateFlow(LockOptions())
    val clock: StateFlow<ClockConfig> = _clock.asStateFlow()
    val options: StateFlow<LockOptions> = _options.asStateFlow()

    fun init(context: Context) {
        if (::sp.isInitialized) return
        sp = context.getSharedPreferences("depth", Context.MODE_PRIVATE)
        val d = ClockConfig()
        // Version 1.7 replaced the clock fonts and made Liquid the default look: move old saves over once.
        if (sp.getInt("layoutVersion", 0) == 3) {
            // 1.9: "Auto" (charcoal on light photos, liquid glass on dark ones) is the new default look.
            sp.edit().putString("style", ClockStyle.Auto.name).putInt("layoutVersion", 4).apply()
        }
        if (sp.getInt("layoutVersion", 0) < 3) {
            sp.edit().putString("style", ClockStyle.Auto.name).putString("font", ClockFont.Light.name)
                .putFloat("top", d.top).putFloat("height", d.height)
                .putInt("layoutVersion", 4).apply()
        }
        _clock.value = ClockConfig(
            style = enumOr(sp.getString("style", null), d.style),
            font = enumOr(sp.getString("font", null), d.font),
            color = enumOr(sp.getString("color", null), d.color),
            // Version 1.2 and older used a small clock; move untouched settings to the new tall default.
            top = sp.getFloat("top", d.top).let { if (it == 0.125f) d.top else it },
            height = sp.getFloat("height", d.height).let { if (it == 0.21f) d.height else it },
            depth = sp.getBoolean("depth", d.depth),
            opacity = sp.getFloat("opacity", d.opacity),
            photoScale = sp.getFloat("photoScale", d.photoScale),
            photoX = sp.getFloat("photoX", d.photoX),
            photoY = sp.getFloat("photoY", d.photoY),
            dim = sp.getFloat("dim", d.dim),
        )
        val o = LockOptions()
        _options.value = LockOptions(
            enabled = sp.getBoolean("enabled", o.enabled),
            closeOnBiometric = sp.getBoolean("closeOnBiometric", o.closeOnBiometric),
            setSystemWallpaper = sp.getBoolean("setSystemWallpaper", o.setSystemWallpaper),
        )
    }

    fun updateClock(transform: (ClockConfig) -> ClockConfig) {
        val c = transform(_clock.value)
        _clock.value = c
        sp.edit()
            .putString("style", c.style.name).putString("font", c.font.name).putString("color", c.color.name)
            .putFloat("top", c.top).putFloat("height", c.height).putBoolean("depth", c.depth)
            .putFloat("opacity", c.opacity)
            .putFloat("photoScale", c.photoScale).putFloat("photoX", c.photoX).putFloat("photoY", c.photoY)
            .putFloat("dim", c.dim)
            .apply()
    }

    fun updateOptions(transform: (LockOptions) -> LockOptions) {
        val o = transform(_options.value)
        _options.value = o
        sp.edit()
            .putBoolean("enabled", o.enabled).putBoolean("closeOnBiometric", o.closeOnBiometric)
            .putBoolean("setSystemWallpaper", o.setSystemWallpaper)
            .apply()
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
