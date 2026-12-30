package com.joeysretro.joey64.video

import com.joeysretro.joey64.video.PipelineWarmup.Own
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The setups games run at besides Global's (PipelineWarmup.Own): their lines, how many are kept, whose run is done. */
class PipelineWarmupOwnTest {
    private val pack = Own("auto", "auto", "2", true)
    private val plain = Own("parallel", "malisx2", "1.5", false)

    @Test fun addPackRasterizersOnlyToGlobalWithPacks() {
        assertNull(PipelineWarmup.packMode(null) { false })
        assertEquals("2", PipelineWarmup.packMode(null) { true })
        assertEquals("1", PipelineWarmup.packMode(pack) { error("already known") })
        assertNull(PipelineWarmup.packMode(plain) { error("already known") })
    }

    @Test fun lineAndBack() {
        for (o in listOf(pack, plain)) assertEquals(o, Own.of(o.toString()))
        assertEquals("auto|auto|2|pack", pack.toString())
    }

    @Test fun brokenLinesAreNone() {
        for (l in listOf(null, "", "auto|auto|2", "auto||2|pack", "auto|a b|2|-", "auto|auto|2|pack|x")) assertNull(l, Own.of(l))
    }

    @Test fun theSamePlayBeforeItsPackIsKnown() {
        assertEquals(Own("auto", "auto", "2", false), pack.base())
        assertEquals(plain, plain.base())
    }

    @Test fun lastRunFirstAndNoMoreThanKept() {
        var kept = emptyList<Own>()
        for (i in 1..PipelineWarmup.OWN_KEPT + 2) kept = PipelineWarmup.withOwn(kept, Own("auto", "auto", "$i", false))
        assertEquals(PipelineWarmup.OWN_KEPT, kept.size)
        assertEquals("${PipelineWarmup.OWN_KEPT + 2}", kept.first().step)
        val again = PipelineWarmup.withOwn(kept, kept.last())
        assertEquals(kept.last(), again.first()); assertEquals(kept.size, again.size)
    }

    @Test fun oneResultLineASetup() {
        val a = "1|auto|auto|2|-|s|0||pack"; val b = "1|auto|auto|1|-|s|0||own"
        var lines = PipelineWarmup.withOwnDone(emptyList(), "$a none -8 10 x")
        lines = PipelineWarmup.withOwnDone(lines, "$b abc 0 10 x")
        lines = PipelineWarmup.withOwnDone(lines, "$a abc 0 12 x")
        assertEquals(listOf("$b abc 0 10 x", "$a abc 0 12 x"), lines)
        assertTrue(lines.any { PipelineWarmup.doneLine(it, a) { true } })
        assertFalse(lines.any { PipelineWarmup.doneLine(it, "2|auto|auto|2|-|s|0||pack") { true } })
    }

    @Test fun theLibrarysKickWaitsForTheGame() {
        val k = PipelineWarmup.LibraryKicks<List<String>, String>(10_000) { 0 }
        val t = k.ask(listOf("a"))!!
        assertTrue(k.reserve(t, "global"))
        k.over(t)
        k.gameStarts()
        assertNull(k.ask(listOf("a"))); assertNull(k.ask(listOf("a", "b")))
        k.gameStarts() // the next game's screen is up before the last one's is gone
        assertFalse(k.gameEnds()); assertNull(k.next())
        assertTrue(k.gameEnds())
        val u = k.next()!!
        assertEquals(listOf("a", "b"), u.kick) // the newest
        k.over(u)
        k.gameStarts(); assertFalse(k.gameEnds()); assertNull(k.next()) // one that is done isn't run again
    }

    @Test fun aKickAGameCutsShortIsKept() {
        // Let in before the game, too late for its service: the game is still up, or has already ended.
        for (ended in listOf(false, true)) {
            val k = PipelineWarmup.LibraryKicks<List<String>, String>(10_000) { 0 }
            val t = k.ask(listOf("a"))!!
            k.gameStarts()
            if (ended) assertTrue(k.gameEnds())
            assertFalse(k.current(t)); assertFalse(k.reserve(t, "global"))
            k.over(t) // its watcher going doesn't drop it
            if (!ended) assertTrue(k.gameEnds())
            assertEquals(listOf("a"), k.next()!!.kick)
        }
        // Global's was asked for, the own ones weren't yet: the kick goes on after the game.
        val k = PipelineWarmup.LibraryKicks<List<String>, String>(10_000) { 0 }
        val t = k.ask(listOf("a"))!!
        assertTrue(k.reserve(t, "global"))
        k.sent("global")
        assertEquals(listOf("global"), k.gameStarts()); assertEquals(emptyList<String>(), k.gameStarts())
        assertFalse(k.gameEnds()); assertTrue(k.gameEnds())
        assertTrue(k.reserve(k.next()!!, "own"))
    }

