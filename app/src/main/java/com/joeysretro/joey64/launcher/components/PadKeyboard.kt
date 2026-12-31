package com.joeysretro.joey64.launcher.components

import com.joeysretro.joey64.launcher.theme.fitted
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.PadDevices
import com.joeysretro.joey64.launcher.components.KeyboardModel.Kind
import com.joeysretro.joey64.launcher.layout.RemoteKeys
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/** What the keyboard does to the field it types in. */
interface KeyboardField {
    fun insert(c: Char)
    /** False when nothing was left to delete. */
    fun delete(): Boolean
    fun cursor(by: Int)
    fun clear()
    fun isEmpty(): Boolean
    fun done()
    fun android()
    fun close()
    /** Another field types now: this one stops, and leaves the focus where it went. */
    fun retire()
}

/**
 * The presses a keyboard took, by controller and button: two can hold the same one. A press belongs to the time the keyboard
 * was open when it came ([session]): held on into another field it does nothing there, and its release is nobody else's.
 */
class HeldPresses {
    private val held = HashMap<Pair<Int, Int>, Int>()

    /** True when this event only goes on with a press of an earlier [session] (null: closed now), or lets go of one it took. */
    fun swallows(device: Int, code: Int, up: Boolean, again: Boolean, session: Int?): Boolean {
        val key = device to code
        if (up) return held.remove(key) != null
        if (again) return held[key].let { it != null && it != session }
        held -= key // a new press: the one before was let go unseen
        return false
    }
    fun take(device: Int, code: Int, session: Int) { held[device to code] = session }
    fun has(device: Int, code: Int) = device to code in held
}

/**
 * Joey64's own keyboard (keyboard drawing 2026-12-26, issue 26): one for every text field, worked with a controller or a
 * remote. A field that starts typing opens it ([open]) and closes it; the window the field is in draws it above the hint
 * row ([PadKeyboardBar]) and offers it every key first ([key]). Focus stays in the field, so its cursor shows and a real
 * keyboard still types; the lit key is the keyboard's own. Nothing typed is kept, and no key is logged while it is open.
 */
object PadKeyboard {
    class Session(val view: View, val model: KeyboardModel, val field: KeyboardField, /** Done's word: Done, Save, Sign in. */ val doneWord: Int,
                  /** Select shows or hides a password; null elsewhere. */ val show: (() -> Unit)?) {
        internal val id = ++opened
        // The device a letter was typed on: its arrows and Enter are the field's from then on.
        internal var typedOn = Int.MIN_VALUE
        internal var fieldBottom by mutableFloatStateOf(0f)
        internal var top by mutableFloatStateOf(0f)
        /** How far the page or card goes up so the field shows above the keyboard. */
        internal val shift get() = if (top > 0f) (fieldBottom - top).coerceAtLeast(0f) else 0f
        val pads = PadDevices.pads()
        val stickPress = pads.any { it.hasKeys(KeyEvent.KEYCODE_BUTTON_THUMBL)[0] }
    }

    var session by mutableStateOf<Session?>(null)
        private set

    /** The last thing used was a finger, not a button (Settings › Appearance › Keyboard, Auto). */
    @Volatile var tapped = false

    // The field that types, on either keyboard: there's one at a time.
    private var typist: KeyboardField? = null

    /** [f] starts typing, by a press or a tap. Whichever field typed before stops, so nothing meant for [f] lands there. */
    fun starts(f: KeyboardField) {
        val old = typist
        typist = f
        if (old !== f) old?.retire()
    }
    fun ends(f: KeyboardField) { if (typist === f) typist = null }

    fun open(s: Session) { session = s }
    fun close(s: Session?) { if (s != null && session === s) session = null }

    /** The keyboard's session when it's up in [view]'s window. */
    fun on(view: View): Session? = session?.takeIf { it.view === view }

    private var opened = 0
    private val held = HeldPresses()

