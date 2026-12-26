package com.joeysretro.joey64.controls

import android.view.KeyEvent
import android.view.MotionEvent

/**
 * Trying a controller on View controller (controller-test mockup 2026-12-26): presses go through a [PlayerInput] of the
 * page's own, as the game screen's do, so what lights up is what the game would get; nothing here reaches a game or a
 * hotkey. [player] is the page's; [set] the players as they play ([ControlsSet.playing]); [hotkeys] this controller's.
 */
class PadTry(private val player: Int, private val set: ControlsSet, private val hotkeys: Hotkeys) {
    /** The line at the bottom: what was pressed, and what it does. */
    sealed interface Line {
        data object Idle : Line
        /** The game gets [buttons], or [stick] for a D-pad that moves the stick. */
        data class Gets(val input: PadInput, val buttons: List<N64Button>, val stick: Boolean) : Line
        data class Nothing(val input: PadInput) : Line
        data class HotkeyButton(val input: PadInput) : Line
        data class Action(val input: PadInput, val action: HotkeyAction, /** The hotkey button held with it. */ val with: Int?) : Line
        data class PlaysMacro(val input: PadInput, val name: String, val with: Int?) : Line
        /** Player 1's button that plays their second controller ([SecondPad]). */
        data class SecondGets(val input: PadInput, val buttons: List<N64Button>) : Line
        /** Another controller than this player's; [player] null: no player's. */
        data class OtherPad(val name: String, val player: Int?) : Line
    }

    data class State(val lit: Set<N64Button> = emptySet(), val x: Float = 0f, val y: Float = 0f, val line: Line = Line.Idle)

    private val input = PlayerInput(set.players[player])
    /** Player 1 plays both ports: the second one's, to say a button is that one's. */
    private val second = if (player == 0 && set.players[1].device == DeviceChoice.Second) PlayerInput(set.players[1]) else null
    private val both = listOfNotNull(input, second)

    private val down = HashSet<Int>()
    private var hotkeyHeld = false
    // Presses that were a hotkey's or a macro's: their releases are too.
    private val taken = HashSet<Int>()
    private val hat = BooleanArray(4)
    private val depth = FloatArray(2)
    private val hasAxis = BooleanArray(2)
    private val trigger = BooleanArray(2)

    private val axis = FloatArray(4)
    private var secondNow = 0

    var state = State(); private set

    companion object {
        private val HAT = intArrayOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
        private val TRIGGERS = intArrayOf(KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2)

        /** Which player a controller plays as, null for none. [matches]: whether a player's choice is this controller ([PadDevices.matches], a pad before the built-in controls). */
        fun playerOf(set: ControlsSet, builtIn: Boolean, matches: (DeviceChoice.Pad) -> Boolean): Int? {
            var p = set.players.indexOfFirst { val d = it.device; d is DeviceChoice.Pad && matches(d) }
            if (p < 0 && builtIn) p = set.players.indexOfFirst { it.device == DeviceChoice.BuiltIn }
            return p.takeIf { it >= 0 }
        }
    }

    /** A button of this player's controller, its code as [com.joeysretro.joey64.Controllers.faceKey] gives it. */
    fun key(code: Int, pressed: Boolean): State {
        val t = TRIGGERS.indexOf(code)
        // A trigger with a depth presses by that only, as in a game: its key copy comes at the first touch.
        if (t >= 0 && hasAxis[t] && code != hotkeys.button) return state
        return press(code, pressed)
    }

    private fun press(code: Int, pressed: Boolean): State {
        if (pressed == code in down) return state
        if (pressed) down += code else down -= code
        val i = PadInput.Key(code)
        if (code == hotkeys.button) { hotkeyHeld = pressed; return if (pressed) said(Line.HotkeyButton(i)) else state }
        if (!pressed) { if (!taken.remove(code)) both.forEach { it.key(code, false) }; read(); return state }
        notTheGames(i)?.let { taken += code; return said(it) }
        both.forEach { it.key(code, true) }
        return pressed(i)
    }

    /** What takes a press before the game: a hotkey, then a macro (MainActivity.dispatchKeyEvent's order). */
    private fun notTheGames(i: PadInput.Key): Line? {
        if (hotkeyHeld) hotkeys.actionFor(i.code, alone = false)?.let { return Line.Action(i, it, hotkeys.button) }
        val macros = set.players[player].macros
        if (hotkeyHeld) macros.firstOrNull { it.withHotkey && it.key == i.code }?.let { return Line.PlaysMacro(i, it.name, hotkeys.button) }
        hotkeys.actionFor(i.code, alone = true)?.let { return Line.Action(i, it, null) }
        return macros.firstOrNull { !it.withHotkey && it.key == i.code }?.let { Line.PlaysMacro(i, it.name, null) }
    }