    @Test fun aNewerKickTakesOver() {
        val k = PipelineWarmup.LibraryKicks<List<String>, String>(10_000) { 0 }
        val old = k.ask(listOf("a"))!!; val new = k.ask(listOf("b"))!!
        assertFalse(k.reserve(old, "own")); k.over(old)
        assertTrue(k.reserve(new, "own"))
        k.gameStarts(); assertTrue(k.gameEnds()); assertEquals(listOf("b"), k.next()!!.kick)
    }

    /** Android is asked with no lock held: a game start doesn't wait for a slow one, and finds what was being asked for. */
    @Test fun aSlowServiceDoesNotHoldAGameStart() {
        val k = PipelineWarmup.LibraryKicks<List<String>, String>(10_000) { 0 }
        val asking = java.util.concurrent.CountDownLatch(1); val go = java.util.concurrent.CountDownLatch(1)
        val library = Thread { if (k.reserve(k.ask(listOf("a"))!!, "global")) { asking.countDown(); go.await() } }.apply { start() }
        asking.await()
        val found = java.util.concurrent.FutureTask { k.gameStarts() }.also { Thread(it).start() }
        assertEquals(listOf("global"), found.get(5, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(library.isAlive)
        go.countDown(); library.join()
    }

    /** However long Android takes over a start, and however many there are, a game start finds it; one it took goes by its age. */
    @Test fun aServiceStillBeingAskedForIsNeverForgotten() {
        var now = 0L
        val k = PipelineWarmup.LibraryKicks<List<String>, String>(10_000) { now }
        val t = k.ask(listOf("a"))!!
        val all = (1..6).map { "ask$it" }
        all.forEach { assertTrue(k.reserve(t, it)) }
        now = 60_000
        assertEquals(all, k.gameStarts())
        k.gameEnds()
        assertEquals(all, k.gameStarts()) // still not sent: the next game's too
        k.gameEnds()
        all.forEach { k.sent(it) }
        now += 9_999; assertEquals(all, k.gameStarts()); k.gameEnds()
        val u = k.next()!!
        k.reserve(u, "late"); now += 60_000; k.sent("late")
        now += 10_000; assertEquals(emptyList<String>(), k.gameStarts())
    }

    /** A service Android delivers after the game start looks at the game's lock itself. */
    @Test fun aLateServiceSeesTheGame() {
        val dir = java.nio.file.Files.createTempDirectory("game-up").toFile()
        try {
            val f = java.io.File(dir, "game-up.lock"); val m = PipelineWarmup.GameMark(f)
            fun free() = PipelineWarmup.GameMark.free(f)
            assertFalse(free()) // no file: not asked for by a library that could make it
            assertTrue(m.ready()); assertTrue(free())
            assertTrue(m.begin()); assertFalse(free())
            assertFalse(m.ready()); assertTrue(m.begin()); assertFalse(free()) // the next game's screen, before the last one's is gone
            m.end(); assertTrue(free())
        } finally { dir.deleteRecursively() }
    }

    /** The lock can't be taken: the file goes, which holds a late service back as well. */
    @Test fun aGameThatCannotLockHoldsALateServiceBack() {
        val dir = java.nio.file.Files.createTempDirectory("game-up").toFile()
        try {
            val f = java.io.File(dir, "game-up.lock"); val m = PipelineWarmup.GameMark(f)
            assertTrue(f.mkdir()) // can't be opened
            assertTrue(m.begin()); assertFalse(f.exists()); assertFalse(PipelineWarmup.GameMark.free(f))
            assertFalse(m.ready()); assertFalse(f.exists()) // a library's kick just now doesn't put it back
            m.end(); assertFalse(PipelineWarmup.GameMark.free(f))
            assertTrue(m.ready()); assertTrue(PipelineWarmup.GameMark.free(f)) // the library's next one, after the game
            // A folder that can't take the file: the library asks for nothing, and a late service builds nothing.
            val none = PipelineWarmup.GameMark(java.io.File(dir, "no/such/game-up.lock"))
            assertFalse(none.ready()); assertTrue(none.begin())
        } finally { dir.deleteRecursively() }
    }

    /** A game's process that is killed leaves the file, not the lock: the next library's warm-ups build, whatever its number. */
    @Test fun aKilledGameHoldsNothingBack() {
        val dir = java.nio.file.Files.createTempDirectory("game-up").toFile()
        try {
            val f = java.io.File(dir, "game-up.lock"); val src = java.io.File(dir, "Hold.java")
            src.writeText("public class Hold { public static void main(String[] a) throws Exception { var f = new java.io.RandomAccessFile(a[0], \"rw\"); " +
                "System.out.println(f.getChannel().tryLock() != null); Thread.sleep(60000); } }")
            val java = java.io.File(System.getProperty("java.home"), "bin/java").path
            val p = ProcessBuilder(java, src.path, f.path).redirectErrorStream(true).start()
            try {
                assertEquals("true", p.inputStream.bufferedReader().readLine())
                assertFalse(PipelineWarmup.GameMark.free(f))
            } finally { p.destroyForcibly().waitFor() }
            assertTrue(f.isFile); assertTrue(PipelineWarmup.GameMark.free(f))
        } finally { dir.deleteRecursively() }
    }

    @Test fun aRoomStartIsKnownBeforeAnyWait() {
        assertTrue(PipelineWarmup.roomStart("45000:2:auto", "127.0.0.1:45000:1", null))
        assertTrue(PipelineWarmup.roomStart(null, "192.0.2.1:45000:2", null))
        assertTrue(PipelineWarmup.roomStart(null, null, "N64_RUMBLE=0, N64_NETPLAY=192.0.2.1:45000:2"))
        assertTrue(PipelineWarmup.roomStart(null, null, "N64_NETPLAY_SERVE=45000:2:auto"))
        assertFalse(PipelineWarmup.roomStart(null, null, "N64_NETPLAY_RB_CAP=2,N64_RUMBLE=0"))
        assertFalse(PipelineWarmup.roomStart(null, null, null))
    }

    @Test fun theProgressLineSaysWhose() {
        val now = 1_000_000L
        assertEquals(pack, PipelineWarmup.parseProgress("42 $now 3 89 malisx2 2 1000 0 0 $pack", now)!!.own)
        assertNull(PipelineWarmup.parseProgress("42 $now 3 89 malisx2 2 1000 0 0", now)!!.own)
    }

    private fun video(vararg v: Pair<VideoKey, String>) = VideoSettings.resolve(mapOf(*v), null)

    @Test fun whatTheSettingsHold() {
        val all = mapOf(VideoKey.Resolution to "2")
        val global = VideoSettings.resolve(all, null)
        val own1 = VideoSettings.resolve(all, mapOf(VideoKey.Resolution to "1"))
        val same = VideoSettings.resolve(all, mapOf(VideoKey.Resolution to "2"))
        val gl = VideoSettings.resolve(all, mapOf(VideoKey.Renderer to "gliden64"))
        // The pack's comes first, a game set to what Global has and one on GLideN64 need nothing, two games alike are one.
        val got = PipelineWarmup.savedOwn(global, listOf(own1, same, gl, own1), packs = true)
        assertEquals(listOf(true, false), got.map { it.pack })
        assertEquals(listOf(global.step.value, own1.step.value), got.map { it.step })
        assertEquals(1, PipelineWarmup.savedOwn(global, listOf(own1), packs = false).size)
        assertTrue(PipelineWarmup.savedOwn(global, emptyList(), packs = false).isEmpty())
    }

    @Test fun packsOffNeedNoPackRun() {
        assertTrue(PipelineWarmup.savedOwn(video(VideoKey.TexPack to "off"), emptyList(), packs = true).isEmpty())
    }

    @Test fun nothingForADriverTheUserAdded() {
        val v = video(VideoKey.Driver to UserDriver.PREFIX + "abc")
        assertNull(PipelineWarmup.ownOf(v, v.step, pack = true))
    }

    @Test fun aRuleDriverOnlyWithEverythingOnAuto() {
        val auto = video(); val picked = video(VideoKey.Driver to "malisx2")
        assertEquals("system", PipelineWarmup.ownOf(auto, auto.step, false, "system")!!.driver)
        assertEquals("malisx2", PipelineWarmup.ownOf(picked, picked.step, false, "system")!!.driver)
    }
}
