package com.joeysretro.joey64.controls

import android.view.KeyEvent

/** One controller's hotkeys in a game. */
class HotkeyPad(val keys: Hotkeys) {
    /** The device its hotkey button is held on; [NONE]: on none. */
    var heldOn = NONE

    companion object { const val NONE = Int.MIN_VALUE }
}

/**
 * A button pressed as a hotkey, until it's let go. What it does is settled on the press, so its release ends that, whatever
 * the controller's buttons mean by then (an identical controller went and this one has another number).
 */
class HotkeyPress(val device: Int, val code: Int, val action: HotkeyAction, val pad: HotkeyPad,
                  /** With the hotkey button held, not on its own. */ val withButton: Boolean,
                  /** A trigger's or D-pad's axis gave it; its key, should it come too, is this same press. */ var byAxis: Boolean = false) {
    /** Its action has ended already; the button is still down, so the game doesn't see it yet. */
    var over = false
}

/** The hotkeys pressed now, by controller and button: one controller's release or departure ends only what it started. */
class HotkeyPresses {
    private val on = LinkedHashMap<Pair<Int, Int>, HotkeyPress>()

    operator fun get(device: Int, code: Int): HotkeyPress? = on[device to code]

    fun press(x: HotkeyPress) { on[x.device to x.code] = x }

    /** [device]'s button is up: its press, to be ended ([ends]). */
    fun take(device: Int, code: Int): HotkeyPress? = on.remove(device to code)

    /** Controller [device] went: its presses, whose releases never come. */
    fun gone(device: Int): List<HotkeyPress> = on.values.filter { it.device == device }.onEach { on.remove(it.device to it.code) }

    /** The presses made with the hotkey button of [pad], which [device] just let go: they end with it. */
    fun withButtonOf(pad: HotkeyPad, device: Int): List<HotkeyPress> = on.values.filter { it.withButton && (it.pad === pad || it.device == device) }

    /**
     * Ends [x]. False when there's nothing to stop: it had ended before, or another press holds the same thing (fast-forward
     * counts its own holds, [FastForwardState]).
     */
    fun ends(x: HotkeyPress): Boolean {
        if (x.over) return false
        x.over = true
        return isFastForward(x) || on.values.none { it !== x && !it.over && it.action == x.action }
    }

    /** Everything held ends without a release. */
    fun clear() = on.clear()

    companion object {
        fun isFastForward(x: HotkeyPress) = x.action == HotkeyAction.FastForward || x.action == HotkeyAction.FastForwardHold
    }
}

/** A D-pad that reports only a hat, as presses of the D-pad's keys, for the hotkeys (as [TriggerKeys] for the triggers). */
class HatKeys {
    /** Per input device: the directions down now, as bits in [CODES]' order. */
    private val on = HashMap<Int, Int>()

    /** The presses and releases the hat's new place gives, as (key code, down), the releases first. */
    fun moved(device: Int, x: Float, y: Float): List<Pair<Int, Boolean>> {
        val now = (if (x < -0.5f) 1 else 0) or (if (x > 0.5f) 2 else 0) or (if (y < -0.5f) 4 else 0) or (if (y > 0.5f) 8 else 0)
        val was = on.put(device, now) ?: 0
        if (now == was) return emptyList()
        return CODES.indices.filter { (was and now.inv()) shr it and 1 != 0 }.map { CODES[it] to false } +
            CODES.indices.filter { (now and was.inv()) shr it and 1 != 0 }.map { CODES[it] to true }
    }

    fun gone(device: Int) { on.remove(device) }

    /** The game missed what came meanwhile: the next push is a press. */
    fun clear() = on.clear()

    private companion object {
        val CODES = listOf(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)
    }
}
