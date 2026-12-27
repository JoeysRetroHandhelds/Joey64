package com.joeysretro.joey64.video

import com.joeysretro.joey64.video.PipelineWarmup.KickStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/** A kicked warm-up with no progress line yet: asked again while it has no process, then given up. */
class PipelineWarmupKickTest {
    private fun step(ms: Long, up: Boolean, retries: Int) = PipelineWarmup.kickStep(ms, up, retries, 5_000)

    @Test fun aProcessThatIsUpIsWaitedFor() {
        assertEquals(KickStep.WAIT, step(0, true, 0))
        assertEquals(KickStep.WAIT, step(4_999, true, 0))
        assertEquals(KickStep.LATE, step(5_000, true, 0))
    }

    @Test fun noProcessIsAskedAgainThenRefused() {
        assertEquals(KickStep.WAIT, step(499, false, 0))
        assertEquals(KickStep.RETRY, step(500, false, 0))
        assertEquals(KickStep.WAIT, step(600, false, 1))
        assertEquals(KickStep.RETRY, step(1_000, false, 1))
        assertEquals(KickStep.RETRY, step(1_500, false, 2))
        assertEquals(KickStep.WAIT, step(2_000, false, 3))
        assertEquals(KickStep.REFUSED, step(2_500, false, 3))
        assertEquals(KickStep.REFUSED, step(6_000, false, 1))
    }

    /** A slow device's first look comes past the limits: still asked once more before it is given up. */
    @Test fun aLateFirstLookStillAsksOnce() {
        assertEquals(KickStep.RETRY, step(2_600, false, 0))
        assertEquals(KickStep.RETRY, step(6_000, false, 0))
        assertEquals(KickStep.RETRY, PipelineWarmup.kickStep(2_400, false, 0, 2_500, PipelineWarmup.KICK_AGAIN_MS))
        assertEquals(KickStep.RETRY, PipelineWarmup.kickStep(2_500, false, 1, 2_900, 2_900))
        assertEquals(KickStep.WAIT, PipelineWarmup.kickStep(2_500, true, 1, 2_900, 2_900))
        assertEquals(KickStep.REFUSED, PipelineWarmup.kickStep(2_900, false, 1, 2_900, 2_900))
    }

    /** The library's second try: only for a service that never came, and never once a game or a newer kick has come, also while the provider opens. */
    @Test fun theLibraryAsksOnceMore() {
        class Run(var current: Boolean = true, val up: Boolean = false, var unanswered: Boolean = true, val inNap: Run.() -> Unit = {}, val inDoor: Run.() -> Unit = {}, val ask: () -> Boolean = { true }) {
            val did = ArrayList<String>()
            fun go() = PipelineWarmup.secondTry({ did += "nap"; inNap() }, { current }, { !up }, { unanswered }, { did += "open"; inDoor(); AutoCloseable { did += "close" } }) { did += "ask"; ask() }
        }
        Run().let { assertTrue(it.go()); assertEquals(listOf("nap", "open", "ask", "close"), it.did) }
        Run(up = true).let { assertFalse(it.go()); assertEquals(listOf("nap"), it.did) }
        // It came and failed: gone again, but it answered. The next kick tries it again, this one doesn't.
        Run(unanswered = false).let { assertFalse(it.go()); assertEquals(listOf("nap"), it.did) }
        Run(inNap = { unanswered = false }).let { assertFalse(it.go()); assertEquals(listOf("nap"), it.did) }
        Run(inDoor = { unanswered = false }).let { assertFalse(it.go()); assertEquals(listOf("nap", "open", "close"), it.did) }
        Run(inNap = { current = false }).let { assertFalse(it.go()); assertEquals(listOf("nap"), it.did) }
        Run(inDoor = { current = false }).let { assertFalse(it.go()); assertEquals(listOf("nap", "open", "close"), it.did) }
        Run(ask = { throw IllegalStateException() }).let { try { it.go() } catch (_: IllegalStateException) {}; assertEquals("close", it.did.last()) }
        // Asked for twice it is still one service: a game start gets it once, and the third time isn't allowed any more.
        val a = Any(); val k = PipelineWarmup.LibraryKicks<List<String>, Any>(10_000) { 0 }
        val turn = k.ask(listOf("x"))!!
        repeat(2) { assertTrue(k.reserve(turn, a)); k.sent(a) }
        assertEquals(listOf(a), k.gameStarts())
        assertFalse(k.current(turn)); assertFalse(k.reserve(turn, a))
        assertTrue(k.gameEnds())
    }

    /** After a refused start the next one still asks, twice and for a second; one let through is waited for as ever. */
    @Test fun aRefusedStartIsAskedAgainNextTime() {
        fun again(ms: Long, up: Boolean, retries: Int = 1) = PipelineWarmup.kickStep(ms, up, retries, 5_000, PipelineWarmup.KICK_AGAIN_MS)
        assertEquals(KickStep.RETRY, again(500, false, 0))
        assertEquals(KickStep.WAIT, again(999, false))
        assertEquals(KickStep.REFUSED, again(1_000, false))
        assertEquals(KickStep.WAIT, again(1_000, true))
        assertEquals(KickStep.WAIT, again(4_999, true))
        assertEquals(KickStep.LATE, again(5_000, true))
    }

    /** The lists' download holds a waiting game start 1.5 s at most, and the library's own run for as long as it takes. */
    @Test fun aSlowListDownloadDoesNotHoldAGameStart() {
        fun run(end: Long, game: (Long) -> Boolean): Pair<Boolean, Long> {
            var at = 0L
            val all = PipelineWarmup.listsWait({ at += 50; at < end }, { game(at) }, { at })
            return all to at
        }
        assertEquals(true to 60_000L, run(60_000) { false })
        assertEquals(true to 1_000L, run(1_000) { true })
        assertEquals(false to 1_550L, run(60_000) { true })
        assertEquals(false to 11_500L, run(60_000) { it >= 10_000 })
        assertEquals(true to 60_000L, run(60_000) { it in 10_000L..11_000L }) // the game was closed again
    }

    /** The start that is refused is often the first one here: its game then sets the driver Auto ran. */
    @Test fun aRefusalIsKnownAtTheNextStart() {
        val kept = "17983|auto|auto|1|-|607c6433|0|-"
        assertTrue(PipelineWarmup.sameRefusal(kept, "17983|auto|auto|1|system|607c6433|0|-"))
        assertFalse(PipelineWarmup.sameRefusal(kept, "17999|auto|auto|1|-|607c6433|0|-")) // an update
        assertFalse(PipelineWarmup.sameRefusal(kept, "17983|auto|auto|2|-|607c6433|0|-"))
        assertFalse(PipelineWarmup.sameRefusal("", kept))
    }
}
