package com.joeysretro.joey64

/**
 * The start that has the turn while a game loaded in this process makes way for another (MainActivity.switchGame). A newer
 * start takes it from one still reading its file: the older is ended, and the game that one closed ([C]) is the newer's to
 * decide about. A restart of a game for its settings has the turn too while its core closes. One for the process, on the
 * main thread. No Android in it: SwitchTurnTest.
 */
internal class SwitchTurn<S : Any, C : Any> {
    private var start: S? = null
    /** [start] is a restart waiting for its core: it goes on without its screen, until a newer start comes. */
    private var waits = false
    private val gone = java.util.Collections.newSetFromMap(java.util.WeakHashMap<S, Boolean>())
    /** The game closed for the start that has the turn, or for one it took it from. Null: none. */
    var closed: C? = null

    /**
     * [next] has the turn; [waits]: it is a restart waiting for its core. Gives the start it took it from, null when there is
     * none or it was given up ([over]).
     */
    fun begin(next: S, waits: Boolean = false, over: (S) -> Boolean): S? {
        val older = start?.takeIf { it !== next && (this.waits || !over(it)) }
        if (older == null) closed = null else gone += older
        start = next; this.waits = waits
        return older
    }

    /** No start has the turn that wasn't given up ([over]): a restart may take it. A start that has it is the newer one. */
    fun free(over: (S) -> Boolean): Boolean = start.let { it == null || (!waits && over(it)) }

    /** A newer start took the turn from [s], whatever became of that one: [s] must not go on. */
    fun replaced(s: S): Boolean = s in gone

    /** [s]'s screen went. True: it had the turn, so no newer start took over from it. */
    fun end(s: S): Boolean {
        if (start !== s || waits) return false
        start = null; closed = null
        return true
    }
}
