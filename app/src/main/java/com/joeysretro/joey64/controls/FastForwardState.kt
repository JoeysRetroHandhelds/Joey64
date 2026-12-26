package com.joeysretro.joey64.controls

/**
 * What keeps fast-forward on: switched on (the Fast-forward hotkey on Toggle, a tap on the touch button), the Fast-forward
 * hotkey held (Hold, Adaptive), and the Hold to fast-forward hotkey held. It runs while any of them does, so letting go of
 * one leaves it on for the others. The held ones are kept by the controller holding them (its device id): another one's
 * release doesn't end them, and a controller that goes away does.
 */
class FastForwardState {
    var switched = false
    private val heldBy = HashSet<Int>()
    private val holdBy = HashSet<Int>()

    /** The Fast-forward hotkey is held (Hold and Adaptive). */
    val held: Boolean get() = heldBy.isNotEmpty()
    /** Hold to fast-forward is held. */
    val hold: Boolean get() = holdBy.isNotEmpty()

    val on: Boolean get() = switched || held || hold

    /** Adaptive's trigger sets the speed only while nothing else keeps fast-forward on. */
    val byTrigger: Boolean get() = held && !switched && !hold

    /** Whether controller [id] holds the Fast-forward hotkey. */
    fun heldBy(id: Int) = id in heldBy

    /** The Fast-forward hotkey on Toggle: also while the other button is held, and it stays on after that one is let go. */
    fun toggle() { switched = !switched }

    /** The Fast-forward hotkey on Hold or Adaptive; let go, it also ends one switched on before the mode was changed. */
    fun modeKey(id: Int, down: Boolean) { if (down) heldBy += id else { heldBy -= id; switched = false } }

    fun holdKey(id: Int, down: Boolean) { if (down) holdBy += id else holdBy -= id }

    /** Controller [id]'s hotkey button was let go: what it held with that button ends, a hotkey on its own goes on. */
    fun hotkeyUp(id: Int, modeAlone: Boolean, holdAlone: Boolean) { if (!modeAlone) heldBy -= id; if (!holdAlone) holdBy -= id }

    /** Controller [id] went away: its buttons' release never comes. */
    fun gone(id: Int) { heldBy -= id; holdBy -= id }

    /** Everything held ends: the release may go to another window. */
    fun release() { heldBy.clear(); holdBy.clear() }

    /** Slow motion or rewind takes over. */
    fun clear() { switched = false; release() }
}
