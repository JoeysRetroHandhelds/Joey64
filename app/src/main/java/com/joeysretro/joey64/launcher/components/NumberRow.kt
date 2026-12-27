package com.joeysretro.joey64.launcher.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlin.math.roundToInt

/**
 * A number with its bar under it: Left / Right by one (held it speeds up, [HeldNumber]), a finger drags the bar, and A or
 * a tap on the row types it on the [NumberPad]. [text]: the number as the row shows it, "120%".
 */
@Composable
fun NumberRow(label: String, value: Int, range: IntRange, text: String, modifier: Modifier = Modifier, enabled: Boolean = true, dot: Boolean = false,
              detail: String? = null, set: Boolean = false, /** Places after the point: 2 when 115 is 1.15. */ decimals: Int = 0,
              /** After the number on the pad. */ unit: String = "%", padTitle: String = label,
              leading: (@Composable androidx.compose.foundation.layout.RowScope.(focused: Boolean) -> Unit)? = null,
              /** A does this instead of the pad. */ onPress: (() -> Unit)? = null,
              onFocused: ((Boolean) -> Unit)? = null, onSet: (Int) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    JoeyRow(label, modifier.numberKeys(value, range, enabled, onSet).semantics {
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat())
            if (enabled) setProgress { to -> onSet(to.roundToInt().coerceIn(range)); true }
        }, value = text, detail = detail, enabled = enabled, sideways = true, dot = dot, set = set, onFocused = onFocused, leading = leading,
        below = { _, touched -> NumberBar(value, range, enabled, onTouch = touched, onSet = onSet) }) { if (onPress != null) onPress() else typing = true }
    if (typing) NumberPad(padTitle, value, range, decimals, unit, onDismiss = { typing = false }) { typing = false; if (it != value) onSet(it) }
}

/** Left / Right for a number, on whatever has the focus. */
@Composable
fun Modifier.numberKeys(value: Int, range: IntRange, enabled: Boolean = true, onSet: (Int) -> Unit): Modifier {
    val held = remember { HeldNumber() }
    // The row's own count: presses can come faster than the saved value comes back.
    val at = remember(value) { intArrayOf(value) }
    val now by rememberUpdatedState(at)
    val set by rememberUpdatedState(onSet)
    return onPreviewKeyEvent { e ->
        val n = e.nativeKeyEvent
        val dir = when (n.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        if (dir == 0 || !enabled) return@onPreviewKeyEvent false
        if (n.action == KeyEvent.ACTION_DOWN) {
            val to = held.press(dir, n.repeatCount > 0, n.eventTime, now[0], range)
            if (to != now[0]) { now[0] = to; set(to) }
        } else held.release()
        true
    }
}

/** The bar: dragged or tapped it stops on every whole number. [onTouch]: a finger is on it. */
@Composable
fun NumberBar(value: Int, range: IntRange, enabled: Boolean = true, modifier: Modifier = Modifier, onTouch: () -> Unit = {}, onSet: (Int) -> Unit) {
    val c = JoeyTheme.colors
    val set by rememberUpdatedState(onSet)
    val touch by rememberUpdatedState(onTouch)
    var last by remember(value) { mutableIntStateOf(value) }
    val part = ((value - range.first).toFloat() / (range.last - range.first).coerceAtLeast(1)).coerceIn(0f, 1f)
    // Less on the left in every language, as Left on the pad.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth().height(22.dp).alpha(if (enabled) 1f else 0.4f).then(if (!enabled) Modifier else Modifier
            .pointerInput(range) {
                detectTapGestures { p -> touch(); numberAt(p.x, size.width, KNOB.toPx(), range).let { if (it != last) { last = it; set(it) } } }
            }
            .pointerInput(range) {
                fun go(x: Float) = numberAt(x, size.width, KNOB.toPx(), range).let { if (it != last) { last = it; set(it) } }
                detectHorizontalDragGestures(onDragStart = { touch(); go(it.x) }) { ch, _ -> ch.consume(); go(ch.position.x) }
            }), contentAlignment = Alignment.CenterStart) {
            ThinBar(part, Modifier.fillMaxWidth())
            Box(Modifier.offset(x = (maxWidth - KNOB) * part).size(KNOB).background(c.value, CircleShape))
        }
    }
}

private val KNOB = 14.dp

/** The number under a finger at [x] of a bar [width] wide, its knob [knob]: the ends are reached half a knob early. */
internal fun numberAt(x: Float, width: Int, knob: Float, range: IntRange): Int {
    val part = if (width <= knob) 0f else ((x - knob / 2) / (width - knob)).coerceIn(0f, 1f)
    return range.first + (part * (range.last - range.first)).roundToInt()
}

private enum class PadKey { Delete, Done, Point, Sign }

