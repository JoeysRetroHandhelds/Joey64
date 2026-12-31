package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.StickCurve
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.controls.StickInvert
import com.joeysretro.joey64.controls.StickSource
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.StickWatch
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The page row's value: Default until something in Stick feel changes. */
fun stickFeelValue(words: Words, f: StickFeel) = words.get(if (f.isDefault) R.string.stickfeel_value_default else R.string.stickfeel_value_changed)

/** A Stick feel row's value as the popup shows it. */
fun feelValue(words: Words, f: StickFeel, row: String): String = when (row) {
    StickFeel.RANGE -> "${f.range}%"
    StickFeel.CURVE -> words.get(f.curve.label)
    StickFeel.GATE -> words.get(if (f.gate) R.string.common_on else R.string.common_off)
    StickFeel.INVERT -> words.get(f.invert.label)
    StickFeel.SWAP -> words.get(if (f.swap) R.string.common_on else R.string.common_off)
    StickFeel.ANTI -> "${f.antiDeadZone}%"
    else -> "${f.triggerThreshold}%"
}

fun feelLabel(words: Words, row: String) = words.get(when (row) {
    StickFeel.RANGE -> R.string.stickfeel_row_range
    StickFeel.CURVE -> R.string.stickfeel_row_curve
    StickFeel.GATE -> R.string.stickfeel_row_gate
    StickFeel.INVERT -> R.string.stickfeel_row_invert
    StickFeel.SWAP -> R.string.stickfeel_row_swap
    StickFeel.ANTI -> R.string.stickfeel_row_anti
    else -> R.string.stickfeel_row_trigger
})

private fun feelText(words: Words, row: String) = words.get(when (row) {
    StickFeel.RANGE -> R.string.stickfeel_help_range
    StickFeel.CURVE -> R.string.stickfeel_help_curve
    StickFeel.GATE -> R.string.stickfeel_help_gate
    StickFeel.INVERT -> R.string.stickfeel_help_invert
    StickFeel.SWAP -> R.string.stickfeel_help_swap
    StickFeel.ANTI -> R.string.stickfeel_help_anti
    else -> R.string.stickfeel_help_trigger
})

/** The choices of a row that opens a popup (Response curve, Octagon gate, Invert, Swap). */
internal fun feelChoices(words: Words, f: StickFeel, row: String): List<Pair<Choice, StickFeel>> = when (row) {
    StickFeel.CURVE -> StickCurve.entries.map { Choice(words.get(it.label), words.get(it.detail), it == f.curve) to f.copy(curve = it) }
    StickFeel.GATE -> listOf(
        Choice(words.get(R.string.common_off), words.get(R.string.stickfeel_gate_off_detail), !f.gate) to f.copy(gate = false),
        Choice(words.get(R.string.common_on), words.get(R.string.stickfeel_gate_on_detail), f.gate) to f.copy(gate = true))
    StickFeel.INVERT -> StickInvert.entries.map { Choice(words.get(it.label), it.detail?.let { d -> words.get(d) }, it == f.invert) to f.copy(invert = it) }
    else -> listOf(Choice(words.get(R.string.common_off), null, !f.swap) to f.copy(swap = false),
        Choice(words.get(R.string.common_on), words.get(R.string.stickfeel_swap_on_detail), f.swap) to f.copy(swap = true))
}

private val STEP_ROWS = setOf(StickFeel.RANGE, StickFeel.ANTI, StickFeel.TRIGGER)

/**
 * Controls › Stick feel (mockup 2026-11-07, screens 2-7 and 9): the rows on the left, a live
 * preview on the right. Range and the Advanced rows change with Left / Right, the others open
 * their choices ([onChoice]). In the popup the stick only moves the preview; the D-pad moves
 * between rows. [changed]: the rows a game has of its own (dots); [allGames]: what All games uses.
 */
