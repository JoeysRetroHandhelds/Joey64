package com.joeysretro.joey64.launcher.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.library.Progress
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.delay

/**
 * The one progress bar: a thin bar with "37 of 211 · about 20 s left" under it (copying saves and
 * states, reading the games). The time left is worked out again every second. With a [label], all
 * on one line, "Getting box art ▬▬▬ 37 of 211 · about 2 h left", as tall as a chip (box art beside
 * the library's filter, Joey 2026-11-07); [width] is then the bar's. With [fit] the labelled line fills the width it's
 * given, right-aligned, and on one line: when it doesn't fit, the time goes first ("37 of 211"), then the bar is 60 dp
 * (the Library's own line under the chips, 5e option A, Joey 2026-11-28).
 */
@Composable
fun ProgressLine(progress: Progress, modifier: Modifier = Modifier, width: Dp = 420.dp, centred: Boolean = true, label: String? = null,
                 fit: Boolean = false) {
    val c = JoeyTheme.colors
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) { delay(1000); now = SystemClock.elapsedRealtime() }
    }
    val shown by animateFloatAsState(progress.fraction, label = "progress")
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    if (label != null) {
        val full = progress.text(words, now)
        val measurer = rememberTextMeasurer()
        val density = LocalDensity.current
        BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
            val max = constraints.maxWidth
            val labelW = measurer.measure(label, JoeyTheme.type.note).size.width
            val small = JoeyTheme.type.small
            fun need(n: String, bar: Dp) =
                labelW + with(density) { (bar + 24.dp).roundToPx() } + measurer.measure(n, small).size.width
            val count = progress.count(words)
            val (n, bar) = when {
                !fit || max == Constraints.Infinity || need(full, width) <= max -> full to width
                need(count, width) <= max -> count to width
                else -> count to 60.dp
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = JoeyTheme.type.note, color = c.textDim, maxLines = 1, softWrap = false)
                val shape = RoundedCornerShape(3.dp)
                Box(Modifier.padding(horizontal = 12.dp).width(bar).height(6.dp).background(c.chip, shape)) {
                    Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(c.buttonPrimary, shape))
                }
                Text(n, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1, softWrap = !fit)
            }
        }
        return
    }
    Column(modifier.width(width), horizontalAlignment = if (centred) Alignment.CenterHorizontally else Alignment.Start) {
        val shape = RoundedCornerShape(3.dp)
        Box(Modifier.fillMaxWidth().height(6.dp).background(c.chip, shape)) {
            Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(c.buttonPrimary, shape))
        }
        Text(progress.text(words, now),
            style = JoeyTheme.type.small, color = c.textDim, modifier = Modifier.padding(top = 8.dp))
    }
}
