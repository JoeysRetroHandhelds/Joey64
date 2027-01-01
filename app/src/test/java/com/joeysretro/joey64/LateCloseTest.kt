package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class LateCloseTest {
    /** The core, the watching thread and the game files' thread, stepped by hand. */
    private class Rig(vararg answers: Int) {
        val log = ArrayList<String>()
        val left = ArrayDeque(answers.toList())
        val watches = ArrayDeque<() -> Unit>()
        val jobs = ArrayDeque<() -> Unit>()
        var onRest: () -> Unit = {}
        val late = LateClose({ left.removeFirst().also { log += "left $it" } }, { watches += it }, { jobs += it }, { log += "rest"; onRest() }, { w, _ -> log += "failed: $w" })
        fun begin(stuck: Boolean = false, game: Any = this, push: () -> Unit = { log += "push" }) =
            late.begin(game, stuck, { log += "flush" }, push, { log += "closed" }, { log += "end" })
        fun watch() = watches.removeFirst()()
        fun io() { while (jobs.isNotEmpty()) jobs.removeFirst()() }
    }

    @Test fun replacedLookupReleasesEvenAfterLosingItsTurn() {
        val r = Rig()
        val old = r.late.LookupClaim()
        val next = r.late.LookupClaim()
        old.acquire()
        r.begin(stuck = true)
        r.watch(); r.io()
        next.acquire()
        old.cancel()
        old.cancel() // onDestroy after replacement
        assertTrue(r.late.yields())
        next.handOver()
        next.cancel() // destruction must not release the switch's claim
        assertTrue(r.late.yields())
        r.late.release()
        assertFalse(r.late.yields())
        assertEquals(listOf("flush", "push", "end"), r.log)
    }

    @Test fun `one push, after the core has closed`() {
        val r = Rig(1, 1, 0)
        r.onRest = { assertTrue("no push while it closes", r.jobs.isEmpty()) }
        assertTrue(r.begin())
        r.io(); assertEquals(emptyList<String>(), r.log)
        r.watch(); r.io()
        assertEquals(listOf("left 1", "rest", "left 1", "rest", "left 0", "push", "closed"), r.log)
    }

    @Test fun `play again waits for that push, its ROM made ready meanwhile`() {
        val r = Rig(1, 0)
        r.begin()
        r.late.claim()
        r.jobs += { r.log += "rom"; r.late.whenClosed { r.log += "restart" } }
        r.io(); assertEquals(listOf("rom"), r.log)
        r.watch(); assertFalse("push" in r.log)
        r.io()
        assertEquals(listOf("rom", "left 1", "rest", "left 0", "push", "restart", "closed"), r.log)
    }

    @Test fun `play again while the push itself still waits its turn`() {
        val r = Rig(0)
        r.begin(); r.watch()
        r.late.whenClosed { r.log += "restart" }
        assertEquals(listOf("left 0"), r.log)
        r.io(); assertEquals(listOf("left 0", "push", "restart", "closed"), r.log)
    }

    @Test fun `with nothing closing it runs at once, after a close too`() {
        val r = Rig(0)
        r.late.whenClosed { r.log += "a" }
        r.begin(); r.watch(); r.io()
        r.late.whenClosed { r.log += "b" }
        assertEquals(listOf("a", "left 0", "push", "closed", "b"), r.log)
    }

    @Test fun `the same game's second stop adds no push`() {
        val r = Rig(0)
        assertTrue(r.begin()); assertFalse(r.begin())
        r.late.whenClosed { r.log += "folder let go" }
        assertEquals(1, r.watches.size)
        r.watch(); r.io()
        assertEquals(listOf("left 0", "push", "folder let go", "closed"), r.log)
    }

    @Test fun `nor when the first close is over by then`() {
        val r = Rig(0)
        r.begin(); r.watch(); r.io()
        assertTrue(r.late.took(r)); assertFalse(r.late.took("another"))
        assertFalse(r.begin())
        r.late.whenClosed { r.log += "folder let go" }
        assertEquals(listOf("left 0", "push", "closed", "folder let go"), r.log)
    }

    @Test fun `stuck, the next game's file doesn't open, the old screen goes last - one push, one end`() {
        val r = Rig(2)
        r.late.claim(); r.begin(); r.watch()
        r.jobs += { r.late.whenClosed { r.log += "no rom"; r.late.release() } }
        r.io()
        assertFalse(r.begin())
        r.late.whenClosed { r.log += "folder let go" }
        r.io()
        assertEquals(listOf("left 2", "flush", "push", "no rom", "end", "folder let go"), r.log)
    }

    @Test fun `an end under way gives the process to a start, and gets it back once`() {
        val r = Rig()
        r.begin(stuck = true); r.watch(); r.io()
        assertFalse(r.late.yields())
        r.late.claim(); assertTrue(r.late.yields())
        r.late.release()
        assertEquals(listOf("flush", "push", "end", "end"), r.log)
        assertFalse(r.late.yields())
    }

    @Test fun `a start that comes and goes while the end is under way adds no second one`() {
        val r = Rig()
        r.begin(stuck = true); r.watch(); r.io()
        r.late.claim(); r.late.release()
        assertFalse(r.late.yields())
        assertEquals(1, r.log.count { it == "end" })
    }

    @Test fun `another screen's stop after a stuck close ends nothing twice`() {
        val r = Rig()
        r.begin(stuck = true); r.watch(); r.io()
        r.begin(stuck = true, game = "another", push = {}); r.watch(); r.io()
        assertEquals(1, r.log.count { it == "end" })
    }

    @Test fun `a stuck core's save is written for it, then pushed, then the process ends`() {
        val r = Rig(1, 2)
        r.begin(); r.late.whenClosed { r.log += "folder let go" }
        r.watch(); r.io()
        assertEquals(listOf("left 1", "rest", "left 2", "flush", "push", "folder let go", "end"), r.log)
    }

    @Test fun `one known to be stuck isn't waited for`() {
        val r = Rig()
        r.begin(stuck = true); r.watch(); r.io()
        assertEquals(listOf("flush", "push", "end"), r.log)
    }

    @Test fun `a stuck core's end leaves the process to a start that came`() {
        val r = Rig(2)
        r.begin(); r.late.claim(); r.watch(); r.io()
        assertEquals(listOf("left 2", "flush", "push"), r.log)
        r.late.release()
        assertEquals("end", r.log.last())
    }

    @Test fun `a start given up after a clean close ends nothing`() {
        val r = Rig(0)
        r.late.claim(); r.begin(); r.watch(); r.io(); r.late.release()
        assertFalse("end" in r.log)
    }

    @Test fun `two starts, one given up, the process stays with the other`() {
        val r = Rig(2)
        r.late.claim(); r.late.claim(); r.begin(); r.watch(); r.io()
        r.late.release(); assertFalse("end" in r.log)
        r.late.release(); assertTrue("end" in r.log)
    }

    @Test fun `a push that fails still lets go of what waits`() {
        val r = Rig(0)
        r.begin(push = { throw java.io.IOException("card out") })
        r.late.whenClosed { r.log += "restart" }
        r.watch(); r.io()
        assertEquals(listOf("left 0", "failed: the save's push", "restart", "closed"), r.log)
    }

    /** With the real threads: the restart may never come before the push, however the two starts fall. */
    @Test fun `on real threads the restart never overtakes the push`() {
        repeat(200) { n ->
            val io = Executors.newSingleThreadExecutor()
            var polls = n % 4
            var pushed = false; var early = false
            val done = CountDownLatch(2)
            val late = LateClose({ if (polls-- > 0) 1 else 0 }, { Thread(it).start() }, { io.execute(it) }, { Thread.sleep(0, 200_000) })
            late.begin(this, false, {}, { Thread.sleep(0, 300_000); pushed = true }, { done.countDown() }, {})
            if (n % 3 == 0) Thread.sleep(1)
            io.execute { late.whenClosed { if (!pushed) early = true; done.countDown() } }
            assertTrue("never came through", done.await(10, TimeUnit.SECONDS))
            io.shutdown()
            assertFalse(early)
        }
    }
}