    /** Offered every key of the window with [root] before that window: true when it was the keyboard's. */
    fun key(e: KeyEvent, tv: Boolean, root: View): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && e.keyCode !in VOLUME) tapped = false
        val s = session?.takeIf { it.view.rootView === root }
        if (held.swallows(e.deviceId, e.keyCode, e.action == KeyEvent.ACTION_UP, e.repeatCount > 0, s?.id)) return true
        if (s == null) return false
        if (e.keyCode in VOLUME || e.isSystem && e.keyCode != KeyEvent.KEYCODE_BACK && e.keyCode != KeyEvent.KEYCODE_MENU) return false
        val pad = RemoteKeys.fromPad(e)
        if (!pad && e.isPrintingKey) { s.typedOn = e.deviceId; return false }
        if (!pad && e.deviceId == s.typedOn && e.keyCode !in CLOSE) return false
        if (e.keyCode !in OURS && !KeyEvent.isGamepadButton(e.keyCode)) return false
        RemoteKeys.note(e, tv)
        if (e.action != KeyEvent.ACTION_DOWN) return true
        // A button already down when the keyboard opened does nothing until it's pressed again.
        if (e.repeatCount > 0 && !held.has(e.deviceId, e.keyCode)) return true
        held.take(e.deviceId, e.keyCode, s.id)
        press(s, e.keyCode, e.repeatCount > 0, e.eventTime)
        return true
    }

    private fun press(s: Session, code: Int, again: Boolean, now: Long) {
        val m = s.model
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> m.move(0, -1, again); KeyEvent.KEYCODE_DPAD_DOWN -> m.move(0, 1, again)
            KeyEvent.KEYCODE_DPAD_LEFT -> m.move(-1, 0, again); KeyEvent.KEYCODE_DPAD_RIGHT -> m.move(1, 0, again)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> use(s, m.lit, again, now)
            KeyEvent.KEYCODE_BUTTON_X -> use(s, KeyboardModel.Key(Kind.Delete), again, now)
            KeyEvent.KEYCODE_BUTTON_Y -> use(s, KeyboardModel.Key(Kind.Space), again, now)
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_MENU -> use(s, KeyboardModel.Key(Kind.Done), again, now)
            KeyEvent.KEYCODE_BUTTON_L1 -> use(s, KeyboardModel.Key(Kind.Left), again, now)
            KeyEvent.KEYCODE_BUTTON_R1 -> use(s, KeyboardModel.Key(Kind.Right), again, now)
            KeyEvent.KEYCODE_BUTTON_L2 -> use(s, KeyboardModel.Key(Kind.Symbols), again, now)
            KeyEvent.KEYCODE_BUTTON_THUMBL -> use(s, KeyboardModel.Key(Kind.Shift), again, now)
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (!again) s.show?.invoke()
            in CLOSE -> if (!again) s.field.close()
        }
    }

    /** [k] pressed; [again]: held down, which only letters, Space, Delete and the cursor go on with. */
    fun use(s: Session, k: KeyboardModel.Key, again: Boolean, now: Long) {
        val m = s.model
        when (k.kind) {
            Kind.Char -> s.field.insert(m.type(k.char))
            Kind.Space -> s.field.insert(' ')
            Kind.Delete -> if (s.field.delete() && s.field.isEmpty()) m.emptied()
            Kind.Left -> s.field.cursor(-1)
            Kind.Right -> s.field.cursor(1)
            else -> if (!again) when (k.kind) {
                Kind.NewLine -> s.field.insert('\n')
                Kind.Clear -> { s.field.clear(); m.emptied() }
                Kind.Shift -> m.pressShift(now)
                Kind.Symbols -> m.toggleSymbols()
                Kind.Done -> s.field.done()
                Kind.Android -> s.field.android()
                else -> {}
            }
        }
    }

    private val VOLUME = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
    private val CLOSE = setOf(KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)
    private val OURS = CLOSE + setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU)
}

