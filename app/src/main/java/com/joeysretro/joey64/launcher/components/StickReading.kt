package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import java.util.Locale
import kotlin.math.roundToInt

/** The N64 stick as the game gets it, live: X and Y, 1 = full tilt (Range and the octagon gate go up to 1.50), up positive. */
@Composable
fun StickReading(x: Float, y: Float, modifier: Modifier = Modifier) {
    val c = JoeyTheme.colors
    val number = JoeyTheme.type.small.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // As wide as the widest number, so nothing moves as it changes.
    val width = remember(number, density) { with(density) { (measurer.measure(stickNumber(-1f), number, maxLines = 1).size.width + 1).toDp() } }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.stickfeel_preview_n64), style = JoeyTheme.type.small, color = c.textDim, maxLines = 1)
        Row {
            Column(Modifier.padding(end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                for (axis in listOf("X", "Y")) Text(axis, style = number, color = c.textDim, maxLines = 1)
            }
            Column(Modifier.widthIn(min = width), horizontalAlignment = Alignment.End) {
                for (v in listOf(x, y)) Text(stickNumber(v), style = number, color = c.text, maxLines = 1)
            }
        }
    }
}

/** Two decimals, within [StickFeel.MAX], never "-0.00". */
internal fun stickNumber(v: Float): String =
    String.format(Locale.ROOT, "%.2f", (v.coerceIn(-StickFeel.MAX, StickFeel.MAX) * 100).roundToInt() / 100.0)
