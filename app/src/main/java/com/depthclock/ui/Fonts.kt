package com.depthclock.ui

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.depthclock.ClockFont
import com.depthclock.R

val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold),
)

private val cache = HashMap<ClockFont, Typeface>()

fun ClockFont.typeface(context: Context): Typeface = cache.getOrPut(this) {
    val res = when (this) {
        ClockFont.Light -> R.font.clock_light
        ClockFont.Regular -> R.font.clock_regular
        ClockFont.Bold -> R.font.clock_bold
        ClockFont.Condensed -> R.font.antonio_300
        ClockFont.Classic -> R.font.oswald_500
    }
    ResourcesCompat.getFont(context, res) ?: Typeface.DEFAULT_BOLD
}
