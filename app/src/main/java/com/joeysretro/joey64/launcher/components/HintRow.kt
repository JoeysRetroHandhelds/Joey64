package com.joeysretro.joey64.launcher.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** A line at the right end of the hint row after its first one ([HintRow]'s end), [dim] for the quieter ones. */
@Immutable
data class HintEnd(val text: String, val dim: Boolean = false)

/** Which hints fit on one line and the gap between them (pure, so HintFitTest checks it). */
object HintFit {
    data class Fit(val indices: List<Int>, val gap: Int)

    /** [widths] of the hints in order, [max] the line: the normal [gap], else the [tight] gap, else drop middle hints from the right. */
    fun fit(widths: List<Int>, max: Int, gap: Int, tight: Int): Fit {
        fun total(ix: List<Int>, g: Int) = ix.sumOf { widths[it] } + g * (ix.size - 1).coerceAtLeast(0)
        val all = widths.indices.toList()
        if (total(all, gap) <= max) return Fit(all, gap)
        val shown = all.toMutableList()
        while (total(shown, tight) > max && shown.size > 2) shown.removeAt(shown.size - 2)
        return Fit(shown, tight)
    }

    /** How many of the lines at the right end, [widths] with [gap] between them, fit in [room]: the last go first. */
    fun ends(widths: List<Int>, room: Int, gap: Int): Int {
        var n = widths.size
        while (n > 0 && widths.take(n).sum() + gap * (n - 1) > room) n--
        return n
    }
}

/**
 * One entry in the hint row: the key ("A", "L/R", "◀ ▶") and what it does ("Play"). [search]: the key opens or edits a
 * search (Y Search, Y Edit search), which isn't a row's action ([RowActions.of]); told by this flag, never by the words.
 */
@Immutable
data class Hint(val key: String, val action: String, val search: Boolean = false)

/**
 * The hint row along the bottom (layout rule): it runs the full screen width, under the
 * rail too, and stays lit while a popup is open; the dim and blur cover everything else. A popup
 * shows its own hints here ("A Pick / B Back").
 *
 * Touch-only users see it too; it isn't a focus stop.
 */
@Composable
fun HintRow(hints: List<Hint>, modifier: Modifier = Modifier, end: String? = null,
            /** More lines after [end], each shown only when it fits whole. */ endMore: List<HintEnd> = emptyList(),
            /** A tap on a hint, by its key: for a page with nothing else to tap (HDR's two steps). */ onTap: ((String) -> Unit)? = null) {
    ReportPageHints(hints) // a page's long press offers its X / Y / Start (review sheet M30)
    // A TV remote has OK and Back, not a controller's buttons (Android TV mockup 2026-11-09, screen 4).
    val remote = com.joeysretro.joey64.launcher.layout.RemoteKeys.active
    val hints = if (remote) com.joeysretro.joey64.launcher.layout.RemoteKeys.hints(hints, androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_options)) else hints
    // The remote's keys by name (OK, Hold OK, Back); the hints keep the English keys, which the code goes by.
    val remoteOk = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.remote_key_ok)
    val remoteHoldOk = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.remote_key_hold_ok)
    val remoteBack = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.remote_key_back)
    fun keyName(k: String) = if (!remote) k else when (k) { "OK" -> remoteOk; "Hold OK" -> remoteHoldOk; "Back" -> remoteBack; else -> k }
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    Box(modifier.fillMaxWidth().background(c.bars.hint)) {
        // Light mode separates the hint row from the page with a 1 dp edge (dark needs none).
        if (!c.isDark) HorizontalDivider(thickness = 1.dp, color = c.bars.hintEdge)
        // One line on any screen: a hint's words never wrap; when they don't all fit, the gaps
        // narrow, then hints go from the middle (the first, A, and the last, usually B Back, stay).
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().heightIn(min = s.hintRow).padding(horizontal = s.margin),
            content = {
                for (hint in hints) {
                    Row(if (onTap == null) Modifier else Modifier.heightIn(min = s.hintRow).pointerInput(hint.key) { detectTapGestures { onTap(hint.key) } },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hint.key.isNotEmpty()) KeyBadge(keyName(hint.key)) // a hint with no key is a line of text ("Any button you press is used")
                        Text(hint.action, style = JoeyTheme.type.hint, color = c.bars.hintText, maxLines = 1, softWrap = false)
                    }
                }
                // [end]: a line on the right of the bar (the screenshot viewer's "Mario Tennis · Today, 9:14 pm · 1 of 8").
                if (end != null) Box(Modifier.heightIn(min = s.hintRow), contentAlignment = Alignment.CenterEnd) {
                    Text(end, style = JoeyTheme.type.hint, color = c.bars.hintText, maxLines = 1, softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                if (end != null) for (m in endMore) Box(Modifier.heightIn(min = s.hintRow), contentAlignment = Alignment.CenterEnd) {
                    Text(m.text, style = JoeyTheme.type.hint, color = if (m.dim) c.textDim else c.bars.hintText, maxLines = 1, softWrap = false)
                }
            },
        ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)
            val hintMeasurables = measurables.take(hints.size)
            val placeables = hintMeasurables.map { it.measure(loose) }
            // The hints come first; [end] gets what's left and ends in "…" when it's longer (a long line, or a
            // translation, was drawn over the hints: the library's tile line in en-XA, 2026-12-06). No room, no line.
            val gapEnd = 18.dp.roundToPx()
            val shown = HintFit.fit(placeables.map { it.width }, constraints.maxWidth, gapEnd, 10.dp.roundToPx())
            val used = shown.indices.sumOf { placeables[it].width } + shown.gap * (shown.indices.size - 1).coerceAtLeast(0)
            val left = constraints.maxWidth - used - (if (shown.indices.isEmpty()) 0 else gapEnd)
            val endText = if (end != null && left >= 48.dp.roundToPx())
                measurables[hints.size].measure(constraints.copy(minWidth = 0, maxWidth = left)) else null
            val gapMore = 14.dp.roundToPx()
            val more = if (endText == null) emptyList() else measurables.drop(hints.size + 1).map { it.measure(loose) }
                .let { m -> m.take(HintFit.ends(m.map { it.width + gapMore }, left - endText.width, 0)) }
            // At least the bar's height; taller only if a font scale makes the words taller (review sheet L1).
            val h = maxOf(constraints.minHeight, placeables.maxOfOrNull { it.height } ?: 0, endText?.height ?: 0)
            layout(constraints.maxWidth, h) {
                var right = constraints.maxWidth
                for (m in more.asReversed()) { right -= m.width; m.placeRelative(right, (h - m.height) / 2); right -= gapMore }
                endText?.placeRelative(right - endText.width, (h - endText.height) / 2)
                var x = 0
                for (ix in shown.indices) {
                    val p = placeables[ix]
                    p.placeRelative(x, (h - p.height) / 2)
                    x += p.width + shown.gap
                }
            }
        }
    }
}
