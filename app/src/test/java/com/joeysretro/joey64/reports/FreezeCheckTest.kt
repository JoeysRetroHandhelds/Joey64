package com.joeysretro.joey64.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FreezeCheck: sure only when every check holds; the static screens players see every day never reach FROZEN. */
class FreezeCheckTest {
    private val idle = mapOf(0x80000a40L to 60L) // one 64-byte line: a game spinning in one loop

    /** One second at 60 fps: no new picture, no read, the PC in [lines], [presses] presses. */
    private fun still(presses: Long = 0, lines: Map<Long, Long> = idle, reads: Long = 0, pics: Long = 0, samples: Long = 60) =
        FreezeCheck.Sample(frames = 60, skipped = 0, pictures = pics, readFrames = reads, presses = presses, disturbed = 0,
            pcSamples = samples, pcLines = lines)

    /** Feeds [seconds] seconds of [s], presses in the given seconds; returns the events. */
    private fun run(c: FreezeCheck, seconds: Int, pressAt: Set<Int> = setOf(1, 3, 6, 9), s: (Int) -> FreezeCheck.Sample = { still() }): List<FreezeCheck.Event> {
        val out = mutableListOf<FreezeCheck.Event>()
        for (i in 0 until seconds) {
            val x = s(i).let { if (i in pressAt) it.copy(presses = 1) else it }
            c.feed(x, 1000, true)?.let { out += it }
        }
        return out
    }

    @Test fun aLockedUpGameIsFrozenAfterTwentySeconds() {
        val c = FreezeCheck(60.0)
        val e = run(c, 19)
        assertTrue(e.isEmpty()); assertFalse(c.frozen)
        val e2 = run(c, 1, emptySet())
        assertTrue(c.frozen)
        val f = e2.single() as FreezeCheck.Event.Frozen
        assertTrue(f.line, f.line.startsWith("FROZEN: the same picture for 20 s"))
        assertTrue(f.line, f.line.contains("4 presses changed nothing"))
        assertTrue(f.line, f.line.contains("0x80000a40 100%"))
        // Logged once; the frozen time keeps growing.
        assertTrue(run(c, 10, emptySet()).isEmpty())
        assertEquals(30_000L, c.frozenMaxMs)
        assertEquals(30_000L, c.stillMaxMs)
    }

    @Test fun aNewPictureEndsIt() {
        val c = FreezeCheck(60.0)
        run(c, 25)
        assertTrue(c.frozen)
        val e = c.feed(still(pics = 1), 1000, true)
        assertTrue(e is FreezeCheck.Event.Over)
        assertFalse(c.frozen)
        assertEquals(25_000L, c.frozenMaxMs) // kept for the session's numbers
    }

    @Test fun aTitleScreenThatReadsThePadIsNeverFrozen() {
        // A static title, pause or menu screen polls the controller every frame: suspected at most, never sure.
        val c = FreezeCheck(60.0)
        val e = run(c, 120) { still(reads = 60) }
        assertFalse(c.frozen)
        val s = e.single() as FreezeCheck.Event.Suspect
        assertTrue(s.line, s.line.contains("the game read a controller"))
        assertEquals(120_000L, c.stillMaxMs)
        assertEquals(0L, c.frozenMaxMs)
    }

    @Test fun aTitleScreenThatReadsThePadOnlySometimesIsNeverFrozen() {
        // Reading once every 10 s is enough to start the quiet stretch over.
        val c = FreezeCheck(60.0)
        run(c, 120) { i -> still(reads = if (i % 10 == 0) 1 else 0) }
        assertFalse(c.frozen)
    }

    @Test fun aLongLoadThatRunsCodeEverywhereIsNotFrozen() {
        // No picture and no read for 30 s, but the CPU is busy all over (decompressing, copying): a load.
        val c = FreezeCheck(60.0)
        val busy = (0 until 30).associate { 0x80100000L + it * 0x1000L to 2L }
        val e = run(c, 30) { still(lines = busy) }
        assertFalse(c.frozen)
        assertTrue((e.single() as FreezeCheck.Event.Suspect).line.contains("the CPU ran code in many places"))
    }