/** The hint row while the keyboard is up in this window, else null. */
@Composable
fun padKeyboardHints(): List<Hint>? {
    val s = PadKeyboard.on(LocalView.current) ?: return null
    val type = Hint("A", stringResource(R.string.hint_type))
    val close = Hint("B", stringResource(R.string.hint_close))
    if (RemoteKeys.active || s.pads.isEmpty()) return listOf(type, close)
    return listOfNotNull(type, Hint("X", stringResource(R.string.hint_delete)), Hint("Y", stringResource(R.string.keyboard_space)),
        s.show?.let { Hint("Select", stringResource(R.string.hint_show)) }, Hint("Start", stringResource(s.doneWord)), close)
}

/** The page or card a field is in goes up when the keyboard would cover the field. */
@Composable
fun Modifier.abovePadKeyboard(): Modifier {
    val s = PadKeyboard.on(LocalView.current) ?: return this
    return graphicsLayer { translationY = -s.shift }
}

/** Tells the keyboard where its field ends. */
internal fun Modifier.padKeyboardField(session: PadKeyboard.Session?): Modifier = if (session == null) this else
    onGloballyPositioned { session.fieldBottom = it.positionInWindow().y + it.size.height + session.shift }

/** The keyboard, at the bottom of the window its field is in. */
@Composable
fun PadKeyboardBar(modifier: Modifier = Modifier) {
    val s = PadKeyboard.on(LocalView.current) ?: return
    val c = JoeyTheme.colors
    val m = s.model
    val tall = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val gap = if (tall < 400.dp) 4.dp else 6.dp
    // Five rows in half the screen at most, and never taller than a thumb needs.
    val keyHeight = ((tall * 0.5f - gap * 6) / 5).coerceIn(20.dp, 38.dp)
    val margin = with(LocalDensity.current) { 6.dp.toPx() }
    Column(modifier.fillMaxWidth().onGloballyPositioned { s.top = it.positionInWindow().y - margin }.background(c.bars.hint)
        .pointerInput(Unit) { detectTapGestures { } }, horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalDivider(thickness = 1.dp, color = c.border)
        BoxWithConstraints(Modifier.widthIn(max = 820.dp).fillMaxWidth().padding(horizontal = 10.dp, vertical = gap + 2.dp)) {
            val room = maxWidth
            m.pack(packedWidths(room, gap))
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                m.rows.forEachIndexed { r, row ->
                    val unit = (room + gap) / m.units(row)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        row.forEachIndexed { i, k -> KeyCap(s, k, r, i, unit * k.span - gap, keyHeight) }
                    }
                }
            }
        }
    }
}

/** The last row's key widths when a word there doesn't fit its usual key; null when all do. Space takes what is left. */
@Composable
private fun packedWidths(room: Dp, gap: Dp): List<Int>? {
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    val style = JoeyTheme.type.small
    val words = listOf(R.string.keyboard_shift, R.string.keyboard_symbols, R.string.keyboard_space, R.string.keyboard_android, R.string.hint_clear).map { stringResource(it) }
    val density = LocalDensity.current
    return remember(words, room, gap, density, style) {
        with(density) {
            val need = words.map { measure.measure(it, style, maxLines = 1, softWrap = false).size.width + 8.dp.roundToPx() + gap.roundToPx() }
            val usual = ((room + gap) / KeyboardModel.COLUMNS * 4).roundToPx()
            if (need.filterIndexed { i, _ -> i != 2 }.all { it <= usual }) null
            else (room + gap).roundToPx().minus(need.sum()).coerceAtLeast(0).let { left ->
                // Half of what is left goes to Space, the rest is shared, so the short words don't get the narrowest keys.
                need.mapIndexed { i, w -> w + if (i == 2) left - left / 8 * 4 else left / 8 }
            }
        }
    }
}

