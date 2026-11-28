package com.depthclock.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.depthclock.ClockColor
import com.depthclock.ClockConfig
import com.depthclock.ClockFont
import com.depthclock.ClockStyle
import com.depthclock.Prefs

/** The "Customize" sheet shown over the live lock screen. Every change applies immediately. */
@Composable
fun EditPanel(clock: ClockConfig, hasSubject: Boolean, accent: Int, onAutoFit: () -> Unit = {}, onDone: () -> Unit) {
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .glass(shape, Color(0x99000000))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Customize clock", color = Color.White, fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            Pill("Done", selected = true, onClick = onDone)
        }

        Label("Photo — pinch or drag the picture above")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Fit subject", false, onClick = onAutoFit)
            Pill("Fill screen", false) { Prefs.updateClock { it.copy(photoScale = 1f, photoX = 0f, photoY = 0f) } }
        }

        Label("Style")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClockStyle.entries.forEach { s ->
                Pill(s.label, clock.style == s) { Prefs.updateClock { it.copy(style = s) } }
            }
        }

        Label("Font")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ClockFont.entries.forEach { f ->
                Pill(f.label, clock.font == f) { Prefs.updateClock { it.copy(font = f) } }
            }
        }

        Label("Color")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ClockColor.entries.forEach { c ->
                val fill = if (c == ClockColor.Auto) Color(accent) else Color(c.argb.toInt())
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(fill)
                        .border(
                            if (clock.color == c) 3.dp else 1.dp,
                            if (clock.color == c) Color.White else Color.White.copy(0.3f),
                            CircleShape,
                        )
                        .clickable { Prefs.updateClock { it.copy(color = c) } },
                    contentAlignment = Alignment.Center,
                ) {
                    if (c == ClockColor.Auto) Icon(Icons.Rounded.AutoAwesome, null, tint = Color.Black.copy(0.6f), modifier = Modifier.size(16.dp))
                }
            }
        }

        SliderRow("Size", clock.height, 0.10f..0.58f) { v -> Prefs.updateClock { it.copy(height = v) } }
        SliderRow("Position", clock.top, 0.04f..0.50f) { v -> Prefs.updateClock { it.copy(top = v) } }
        SliderRow("Dim", clock.dim, 0f..1f) { v -> Prefs.updateClock { it.copy(dim = v) } }
        if (clock.style == ClockStyle.Tinted || clock.style == ClockStyle.Solid) {
            SliderRow("Opacity", clock.opacity, 0.3f..1f) { v -> Prefs.updateClock { it.copy(opacity = v) } }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Depth effect", color = Color.White, fontFamily = Inter, fontSize = 15.sp)
                Text(
                    if (hasSubject) "Subject in front of the clock" else "No subject found in this photo",
                    color = Color.White.copy(0.55f), fontFamily = Inter, fontSize = 12.sp,
                )
            }
            Switch(
                checked = clock.depth && hasSubject,
                enabled = hasSubject,
                onCheckedChange = { v -> Prefs.updateClock { it.copy(depth = v) } },
                colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759)),
            )
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), color = Color.White.copy(0.5f), fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    ) {
        Text(
            text, color = if (selected) Color.Black else Color.White,
            fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 14.sp,
        )
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = Inter, fontSize = 14.sp, modifier = Modifier.width(72.dp))
        Slider(
            value = value.coerceIn(range), onValueChange = onChange, valueRange = range,
            modifier = Modifier.weight(1f).height(32.dp),
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f),
            ),
        )
    }
}