    @Test fun aLoadOfTenSecondsIsNothing() {
        // Perfect Dark session 1411: 10 s of one picture, then it went on by itself.
        val c = FreezeCheck(60.0)
        val e = run(c, 10) + run(c, 5, emptySet()) { still(pics = 30, reads = 60) }
        assertTrue(e.isEmpty())
        assertEquals(10_000L, c.stillMaxMs)
    }

    @Test fun noPressesMeansNotSure() {
        // Nobody tried to play: the picture may just be waiting. Not sure, so it saves as normal.
        val c = FreezeCheck(60.0)
        val e = run(c, 40, emptySet())
        assertFalse(c.frozen)
        assertTrue((e.single() as FreezeCheck.Event.Suspect).line.contains("0 presses"))
    }

    @Test fun pressesRightAtTheEndAreNotEnough() {
        // The presses have to have had time to change something (the first at least 5 s before).
        val c = FreezeCheck(60.0)
        run(c, 20, setOf(17, 18, 19))
        assertFalse(c.frozen)
        run(c, 3, emptySet())
        assertTrue(c.frozen) // 5 s after the first press
    }

    @Test fun aCoreWithoutThePcProbeIsNeverSure() {
        val c = FreezeCheck(60.0)
        val e = run(c, 40) { still(lines = emptyMap(), samples = 0) }
        assertFalse(c.frozen)
        assertTrue((e.single() as FreezeCheck.Event.Suspect).line.contains("no PC samples"))
    }

    @Test fun aDiskGameIsOnlySuspected() {
        val c = FreezeCheck(60.0, certainAllowed = false)
        run(c, 40)
        assertFalse(c.frozen)
    }

    @Test fun pauseAndTheMenuDontCountButDontStartOver() {
        val c = FreezeCheck(60.0)
        run(c, 15)
        // Paused / in the menu: nothing runs.
        repeat(30) { assertNull(c.feed(FreezeCheck.Sample(0, 0, 0, 0, 0, 0, 0), 1000, false)) }
        assertFalse(c.frozen)
        run(c, 5, emptySet())
        assertTrue(c.frozen)
    }

    @Test fun fastForwardRewindOrAStateLoadStartsOver() {
        for (broken in listOf(FreezeCheck.Sample(30, 30, 0, 0, 0, 0, 30, idle), FreezeCheck.Sample(60, 0, 0, 0, 0, 1, 60, idle))) {
            val c = FreezeCheck(60.0)
            run(c, 19)
            c.feed(broken, 1000, true)
            run(c, 19, emptySet())
            assertFalse(c.frozen)
        }
    }

    @Test fun slowPlayTakesLonger() {
        // At 30 fps of a 60 fps game, 20 s of wall time is only 10 s of the game's: not yet.
        val c = FreezeCheck(60.0)
        run(c, 20) { still().copy(frames = 30, pcSamples = 30, pcLines = mapOf(0x80000a40L to 30L)) }
        assertFalse(c.frozen)
        run(c, 20, emptySet()) { still().copy(frames = 30, pcSamples = 30, pcLines = mapOf(0x80000a40L to 30L)) }
        assertTrue(c.frozen)
    }

    @Test fun anIdleLoopWithAnOccasionalOtherPcIsStillOneLoop() {
        // The idle thread, with a sample now and then where a surviving thread ran (audio): 95% in one place.
        val c = FreezeCheck(60.0)
        run(c, 25) { i -> still(lines = mapOf(0x80000a40L to 57L, 0x80020000L + (i % 7) * 0x100L to 3L)) }
        assertTrue(c.frozen)
    }

    @Test fun sampleReadsTheHostsOrder() {
        val v = longArrayOf(60, 1, 2, 3, 4, 5, 60, 7, 800, 9, 2, 0x80000a40, 50, 0x80000a80, 10)
        val s = FreezeCheck.sample(v, v.size)
        assertEquals(FreezeCheck.Sample(60, 1, 2, 3, 4, 5, 60, mapOf(0x80000a40L to 50L, 0x80000a80L to 10L), 9, 7, 800), s)
        // Fewer values than lines said: only what's there.
        assertEquals(1, FreezeCheck.sample(v, 13).pcLines.size)
    }
}