/** Types an exact number: the range under the field, Done only while the number is in it. */
@Composable
fun NumberPad(title: String, value: Int, range: IntRange, decimals: Int, unit: String, onDismiss: () -> Unit, onDone: (Int) -> Unit) {
    val c = JoeyTheme.colors
    val model = remember { NumberPadModel(range, decimals, value) }
    var version by remember { mutableIntStateOf(0) }
    // Typed on a real keyboard last: its Enter is Done, not the lit key.
    var typed by remember { mutableStateOf(false) }
    @Suppress("UNUSED_EXPRESSION") version
    val fits = model.fits
    fun done() { if (model.fits) onDone(model.number!!) }
    fun use(key: Any) {
        when (key) {
            is Int -> model.digit(key)
            PadKey.Delete -> model.delete()
            PadKey.Point -> model.point()
            PadKey.Sign -> model.sign()
            else -> return done()
        }
        version++
    }
    JoeyDialog(onDismiss = onDismiss, width = 320.dp, onOptions = ::done,
        hints = listOf(Hint("A", stringResource(R.string.hint_type)), Hint("X", stringResource(R.string.hint_delete)),
            Hint("Start", stringResource(R.string.hint_done)), Hint("B", stringResource(R.string.hint_cancel))),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X) use(PadKey.Delete) }) {
        val tall = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        val extra = listOfNotNull(PadKey.Sign.takeIf { range.first < 0 }, PadKey.Point.takeIf { decimals > 0 })
        val rows: List<List<Any>> = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9)) +
            when (extra.size) {
                0 -> listOf(listOf(PadKey.Delete, 0, PadKey.Done))
                1 -> listOf(listOf(extra[0], 0, PadKey.Delete), listOf(PadKey.Done))
                else -> listOf(listOf(extra[0], 0, extra[1]), listOf(PadKey.Delete, PadKey.Done))
            }
        val keyHeight = ((tall - 190.dp) / rows.size - 6.dp).coerceIn(26.dp, 46.dp)
        Column(Modifier.padding(horizontal = 8.dp).padding(bottom = 6.dp).onPreviewKeyEvent { e ->
            val n = e.nativeKeyEvent
            val key: Any? = when (n.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> n.keyCode - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> n.keyCode - KeyEvent.KEYCODE_NUMPAD_0
                KeyEvent.KEYCODE_DEL -> PadKey.Delete
                KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_NUMPAD_COMMA -> PadKey.Point
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> PadKey.Sign
                KeyEvent.KEYCODE_NUMPAD_ENTER -> PadKey.Done
                KeyEvent.KEYCODE_ENTER -> if (typed) PadKey.Done else null
                else -> null
            }
            if (key == null) { if (n.action == KeyEvent.ACTION_DOWN) typed = false; return@onPreviewKeyEvent false }
            // Done on the release: what opens under the pad mustn't get it.
            if (n.action == (if (key == PadKey.Done) KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN)) { typed = key != PadKey.Done; use(key) }
            true
        }) {
            PopupTitle(title)
            Text(model.text + unit, style = JoeyTheme.type.popupTitle, color = c.text, textAlign = TextAlign.End, maxLines = 1,
                modifier = Modifier.padding(horizontal = 4.dp).fillMaxWidth().background(c.page, RoundedCornerShape(8.dp))
                    .border(2.dp, c.accent, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
            Text(stringResource(R.string.number_pad_range, NumberPadModel.show(range.first, decimals), NumberPadModel.show(range.last, decimals)),
                style = JoeyTheme.type.small, color = if (fits) c.textDim else c.error, modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp))
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in rows) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (k in row) PadKeyCap(k, keyHeight, k != PadKey.Done || fits, Modifier.weight(1f).initialFocus(k == 5)) { typed = false; use(k) }
                }
            }
        }
    }
}

@Composable
private fun PadKeyCap(key: Any, height: androidx.compose.ui.unit.Dp, enabled: Boolean, modifier: Modifier, onPress: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    val shape = RoundedCornerShape(8.dp)
    val done = key == PadKey.Done && enabled
    val word = when (key) {
        PadKey.Delete -> stringResource(R.string.hint_delete)
        PadKey.Done -> stringResource(R.string.hint_done)
        PadKey.Point -> "."
        PadKey.Sign -> "−"
        else -> "$key"
    }
    val minus = stringResource(R.string.number_pad_minus)
    val point = stringResource(R.string.number_pad_point)
    Box(modifier.height(height)
        .then(if (done || focused && !c.isDark) Modifier.background(c.accent, shape) else Modifier.joeyFill(c.chip, shape))
        .then(if (focused) Modifier.border(3.dp, if (done || !c.isDark) c.text else c.accent, shape) else Modifier)
        .pressable(source, onClick = onPress)
        .semantics { if (!enabled) disabled(); if (key == PadKey.Sign) contentDescription = minus else if (key == PadKey.Point) contentDescription = point },
        contentAlignment = Alignment.Center) {
        Text(word, style = if (key is Int || key == PadKey.Point || key == PadKey.Sign) JoeyTheme.type.row else JoeyTheme.type.rowValue, maxLines = 1,
            fontWeight = if (done) FontWeight.Bold else null,
            color = if (done || focused && !c.isDark) c.navy else if (!enabled) c.textFaint else c.text)
    }
}