@Composable
fun StickFeelPopup(player: Int, setup: PlayerSetup, changed: Set<String>, allGames: StickFeel?, startRow: String,
                   onDismiss: () -> Unit, onSet: (StickFeel) -> Unit, onReset: (String) -> Unit, onChoice: (String) -> Unit) {
    val f = setup.feel
    var row by remember { mutableStateOf(startRow) }
    var axes by remember { mutableStateOf(FloatArray(6)) }
    val words = rememberWords()
    val y = Hint("Y", stringResource(if (allGames == null) R.string.hint_reset_to_default else R.string.hint_use_global))
    JoeyDialog(onDismiss = onDismiss, width = 700.dp,
        hints = listOf(if (row in STEP_ROWS) Hint("◀▶", stringResource(R.string.hint_change)) else Hint("A", stringResource(R.string.hint_change)), y,
            Hint("B", stringResource(R.string.hint_close))),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_Y) onReset(row) }) {
        Column {
            StickWatch { axes = it } // the dialog's own window
            PopupTitle(stringResource(R.string.stickfeel_title, player + 1))
            com.joeysretro.joey64.launcher.components.TwoColumns(Modifier.weight(1f, fill = false), gap = 18.dp, left = {
                    @Composable
                    fun step(k: String, steps: IntRange, cur: Int, set: (Int) -> StickFeel) =
                        StepRow(feelLabel(words, k), feelValue(words, f, k), steps, cur, row == k, first = startRow == k, dot = k in changed,
                            onFocused = { if (it) row = k }) { onSet(set(it)) }
                    @Composable
                    fun pick(k: String) = JoeyRow(feelLabel(words, k), Modifier.initialFocus(startRow == k), value = feelValue(words, f, k) + "  ›",
                        sideways = true, dot = k in changed, onFocused = { if (it) row = k }) { onChoice(k) }
                    step(StickFeel.RANGE, StickFeel.RANGE_LIMITS, f.range) { f.copy(range = it) }
                    pick(StickFeel.CURVE)
                    pick(StickFeel.GATE)
                    pick(StickFeel.INVERT)
                    pick(StickFeel.SWAP)
                    SectionLabel(stringResource(R.string.stickfeel_section_advanced))
                    step(StickFeel.ANTI, StickFeel.ANTI_LIMITS, f.antiDeadZone) { f.copy(antiDeadZone = it) }
                    step(StickFeel.TRIGGER, StickFeel.TRIGGER_LIMITS, f.triggerThreshold) { f.copy(triggerThreshold = it) }
            }) {
                // Beside the rows; under them in one column.
                StickPreview(setup, axes, Modifier.width(228.dp).align(Alignment.CenterHorizontally))
            }
            PopupDivider()
            DescriptionLine(feelLabel(words, row), if (row in changed && allGames != null)
                stringResource(R.string.stickfeel_changed_for_game, feelValue(words, allGames, row)) else feelText(words, row))
        }
    }
}

/** The preview (screen 2): the stick's reach (round or the N64's gate), the dead zone, your stick (ring) and what the game gets (dot). */
@Composable
private fun StickPreview(setup: PlayerSetup, axes: FloatArray, modifier: Modifier) {
    val c = JoeyTheme.colors
    val right = setup.stick == StickSource.RightStick
    val split = if (setup.stick == StickSource.Split) {
        val input = androidx.compose.runtime.remember(setup) { com.joeysretro.joey64.controls.PlayerInput(setup) }
        input.setAxes(axes[0], axes[1], axes[2], axes[3])
        input.setTriggers(axes[4], axes[5])
        input.splitX to input.splitY
    } else null
    val rx = split?.first ?: if (right) axes[2] else axes[0]
    // With the triggers on the stick, up and down are theirs: R2 up, L2 down.
    val ry = split?.second ?: if (right) axes[3] else if (setup.stick.usesTriggers) axes[4] - axes[5] else axes[1]
    val (ox, oy) = if (setup.stick == StickSource.DPad) 0f to 0f
        else if (setup.stick.usesTriggers) setup.feel.applyTriggers(axes[0], axes[1], axes[4], axes[5], setup.deadZone)
        else setup.feel.apply(rx, ry, setup.deadZone)
    Column(modifier.joeyFill(c.page, RoundedCornerShape(10.dp)).border(1.dp, c.separator, RoundedCornerShape(10.dp)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(if (setup.stick == StickSource.DPad) R.string.stickfeel_preview_dpad else R.string.stickfeel_preview_try),
            style = JoeyTheme.type.small, color = c.textDim, textAlign = TextAlign.Center)
        Canvas(Modifier.size(180.dp).padding(top = 4.dp)) {
            val mid = Offset(size.width / 2, size.height / 2)
            val r = size.minDimension / 2 / 1.3f
            val gate = Path().apply {
                if (setup.feel.gate) {
                    for (i in 0..7) {
                        val a = i * Math.PI / 4
                        val k = r * StickFeel.octagon(cos(a).toFloat(), sin(a).toFloat())
                        val p = Offset(mid.x + cos(a).toFloat() * k, mid.y - sin(a).toFloat() * k)
                        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                    close()
                } else addOval(androidx.compose.ui.geometry.Rect(mid, r))
            }
            drawPath(gate, c.chip)
            drawPath(gate, c.border, style = Stroke(2.dp.toPx()))
            drawLine(c.separator, Offset(mid.x - r, mid.y), Offset(mid.x + r, mid.y))
            drawLine(c.separator, Offset(mid.x, mid.y - r), Offset(mid.x, mid.y + r))
            drawCircle(c.separator, r * setup.deadZone / 100f, mid)
            val lim = size.minDimension / 2 - 6.dp.toPx()
            fun at(x: Float, y: Float) = Offset(mid.x + (x * r).coerceIn(-lim, lim), mid.y + (y * r).coerceIn(-lim, lim))
            if (setup.stick != StickSource.DPad) drawCircle(c.textDim, 6.dp.toPx(), at(rx, ry), style = Stroke(2.dp.toPx()))
            drawCircle(c.gold, 6.dp.toPx(), at(ox, oy))
        }
        Text(stringResource(R.string.stickfeel_preview_n64, (ox * 80).roundToInt(), (-oy * 80).roundToInt()), style = JoeyTheme.type.small, color = c.text,
            modifier = Modifier.padding(top = 4.dp))
        Text(stringResource(R.string.stickfeel_preview_key), style = JoeyTheme.type.small, color = c.textDim)
    }
}