    /** The controller's axes: the sticks calibrated as the game's, the hat, and how far the triggers are down. */
    fun axes(lx: Float, ly: Float, rx: Float, ry: Float, hatX: Float, hatY: Float, lt: Float, rt: Float): State {
        axis[0] = lx; axis[1] = ly; axis[2] = rx; axis[3] = ry
        both.forEach { it.setAxes(lx, ly, rx, ry) }
        sticks()
        val hats = booleanArrayOf(hatY < -0.5f, hatY > 0.5f, hatX < -0.5f, hatX > 0.5f)
        for (n in 0..3) if (hats[n] != hat[n]) { hat[n] = hats[n]; press(HAT[n], hats[n]) }
        for ((n, v) in floatArrayOf(lt, rt).withIndex()) {
            depth[n] = v
            if (v > 0.05f && !hasAxis[n]) {
                hasAxis[n] = true
                // Its key copy came first: let go of it, the axis holds the trigger from now on.
                if (TRIGGERS[n] in down) { down -= TRIGGERS[n]; if (!taken.remove(TRIGGERS[n])) both.forEach { it.key(TRIGGERS[n], false) } }
            }
        }
        triggers()
        return state
    }

    private fun triggers() {
        for (n in 0..1) {
            // Hotkeys and buttons nobody uses go by half way ([TriggerKeys]); the game's own by Stick feel's threshold.
            val now = depth[n] > if (trigger[n]) TriggerKeys.OFF else TriggerKeys.ON
            val edge = now != trigger[n]
            trigger[n] = now
            val i = PadInput.Key(TRIGGERS[n])
            if (edge && !now) taken -= i.code
            if (edge && now) notTheGames(i)?.let { taken += i.code; said(it) }
            fun d(m: Int) = if (TRIGGERS[m] in taken) 0f else depth[m]
            // One at a time, so a change is known by the trigger it came from.
            both.forEach { it.setTriggers(d(0), if (n == 0) lastR else d(1)) }
            if (n == 1) lastR = d(1)
            val was = state.lit; val wasSecond = secondNow
            read()
            val got = N64Button.entries.filter { it in state.lit && it !in was }
            val gotSecond = buttonsOf(secondNow and wasSecond.inv())
            when {
                got.isNotEmpty() -> said(Line.Gets(i, got, false))
                gotSecond.isNotEmpty() -> said(Line.SecondGets(i, gotSecond))
                !edge || !now || i.code in taken || i.code == hotkeys.button -> {}
                set.players[player].stick.usesTriggers -> said(Line.Gets(i, emptyList(), true))
                both.none { it.uses(i.code) } -> said(Line.Nothing(i))
            }
        }
    }
    private var lastR = 0f

    private fun buttonsOf(bits: Int) = N64Button.entries.filter { bits and (1 shl it.retroBit) != 0 }

    /** The players' buttons and stick as they are now. */
    private fun read() {
        val (x, y) = input.stick()
        state = state.copy(lit = buttonsOf(input.buttons()).toSet(), x = x, y = y)
        secondNow = second?.buttons() ?: 0
    }

    /** The sticks moved: C buttons on one are named by the direction that pressed them. */
    private fun sticks() {
        val was = state.lit
        read()
        val on = N64Button.entries.filter { it in state.lit && it !in was }
        on.firstNotNullOfOrNull { b -> set.players[player].inputs(b).firstOrNull { it is PadInput.Axis && pushed(it) } }
            ?.let { said(Line.Gets(it, on, false)) }
    }

    private fun pushed(a: PadInput.Axis): Boolean {
        val v = when (a.axis) {
            MotionEvent.AXIS_X -> axis[0]; MotionEvent.AXIS_Y -> axis[1]
            MotionEvent.AXIS_Z -> axis[2]; MotionEvent.AXIS_RZ -> axis[3]; else -> 0f
        }
        return if (a.positive) v > 0.5f else v < -0.5f
    }

    /** A button went down that no hotkey or macro has: what the game gets of it. */
    private fun pressed(i: PadInput.Key): State {
        val was = state; val wasSecond = secondNow
        read()
        // Tap to hold: the press that lets a button go is a press of that button too.
        val changed = N64Button.entries.filter { (it in state.lit) != (it in was.lit) }
        val changedSecond = buttonsOf(secondNow xor wasSecond)
        val s = set.players[player]
        return said(when {
            changed.isNotEmpty() -> Line.Gets(i, changed, false)
            state.x != was.x || state.y != was.y || i.code in HAT && s.stick.usesDPad -> Line.Gets(i, emptyList(), true)
            changedSecond.isNotEmpty() -> Line.SecondGets(i, changedSecond)
            // Held for the C buttons: it presses none by itself.
            i.code == s.cHoldPlayed()?.code -> Line.Gets(i, N64Button.C, false)
            // Its N64 button is held by another one already.
            input.uses(i.code) -> Line.Gets(i, N64Button.entries.filter { i in s.inputs(it) && it in state.lit }, false).takeIf { it.buttons.isNotEmpty() } ?: Line.Nothing(i)
            else -> Line.Nothing(i)
        })
    }

    /** A press on a controller that isn't this player's: nothing lights up. */
    fun other(name: String, player: Int?): State = said(Line.OtherPad(name, player))

    private fun said(l: Line): State { state = state.copy(line = l); return state }

    /** Lets go of everything (the window lost focus, the controller went). */
    fun release(): State {
        both.forEach { it.release() }
        down.clear(); taken.clear(); hotkeyHeld = false; hat.fill(false); depth.fill(0f); trigger.fill(false); lastR = 0f; axis.fill(0f); secondNow = 0
        state = State(line = state.line)
        return state
    }
}
