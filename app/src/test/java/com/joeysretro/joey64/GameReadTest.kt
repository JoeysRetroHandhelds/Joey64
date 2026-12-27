package com.joeysretro.joey64

import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GameReadTest {
    private var now = 5_000L
    private val read = GameRead { now }
    private val mb = 1024 * 1024

    /** [n] bytes of a ROM that take [msPerMb] a megabyte to come. */
    private fun card(bytes: ByteArray, msPerMb: Int): InputStream = object : ByteArrayInputStream(bytes) {
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, mb / 4)).also { if (it > 0) now += it.toLong() * msPerMb / mb }
    }
    private fun rom(size: Int) = ByteArray(size) { (it * 31 + it / 977).toByte() }.also { r -> byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40).copyInto(r) }

    @Test fun aSlowCardShowsAfterASecondWithTheTimeLeft() {
        read.begin(64L * mb, timed = true)
        val s = read.counted(card(rom(64 * mb), 333))
        val buf = ByteArray(mb)
        var got = 0
        var first = -1L
        while (true) {
            val n = s.read(buf); if (n < 0) break
            got += n
            if (first < 0 && read.slow()) first = now - 5_000
        }
        assertEquals(64 * mb, got)
        assertTrue("up after $first ms", first in 1_000L..1_100L)
        assertEquals(64, read.progress()!!.done)
        assertNull("read whole: no time", read.progress()!!.secondsLeft(now))
    }

    @Test fun theTimeLeftFollowsThePace() {
        read.begin(64L * mb, timed = true)
        val s = read.counted(card(rom(64 * mb), 333))
        s.skip(0)
        repeat(24 * 4) { s.read(ByteArray(mb / 4)) }
        val p = read.progress()!!
        assertEquals(24, p.done); assertEquals(64, p.total)
        assertTrue("${p.secondsLeft(now)}", p.secondsLeft(now)!! in 12L..14L)
    }

    @Test fun fastStorageNeverShowsIt() {
        read.begin(64L * mb, timed = true)
        val s = read.counted(card(rom(64 * mb), 14)) // 0.9 s in all
        while (s.read(ByteArray(mb)) >= 0) assertFalse(read.slow())
    }

    @Test fun nearlyThereDoesntFlashIt() {
        read.begin(10L * mb, timed = true)
        val s = read.counted(card(rom(10 * mb), 120)) // 1.2 s in all
        while (s.read(ByteArray(mb)) >= 0) assertFalse(read.slow())
    }

    @Test fun notStartedOrGivenUpShowsNothing() {
        now += 60_000
        assertFalse(read.slow())
        read.begin(0, timed = true); now += 1_500
        assertTrue(read.slow())
        assertNull("no size, no line", read.progress())
        read.cancel()
        assertFalse(read.slow())
    }

    @Test fun a7zHasNoTimeLeft() {
        read.begin(8L * mb, timed = false)
        val s = read.counted(card(rom(8 * mb), 1000))
        repeat(16) { s.read(ByteArray(mb)) }
        assertEquals(4, read.progress()!!.done)
        assertNull(read.progress()!!.secondsLeft(now))
        assertTrue(GameRead.is7z("Game.7Z")); assertFalse(GameRead.is7z("Game.zip")); assertFalse(GameRead.is7z(null))
    }

    @Test fun backStopsTheCopyAndLeavesNothing() {
        val dir = kotlin.io.path.createTempDirectory("read").toFile()
        val plain = rom(8 * mb)
        val zipped = java.io.ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> z.putNextEntry(ZipEntry("a.z64")); z.write(plain); z.closeEntry() } }.toByteArray()
        for ((name, bytes) in listOf("a.z64" to plain, "a.zip" to zipped)) {
            val r = GameRead { now }
            r.begin(bytes.size.toLong(), timed = true)
            val out = File(dir, "current.rom")
            var n = 0
            val end = try {
                RomFiles.extract({ r.counted(object : java.io.FilterInputStream(ByteArrayInputStream(bytes)) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 4096)).also { n += it; if (n > bytes.size / 2) r.cancel() }
                }) }, out, name); "read"
            } catch (e: IOException) { e.javaClass.simpleName }
            assertEquals(name, "Cancelled", end)
            assertEquals(name, emptyList<String>(), dir.list()!!.toList())
        }
        dir.deleteRecursively()
    }

    /** The file was read and its last check passed; Back comes before the library hears of it. */
    @Test fun backBeforeTheResultArrivesGivesTheStartUp() {
        val main = java.util.concurrent.LinkedBlockingQueue<Runnable>()
        val onMain = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { main.put(block) }
        }
        for (back in listOf(true, false)) {
            val r = GameRead { now }
            var got: Any? = null
            val job = kotlinx.coroutines.CoroutineScope(onMain).launch {
                got = try { r.on(kotlinx.coroutines.Dispatchers.IO) { "the game" } } catch (e: GameRead.Cancelled) { "given up" }
            }
            main.poll(10, java.util.concurrent.TimeUnit.SECONDS)!!.run()
            val result = main.poll(10, java.util.concurrent.TimeUnit.SECONDS)!!
            if (back) r.cancel()
            result.run()
            assertTrue(job.isCompleted)
            assertEquals(if (back) "given up" else "the game", got)
        }
    }
}
