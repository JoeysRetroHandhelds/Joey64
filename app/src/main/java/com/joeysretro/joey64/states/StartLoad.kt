package com.joeysretro.joey64.states

/**
 * The recovery state a play was started from, until a load worked: while it waits, this play writes no recovery state
 * over it, and closing the game neither removes it nor answers the question about it. A start whose driver draws nothing
 * can be left before the state is in, or carry on from power-on, and the state is then the only copy of the place.
 */
class RecoveryHold {
    /** The start asked for the recovery state and nothing has loaded yet. */
    @Volatile var waiting = false
        private set

    /** The state this start asked for didn't load and none has since: the game runs from power-on. */
    @Volatile var failed = false
        private set
    /** Recovery states this play wrote. */
    @Volatile private var writes = 0
    /**
     * Nothing of this play is written over the recovery state in the game's folder: [waiting], or the start asked for another
     * state (Auto, a slot) that didn't load, and the one there is an earlier play's.
     */
    val holds: Boolean get() = waiting || failed

    fun playStarts(fromIt: Boolean) { waiting = fromIt; failed = false }
    /** The state this start asked for, whichever it was, didn't load. */
    fun startFailed() { failed = true }
    /** A state loaded, that one or one picked by hand: the game is somewhere real again. */
    fun loaded(ok: Boolean) { if (ok) { waiting = false; failed = false } }
    /** This play wrote a recovery state: the one there is its own. */
    fun wrote() { writes++ }

    /** How it stood before a load by hand, kept with what Undo load state goes back to. */
    class Before internal constructor(internal val waiting: Boolean, internal val failed: Boolean, internal val writes: Int)
    fun now() = Before(waiting, failed, writes)
    /**
     * Undo load state put the game back where it was at [b], which can be the play from power-on after a failed start: its
     * protection is back too. A state written since the load took the place of the one waited for, so nothing waits then.
     */
    fun undone(b: Before) { waiting = b.waiting && writes == b.writes; failed = b.failed }

    /** What closing the game does with the state in the game's folder. */
    enum class End { CLEAR, ANSWERED, KEEP }
    fun end(own: Boolean, from: Boolean): End = when {
        waiting -> End.KEEP
        own -> End.CLEAR
        from -> End.ANSWERED
        else -> End.KEEP
    }
}

/**
 * The state a start loads can only go in after the first frame. A load asked for before it gives up after [LOAD_MS], and a
 * first frame can take longer than that (a driver's shader compiles with an empty cache, a window that isn't there yet): the
 * game then ran from power-on. So a load the core never looked at is asked for again.
 */
object StartLoad {
    /** A load that took this long ran out of time (GameStates' timeout is 10 s). */
    const val LOAD_MS = 9_000L
    private const val AGAIN_MS = 250L

    /**
     * [ran]: the game has run a frame. [stop]: nobody waits for it any more (quitting, or paused from the menu, where the
     * player's own save or load would wait behind this). [away]: the game is off screen, where no load is asked for.
     * [unseen]: the load that just failed never reached the core (paused, another request in the way, out of time), which
     * says nothing about the state; a state that can't be read or that the core turned down isn't tried again. Nor is one
     * that ran out of time with the game running: the core is stuck.
     */
    fun run(ran: () -> Boolean, stop: () -> Boolean, away: () -> Boolean, unseen: () -> Boolean, clock: () -> Long, sleep: (Long) -> Unit, load: () -> Boolean): Boolean {
        while (true) {
            while (away()) { if (stop()) return false; sleep(AGAIN_MS) }
            val before = ran()
            val t0 = clock()
            if (load()) return true
            if (!unseen() || stop()) return false
            if (clock() - t0 < LOAD_MS) sleep(AGAIN_MS) else if (before) return false
        }
    }

    /**
     * Restart now with nothing written ([saved] false): the next start would run from power-on, so the game stays. Not for
     * Restart fresh ([fresh]), a play whose state never loaded ([failed]: that one is asked for again), or a room ([room]).
     */
    fun staysInGame(fresh: Boolean, saved: Boolean, failed: Boolean, room: Boolean): Boolean = !fresh && !saved && !failed && !room

    /**
     * What the next start loads after a restart for new settings: the state just written ([saved], as [recovery]); when this
     * play never got the state it [asked] for ([failed], so nothing was written), that one again, or the next start would run
     * from power-on and write over it. Null: from the beginning, also for Restart fresh ([fresh]).
     */
    fun afterRestart(fresh: Boolean, saved: Boolean, failed: Boolean, asked: String?, recovery: String): String? = when {
        fresh -> null
        saved -> recovery
        failed -> asked
        else -> null
    }
}
