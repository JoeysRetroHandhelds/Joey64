package com.joeysretro.joey64

/**
 * The end of a game whose core didn't stop in time ([NativeBridge.stop] returned false): from there until the core has
 * closed, or is given up as stuck, and its save is in the data folder. A core that's quit in the middle of a frame writes
 * its save RAM only as it closes, so whatever ends the process (the next game, a restart for settings, [begin]'s own end
 * for a stuck core) waits for that here. One for the process. No Android in it: LateCloseTest.
 *
 * [left]: 0 the core has closed, 1 it's closing, 2 it's stuck ([NativeBridge.stopLeft]). [watch] runs its block on a thread
 * of its own, [io] on the one that does the game files' work in order. Nothing waits on [io]'s thread: what must come after
 * the close is kept in [whenClosed], so a start may get its ROM ready there meanwhile.
 */
internal class LateClose(
    private val left: () -> Int,
    private val watch: (() -> Unit) -> Unit,
    private val io: (() -> Unit) -> Unit,
    private val rest: () -> Unit = { Thread.sleep(100) },
    private val failed: (String, Throwable) -> Unit = { _, _ -> },
) {
    private var open = false
    private val waiting = ArrayList<() -> Unit>()
    private var claims = 0
    private var endStuck: (() -> Unit)? = null
    private var ending = false
    private var last: Any? = null

    /**
     * A stop returned false, or the game's thread was left in the driver. False when a close is under way, or [game]'s own
     * (a key, one per game screen) already was, over or not: a switch stops the core and its screen goes later. Then nothing
     * more is done for it. [stuck]: known not to come back, not waited for. [flush]: writes a stuck core's save RAM for it,
     * done when it returns. [push]: the save to the data folder, once, after the core closed or [flush]. Then what waits
     * in [whenClosed] runs, and [closed]; for a stuck core [end], which ends the process, unless a start has it ([claim]).
     */
    fun begin(game: Any, stuck: Boolean, flush: () -> Unit, push: () -> Unit, closed: () -> Unit, end: () -> Unit): Boolean {
        synchronized(this) { if (open || game === last) return false; open = true; last = game }
        watch {
            var l = if (stuck) STUCK else left()
            while (l == CLOSING) { rest(); l = left() }
            if (l != CLOSED) run("the stuck core's save", flush)
            io {
                run("the save's push", push)
                val next = synchronized(this) { open = false; waiting.toList().also { waiting.clear() } }
                for (n in next) run("after the close", n)
                if (l == CLOSED) run("closed", closed) else giveUp(end)
            }
        }
        return true
    }

    /** Whether [game]'s save was handed to a close here: its screen has none of its own to push. */
    @Synchronized fun took(game: Any) = game === last

    /** Runs [then] once no close is under way: here and now when none is, else on [io]'s thread after its push. */
    fun whenClosed(then: () -> Unit) {
        synchronized(this) { if (open) { waiting += then; return } }
        then()
    }

    /** The core is stuck: [end] ends the process, once, now or when the start that has it gives it back. */
    private fun giveUp(end: () -> Unit) {
        synchronized(this) { if (endStuck == null) endStuck = end }
        endIfFree()
    }
    private fun endIfFree() {
        val end = synchronized(this) { if (claims > 0 || ending) null else endStuck?.also { ending = true } }
        end?.invoke()
    }

    /** Asked by the end itself right before it ends the process: true when a start has come meanwhile, which then has it. */
    @Synchronized fun yields(): Boolean { if (claims > 0) ending = false; return claims > 0 }

    /** A start or restart that ends the process itself: a stuck core's end leaves it to that, until [release]. */
    @Synchronized fun claim() { claims++ }

    /** One per screen, on the main thread. A replacement takes the switch turn,
     * but the screen it replaced still owns its outstanding lookup claim. */
    inner class LookupClaim {
        private var held = false
        fun acquire() {
            check(!held)
            claim()
            held = true
        }
        fun handOver() {
            check(held)
            held = false // switchGame now owns the claim
        }
        fun cancel() {
            if (!held) return
            held = false
            release()
        }
    }

    /** The start came to nothing (its file didn't open, Back): a stuck core's process is ended after all. */
    fun release() {
        synchronized(this) { check(claims > 0); claims-- }
        endIfFree()
    }

    private fun run(what: String, block: () -> Unit) { try { block() } catch (e: Exception) { failed(what, e) } }

    companion object { const val CLOSED = 0; const val CLOSING = 1; const val STUCK = 2 }
}
