package com.joeysretro.joey64

/**
 * The start that has the turn while a game loaded in this process makes way for another (MainActivity.switchGame). A newer
 * start takes it from one still reading its file: the older is ended, and the game that one closed ([C]) is the newer's to
 * decide about. One for the process, on the main thread. No Android in it: SwitchTurnTest.
 */
internal class SwitchTurn<S : Any, C : Any> {
    private var start: S? = null
    /** The game closed for the start that has the turn, or for one it took it from. Null: none. */
    var closed: C? = null
    /** A start handed its file over and the process is ending: nothing may write to that file any more. */
    @Volatile var handedOver = false

    /** [next] has the turn. Gives the start it took it from, null when there is none or it was given up ([over]). */
    fun begin(next: S, over: (S) -> Boolean): S? {
        val older = start?.takeIf { it !== next && !over(it) }
        if (older == null) closed = null
        start = next
        return older
    }

    /** [s]'s screen went. */
    fun end(s: S) { if (start === s) { start = null; closed = null } }
}
