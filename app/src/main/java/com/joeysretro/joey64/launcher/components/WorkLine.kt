package com.joeysretro.joey64.launcher.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.library.LibraryWork
import com.joeysretro.joey64.launcher.library.WorkForm
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.delay

/** The room the chips leave at their line's end while there is work: the ring, clear of the last chip with its outline. */
val WORK_ROOM = 28.dp
/** How far the ring reaches into the page's margin. */
val WORK_PAST = 8.dp
private val RING = 22.dp
private val TOUCH = 48.dp
private val PAD = 10.dp
/** The line stops short of [WORK_PAST]: focused it grows 3 % and gets its outline, all inside the screen. */
private val SHORT = 6.dp

@Composable
private fun secondsClock(): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = SystemClock.elapsedRealtime() } }
    return now
}

/**
 * What the Library is busy with, at the end of its chips' line: "Getting box art ▬▬ 12 of 80 · about 25 s left", as much
 * of it as fits in the width it's given, down to a ring that fills up (a pause sign while box art waits). Focused, it's
 * blue with the outline, as a chip is; A or a tap opens [WorkPopup].
 */
@Composable
fun WorkLine(work: LibraryWork, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val now = secondsClock()
    val (source, focused) = rememberFocusState()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val note = JoeyTheme.type.note
    val small = JoeyTheme.type.small
    val ink = if (focused) c.onButtonPrimary else c.textDim
    val track = if (focused) c.onButtonPrimary.copy(alpha = .3f) else c.track
    val fill = if (focused) c.onButtonPrimary else c.buttonPrimary
    val shown by animateFloatAsState((work as? LibraryWork.Running)?.progress?.fraction ?: 0f, label = "progress")
    fun wide(s: String, style: androidx.compose.ui.text.TextStyle) = measurer.measure(s, style, maxLines = 1, softWrap = false).size.width
    fun dp(d: Dp) = with(density) { d.roundToPx() }

    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
        val room = constraints.maxWidth - dp(PAD * 2 + SHORT)
        val label: String
        val counts: Map<WorkForm, String>
        val widths: List<Pair<WorkForm, Int>>
        when (work) {
            is LibraryWork.Running -> {
                label = stringResource(work.label)
                val p = work.progress
                counts = mapOf(WorkForm.Full to p.text(words, now), WorkForm.Count to p.count(words), WorkForm.ShortBar to p.count(words),
                    WorkForm.BarOnly to if (p.megabytes) p.count(words) else "${p.done} / ${p.total}")
                val l = wide(label, note) + dp(24.dp)
                widths = counts.map { (form, n) -> form to wide(n, small) + dp(barWidth(form)) + if (form == WorkForm.BarOnly) dp(10.dp) else l }
            }
            is LibraryWork.Paused -> {
                val full = stringResource(work.why.full)
                val short = stringResource(work.why.short)
                counts = emptyMap()
                widths = listOf(WorkForm.Full to wide(full, note), WorkForm.Count to wide(short, note))
                label = if (WorkForm.fitting(room, widths) == WorkForm.Full) full else short
            }
        }
        val form = WorkForm.fitting(room, widths)
        val said = label + (counts[WorkForm.Count]?.let { ", $it" } ?: "")
        val shape = if (form == WorkForm.Ring) CircleShape else RoundedCornerShape(7.dp)
        val look = Modifier.coverSelection(focused, corner = if (form == WorkForm.Ring) RING / 2 else 7.dp)
            .then(if (focused) Modifier.background(c.buttonPrimary, shape) else Modifier)
        val press = Modifier.pressable(source, onClick = onClick)
            .semantics { role = Role.Button; if (form == WorkForm.Ring || form == WorkForm.BarOnly) contentDescription = said }
        if (form == WorkForm.Ring) Box(Modifier.aroundRing().then(press), contentAlignment = Alignment.Center) {
            Ring(if (work is LibraryWork.Running) shown else null, fill,
                if (focused) track else if (work is LibraryWork.Running) c.textFaint.copy(alpha = if (c.isDark) .25f else .4f) else c.textFaint, ink, look.size(RING))
        }
        else Row(Modifier.padding(end = SHORT).then(look).then(press).fillMaxHeight().padding(horizontal = PAD), verticalAlignment = Alignment.CenterVertically) {
            if (form != WorkForm.BarOnly) Text(label, style = note, color = ink, maxLines = 1, softWrap = false)
            if (work is LibraryWork.Running) {
                Bar(shown, track, fill, 6.dp, Modifier.padding(start = if (form == WorkForm.BarOnly) 0.dp else 12.dp, end = if (form == WorkForm.BarOnly) 10.dp else 12.dp).width(barWidth(form)))
                Text(counts.getValue(form), style = small, color = ink, maxLines = 1, softWrap = false)
            }
        }
    }
}

