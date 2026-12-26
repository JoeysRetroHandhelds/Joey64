package com.joeysretro.joey64.controls

/**
 * What keeps fast-forward on: switched on (the Fast-forward hotkey on Toggle, a tap on the touch button), the Fast-forward
 * hotkey held (Hold, Adaptive), and the Hold to fast-forward hotkey held. It runs while any of them does, so letting go of
 * one leaves it on for the others. The held ones are kept by the controller holding them (its device id), each with that
 * controller's hotkeys: another one's release doesn't end them, a controller that goes away does, and the speed is always
 * that of one still holding.
 */
class FastForwardState {
    private class Held(val keys: Hotkeys, var depth: Float)

    var switched = false
        private set
    private var switchKeys = Hotkeys()
    // The last pressed last.
    private val heldBy = LinkedHashMap<Int, Held>()
    private val holdBy = LinkedHashMap<Int, Hotkeys>()

    /** The Fast-forward hotkey is held (Hold and Adaptive). */
    val held: Boolean get() = heldBy.isNotEmpty()
    /** Hold to fast-forward is held. */
    val hold: Boolean get() = holdBy.isNotEmpty()

    val on: Boolean get() = switched || held || hold

    /** The hotkeys that say how fast: Hold to fast-forward's, else the ones it was switched on with, else the held one's. */
    val keys: Hotkeys get() = holdBy.values.lastOrNull() ?: if (switched) switchKeys else heldBy.values.lastOrNull()?.keys ?: switchKeys

    /** The speed now ([Hotkeys.FF_NO_LIMIT]: none); Adaptive's trigger sets it only while nothing else keeps fast-forward on. */
    val percent: Int get() {
        val h = heldBy.values.lastOrNull()
        return if (h != null && !switched && !hold && h.keys.ffAdaptive) Hotkeys.adaptiveSpeed(h.depth, h.keys.ffSpeed) else keys.ffSpeed
    }

    /** Whether controller [id] holds the Fast-forward hotkey. */
    fun heldBy(id: Int) = id in heldBy

    /** The Fast-forward hotkey on Toggle: also while the other button is held, and it stays on after that one is let go. */
    fun toggle(by: Hotkeys) { switch(!switched, by) }

    fun switch(on: Boolean, by: Hotkeys) { switched = on; if (on) switchKeys = by }

    /** The hotkeys were read again (nothing is held then). */
    fun reload(by: Hotkeys) { switchKeys = by }

    /** The Fast-forward hotkey on Hold or Adaptive, its trigger pressed [depth]; let go, it also ends one switched on before the mode was changed. */
    fun modeKey(id: Int, down: Boolean, by: Hotkeys, depth: Float = 0f) {
        heldBy.remove(id)
        if (down) heldBy[id] = Held(by, depth) else switched = false
    }

    /** Controller [id]'s trigger moved. */
    fun trigger(id: Int, depth: Float) { heldBy[id]?.depth = depth }

    fun holdKey(id: Int, down: Boolean, by: Hotkeys) { holdBy.remove(id); if (down) holdBy[id] = by }

    /** Controller [id]'s hotkey button was let go: what it held with that button ends, a hotkey on its own goes on. */
    fun hotkeyUp(id: Int, by: Hotkeys) {
        if (!by.isAlone(HotkeyAction.FastForward)) heldBy.remove(id)
        if (!by.isAlone(HotkeyAction.FastForwardHold)) holdBy.remove(id)
    }

    /** Controller [id] went away: its buttons' release never comes. */
    fun gone(id: Int) { heldBy.remove(id); holdBy.remove(id) }

    /** Everything held ends: the release may go to another window. */
    fun release() { heldBy.clear(); holdBy.clear() }

    /** Slow motion or rewind takes over. */
    fun clear() { switched = false; release() }
}
