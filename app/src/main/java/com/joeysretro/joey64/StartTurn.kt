package com.joeysretro.joey64

/**
 * One game start at a time. A start that waits (the pipeline warm-up, the held picture) runs again later by itself, so
 * until then nothing else may start the game: a surface made again meanwhile used to begin a second start, and the core
 * can load a game only once. Main thread only.
 */
internal class StartTurn {
    /** A wait is under way: its own later run goes on with the start. */
    var waiting = false
        private set
    private var onReturn: (() -> Unit)? = null

    /** A surface can remain attached while the screen is in the background. */
    fun whenResumed(resumed: Boolean, run: () -> Unit) {
        if (resumed) run() else onReturn = later(run)
    }

    fun resume() {
        val next = onReturn ?: return
        onReturn = null
        next()
    }

    /** [run], to be called when the wait's next look is due (each wait calls it once). */
    fun later(run: () -> Unit): () -> Unit {
        waiting = true
        return { waiting = false; run() }
    }

    /** Whether a start may go on now: the game isn't [started] and no wait has it. */
    fun free(started: Boolean) = !started && !waiting
}
