package com.joeysretro.joey64.controls

/**
 * What keeps fast-forward on: switched on (the Fast-forward hotkey on Toggle, a tap on the touch button), the Fast-forward
 * hotkey held (Hold, Adaptive), and the Hold to fast-forward hotkey held. It runs while any of them does, so letting go of
 * one leaves it on for the others.
 */
class FastForwardState {
    var switched = false
    /** The Fast-forward hotkey is held (Hold and Adaptive). */
    var held = false
        private set
    /** Hold to fast-forward is held. */
    var hold = false
        private set

    val on: Boolean get() = switched || held || hold

    /** Adaptive's trigger sets the speed only while nothing else keeps fast-forward on. */
    val byTrigger: Boolean get() = held && !switched && !hold

    /** The Fast-forward hotkey on Toggle: also while the other button is held, and it stays on after that one is let go. */
    fun toggle() { switched = !switched }

    /** The Fast-forward hotkey on Hold or Adaptive; let go, it also ends one switched on before the mode was changed. */
    fun modeKey(down: Boolean) { held = down; if (!down) switched = false }

    fun holdKey(down: Boolean) { hold = down }

    /** The held ones end: their release may go to another window. [keepHold]: Hold to fast-forward goes on (the hotkey button let go, which it doesn't need). */
    fun release(keepHold: Boolean = false) { held = false; if (!keepHold) hold = false }

    /** Slow motion or rewind takes over. */
    fun clear() { switched = false; held = false; hold = false }
}