/** The ring's place in the line, with a finger's 48 dp around it to press. */
private fun Modifier.aroundRing() = fingerAround(RING)

/** A place of [size] in the page for something small, with a finger's 48 dp around it to press. */
internal fun Modifier.fingerAround(size: Dp) = layout { m, _ ->
    val ring = size.roundToPx()
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(TOUCH.roundToPx(), TOUCH.roundToPx()))
    layout(ring, ring) { p.place((ring - p.width) / 2, (ring - p.height) / 2) }
}

private fun barWidth(form: WorkForm): Dp = when (form) { WorkForm.ShortBar -> 60.dp; WorkForm.BarOnly -> 40.dp; else -> 120.dp }

@Composable
private fun Bar(shown: Float, track: Color, fill: Color, height: Dp, modifier: Modifier) {
    val shape = RoundedCornerShape(height / 2)
    Box(modifier.height(height).background(track, shape)) { Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(fill, shape)) }
}

/** The narrowest form: how far it is as an arc, or a pause sign ([shown] null). */
@Composable
private fun Ring(shown: Float?, fill: Color, track: Color, ink: Color, modifier: Modifier) = Canvas(modifier) {
    val w = 2.5.dp.toPx()
    val arc = 4.dp.toPx()
    val r = 8.dp.toPx()
    val at = Offset(center.x - r, center.y - r)
    drawCircle(track, r, style = Stroke(w))
    // Thicker than its faint track and never less than a twentieth: the first percent reads as begun.
    if (shown != null) drawArc(fill, -90f, 360f * shown.coerceIn(.05f, 1f), false, at, Size(2 * r, 2 * r), style = Stroke(arc, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    else for (x in listOf(-3f, 1f)) drawRoundRect(ink, Offset(center.x + x.dp.toPx(), center.y - 3.5.dp.toPx()), Size(2.dp.toPx(), 7.dp.toPx()), CornerRadius(.5.dp.toPx()))
}

/** What's behind [WorkLine]: the whole bar with its count and time left, live, or why box art waits. The work goes on when it closes. */
@Composable
fun WorkPopup(work: LibraryWork, onDismiss: () -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val now = secondsClock()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("B", stringResource(R.string.hint_close))), width = 440.dp) {
        // Nothing in it to pick: the text itself takes focus, so B and a screen reader are in this window.
        Column(Modifier.initialFocus().focusable().padding(bottom = 6.dp)) {
            when (work) {
                is LibraryWork.Running -> {
                    val shown by animateFloatAsState(work.progress.fraction, label = "progress")
                    PopupTitle(stringResource(work.label))
                    Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 8.dp)) {
                        Bar(shown, c.track, c.buttonPrimary, 8.dp, Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(work.progress.count(words), style = JoeyTheme.type.rowValue, color = c.text)
                            work.progress.left(words, now)?.let { Text(it, style = JoeyTheme.type.note, color = c.textSecondary) }
                        }
                    }
                }
                is LibraryWork.Paused -> {
                    PopupTitle(stringResource(R.string.library_box_art_paused))
                    Text(stringResource(work.why.text), style = JoeyTheme.type.body, color = c.textSecondary,
                        modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 4.dp))
                }
            }
        }
    }
}
