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

    fun playStarts(fromIt: Boolean) { waiting = fromIt }
    /** A state loaded, that one or one picked by hand: the game is somewhere real again. */
    fun loaded(ok: Boolean) { if (ok) waiting = false }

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
 * game then ran from power-on. So a load that ran out of time before the first frame is asked for again.
 */
object StartLoad {
    /** A load that took this long ran out of time (GameStates' timeout is 10 s). */
    const val LOAD_MS = 9_000L
    private const val AWAY_MS = 250L

    /**
     * [ran]: the game has run a frame. [stop]: nobody waits for it any more (quitting, or paused from the menu, where the
     * player's own save or load would wait behind this). [away]: the game is off screen, where a load is refused at once.
     */
    fun run(ran: () -> Boolean, stop: () -> Boolean, away: () -> Boolean, clock: () -> Long, sleep: (Long) -> Unit, load: () -> Boolean): Boolean {
        while (true) {
            val before = ran()
            val t0 = clock()
            if (load()) return true
            if (before || stop()) return false
            if (clock() - t0 >= LOAD_MS) continue
            if (!away()) return false
            sleep(AWAY_MS)
        }
    }
}
