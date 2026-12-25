package com.joeysretro.joey64.launcher.library

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class RomPrintsTest {
    private val asset = listOf(File("src/main/assets/romprints.bin"), File("app/src/main/assets/romprints.bin")).first { it.exists() }

    private fun rom(size: Int, seed: Int): ByteArray {
        val r = java.util.Random(seed.toLong())
        return ByteArray(size).also { r.nextBytes(it); RomByteOrder.BigEndian.magic.copyInto(it) }
    }

    private fun md5(b: ByteArray) = MessageDigest.getInstance("MD5").digest(b)

    private fun table(vararg roms: ByteArray): RomPrints {
        val out = ByteBuffer.allocate(8 + 32 * roms.size)
        out.putInt(0x4A525031).putInt(roms.size)
        for (r in roms) {
            val m = MessageDigest.getInstance("MD5")
            for (i in 0 until RomPrints.BLOCKS) m.update(r, RomPrints.offset(r.size.toLong(), i).toInt(), RomPrints.BLOCK)
            out.put(m.digest(), 0, 8).putInt(r.size).putInt(CRC32().also { it.update(r) }.value.toInt()).put(md5(r))
        }
        return RomPrints.read(ByteArrayInputStream(out.array()))
    }

    private fun channel(b: ByteArray): SeekableByteChannel = SeekableInMemoryByteChannel(b)

    private fun zip(vararg files: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> for ((n, b) in files) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    private fun turned(b: ByteArray, o: RomByteOrder) = b.copyOf().also { o.toBigEndian(it, it.size) }

    @Test fun aKnownRomReadsAsTheWholeReadDoes() {
        val a = rom(4 * 1024 * 1024, 1); val b = rom(1024 * 1024 + 4, 2)
        val t = table(a, b)
        for (r in listOf(a, b)) for (o in RomByteOrder.entries) {
            val file = turned(r, o)
            val whole = RomReader.read(ByteArrayInputStream(file))
            assertEquals(o, whole!!.byteOrder)
            assertEquals(whole, t.plain(channel(file)))
        }
        assertEquals(RomReader.read(ByteArrayInputStream(a)), t.zip(channel(zip("a.z64" to a))))
    }

    @Test fun anotherRomIsNotTaken() {
        val a = rom(4 * 1024 * 1024, 1)
        val t = table(a)
        assertNull(t.plain(channel(rom(4 * 1024 * 1024, 3))))
        assertNull(t.plain(channel(a.copyOf(a.size - 1024 * 1024))))          // cut off
        assertNull(t.plain(channel(a.copyOf().also { it[a.size - 1]++ })))     // the last byte
        assertNull(t.plain(channel(a.copyOf().also { it[0x20]++ })))           // its name
        assertNull(t.plain(channel(ByteArray(a.size))))                        // no ROM
        assertNull(t.plain(channel(zip("a.z64" to a))))                        // a zip under a ROM's name
        // Between the pieces: told as the original, which is why such a file is read whole later
        assertNotNull(t.plain(channel(a.copyOf().also { it[RomPrints.BLOCK + 10]++ })))
    }

    @Test fun zipsThatAreNotOneKnownRom() {
        val a = rom(2 * 1024 * 1024, 1); val b = rom(2 * 1024 * 1024, 2)
        val t = table(a, b)
        assertNull(t.zip(channel(zip("a.z64" to a.copyOf().also { it[RomPrints.BLOCK + 10]++ }))))   // the CRC covers every byte
        assertNull(t.zip(channel(zip("a.z64" to a, "b.z64" to b))))
        assertNull(t.zip(channel(zip("a.v64" to turned(a, RomByteOrder.ByteSwapped)))))
        assertNull(t.zip(channel(a)))
        assertNull(t.zip(channel(zip("a.z64" to a).let { it.copyOf(it.size / 2) })))
    }

    @Test fun piecesStayInTheFile() {
        for (size in listOf(1L shl 20, (1L shl 20) + 4, 12L shl 20, 64L shl 20)) {
            assertTrue(RomPrints.sampled(size))
            val at = (0 until RomPrints.BLOCKS).map { RomPrints.offset(size, it) }
            assertEquals(0L, at.first()); assertEquals(size - RomPrints.BLOCK, at.last())
            assertEquals(at.sorted(), at); assertTrue(at.all { it % 4 == 0L })
        }
        assertFalse(RomPrints.sampled((1L shl 20) - 4)); assertFalse(RomPrints.sampled((1L shl 20) + 2)); assertFalse(RomPrints.sampled((64L shl 20) + 4))
    }

    @Test fun theListedRomsRead() { assertTrue(asset.inputStream().use(RomPrints::read).count > 1000) }

    @Test fun aFastCardIsNeverSlow() {
        var t = 1000L
        val m = ReadMeter { t }
        assertFalse(m.slow)          // nothing read yet
        m.begin()
        repeat(100) { t += 100; m.add(3L * 1024 * 1024); assertFalse(m.slow) }
    }

    @Test fun aSlowCardIsFoundAfterThreeSeconds() {
        var t = 1000L
        val m = ReadMeter { t }
        m.begin()
        repeat(29) { t += 100; m.add(300 * 1024); assertFalse(m.slow) }
        t += 100
        assertTrue(m.slow)
        m.add(1L shl 40)
        assertTrue("stays slow", m.slow)
        val s = m.counted(ByteArrayInputStream(ByteArray(100)))
        assertEquals(50, s.read(ByteArray(50)))
        assertThrows(ReadMeter.SlowRead::class.java) { m.counted(ByteArrayInputStream(ByteArray(100))) { true }.read(ByteArray(50)) }
    }

    @Test fun aStoppedReadEndsAtTheNextPiece() {
        var stop = false; var read = 0L
        val meter = ReadMeter { 0 }.also { it.begin() }
        val input = meter.counted(java.io.ByteArrayInputStream(rom(4 shl 20, 9)), { stop })
        val buf = ByteArray(64 * 1024)
        try {
            while (true) { val n = input.read(buf); if (n < 0) break; read += n; if (read >= 1 shl 20) stop = true }
            org.junit.Assert.fail("read on")
        } catch (e: ReadMeter.Stopped) { }
        assertEquals(1L shl 20, read)
        assertTrue(!meter.slow)
    }

    /** The real dumps (JOEY64_TESTDATA, its BigEndian folder): each listed one told right from its zip and from its pieces, in one of the byte orders. */
    @Test fun realDumps() {
        val dir = System.getenv("JOEY64_TESTDATA")?.let { File(it, "BigEndian") }
        assumeTrue("set JOEY64_TESTDATA", dir?.isDirectory == true)
        val t = asset.inputStream().use(RomPrints::read)
        val told = java.util.concurrent.atomic.AtomicInteger(); val notTold = java.util.concurrent.atomic.AtomicInteger()
        // Few at a time: a 64 MB ROM is held twice, and the test process has a small heap
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val runs = dir!!.listFiles { f -> f.name.endsWith(".zip") }!!.sorted().mapIndexed { i, f -> pool.submit {
            val b = ZipFile(f).use { z -> z.entries().asSequence().firstOrNull { it.name.endsWith(".z64") }?.let { e ->
                ByteArray(e.size.toInt()).also { out -> java.io.DataInputStream(z.getInputStream(e)).readFully(out) } } } ?: return@submit
            val file = turned(b, RomByteOrder.entries[i % 3])
            val whole = RomReader.read(ByteArrayInputStream(file))
            val got = t.plain(channel(file))
            if (got == null) notTold.incrementAndGet() else { assertEquals(f.name, whole, got); told.incrementAndGet() }
            // A zip with two ROMs in it is read whole, as before
            val one = ZipFile(f).use { z -> z.entries().asSequence().count { !it.isDirectory } == 1 }
            f.inputStream().channel.use { c -> t.zip(c) }?.let { assertEquals(f.name, whole!!.copy(byteOrder = RomByteOrder.BigEndian), it) } ?: if (one) assertNull(f.name, got) else Unit
        } }
        try { runs.forEach { it.get() } } finally { pool.shutdown() }
        println("told ${told.get()}, read whole ${notTold.get()}")
        assertTrue(told.get() > 1000)
    }
}