@Composable
private fun KeyCap(s: PadKeyboard.Session, k: KeyboardModel.Key, r: Int, i: Int, width: Dp, height: Dp) {
    val c = JoeyTheme.colors
    val m = s.model
    val lit = m.row == r && m.col == i
    val on = k.kind == Kind.Shift && m.capitals
    val shape = RoundedCornerShape(7.dp)
    val word = when (k.kind) {
        Kind.Char -> m.shown(k.char).toString()
        Kind.Delete -> stringResource(R.string.hint_delete)
        Kind.Done -> stringResource(s.doneWord)
        Kind.NewLine -> stringResource(R.string.keyboard_new_line)
        Kind.Left -> "◀"; Kind.Right -> "▶"
        Kind.Android -> stringResource(R.string.keyboard_android)
        Kind.Shift -> stringResource(R.string.keyboard_shift)
        Kind.Symbols -> if (m.symbols) "abc" else stringResource(R.string.keyboard_symbols)
        Kind.Space -> stringResource(R.string.keyboard_space)
        Kind.Clear -> stringResource(R.string.hint_clear)
    }
    val badge = when (k.kind) {
        Kind.Delete -> "X"; Kind.Done -> "Start"; Kind.Left -> "L1"; Kind.Right -> "R1"; Kind.Symbols -> "L2"; Kind.Space -> "Y"
        Kind.Shift -> if (s.stickPress) "L3" else null
        else -> null
    }.takeIf { !RemoteKeys.active && s.pads.isNotEmpty() && width >= (if (k.kind == Kind.Left || k.kind == Kind.Right) 44.dp else if (k.kind == Kind.Space) 66.dp else 78.dp) }
    // A word too wide for its key at a large text size is drawn a little smaller, never cut.
    val small = JoeyTheme.type.small
    val measure = androidx.compose.ui.text.rememberTextMeasurer()
    val density = LocalDensity.current
    val wordWidth = remember(word, small, density) { with(density) { measure.measure(word, small, maxLines = 1, softWrap = false).size.width.toDp() } }
    val wordStyle = small.fitted(wordWidth, width - 4.dp)
    val ink = when { on -> c.navy; lit -> if (c.isDark) c.accent else c.navy; else -> c.text }
    Row(
        Modifier.height(height).widthIn(min = width, max = width)
            .background(if (on) c.accent else if (lit && !c.isDark) c.accent else c.chip, shape)
            .then(if (lit) Modifier.border(3.dp, if (on || !c.isDark) c.text else c.accent, shape) else Modifier)
            .pointerInput(s, k) {
                awaitEachGesture {
                    awaitFirstDown()
                    m.light(r, i)
                    // Typed as the finger lifts; slid off the key, nothing is typed.
                    var up = false
                    val let = withTimeoutOrNull(HOLD_START_MS) { up = waitForUpOrCancellation() != null; true } != null
                    if (let && !up) return@awaitEachGesture
                    PadKeyboard.use(s, k, again = false, now = android.os.SystemClock.uptimeMillis())
                    // Held: a letter, Space, Delete and the cursor go on, as on a held button.
                    if (!let) while (withTimeoutOrNull(HOLD_EVERY_MS) { waitForUpOrCancellation(); true } == null) PadKeyboard.use(s, k, again = true, now = 0L)
                }
            },
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (k.kind == Kind.Left || k.kind == Kind.Right) Arrow(k.kind == Kind.Left, ink)
        else Text(word, style = if (k.kind == Kind.Char) JoeyTheme.type.row else wordStyle, color = ink, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        if (badge != null) KeyBadge(badge)
    }
}

/** Drawn: Rubik has no triangles, and the fallback font's sit off centre. */
@Composable
private fun Arrow(left: Boolean, ink: androidx.compose.ui.graphics.Color) = androidx.compose.foundation.Canvas(Modifier.height(9.dp).widthIn(min = 8.dp, max = 8.dp)) {
    val p = androidx.compose.ui.graphics.Path()
    val from = if (left) size.width else 0f
    p.moveTo(from, 0f); p.lineTo(size.width - from, size.height / 2); p.lineTo(from, size.height); p.close()
    drawPath(p, ink)
}

private const val HOLD_START_MS = 400L
private const val HOLD_EVERY_MS = 60L
