package com.joeysretro.joey64.video

import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

/** Queue 5t: texture packs in a .zip or .7z (mockup texzip5t.png). */
class TexArchivesTest {
    private val tmp: File = Files.createTempDirectory("texzip").toFile()

    private fun zip(name: String, files: Map<String, ByteArray>): File {
        val f = File(tmp, name)
        ZipArchiveOutputStream(f).use { z ->
            for ((n, b) in files) { z.putArchiveEntry(ZipArchiveEntry(n)); z.write(b); z.closeArchiveEntry() }
        }
        return f
    }

    private fun sevenZ(name: String, files: Map<String, ByteArray>): File {
        val f = File(tmp, name)
        SevenZOutputFile(f).use { z ->
            for ((n, b) in files) {
                val e = z.createArchiveEntry(File(tmp, "x"), n).apply { setHasStream(true); size = b.size.toLong() }
                z.putArchiveEntry(e); z.write(b); z.closeArchiveEntry()
            }
        }
        return f
    }

    private fun list(f: File) = RandomAccessFile(f, "r").channel.use { TexArchives.listChannel(it, f.name) }
    private fun extract(f: File, total: Long, want: (String) -> File?) =
        RandomAccessFile(f, "r").channel.use { TexArchives.extractChannel(it, f.name, total, want, { _, _ -> }, {}) }

    private val png = ByteArray(300) { it.toByte() }
    private val hts = ByteArray(5000) { (it * 7).toByte() }

    @Test fun packsFoundInsideAZipAnd7z() {
        for (f in listOf(
            zip("MK64 HD.zip", mapOf("MK64 HD/MARIOKART64_HIRESTEXTURES.hts" to hts, "readme.txt" to ByteArray(3))),
            sevenZ("MK64 HD.7z", mapOf("MK64 HD/MARIOKART64_HIRESTEXTURES.hts" to hts, "readme.txt" to ByteArray(3))))) {
            val l = list(f)
            assertNull(l.problem)
            val packs = TexPacks.findInArchive(l.entries, "tree", "doc:${f.name}", f.name)
            val p = packs.single()
            assertEquals("MARIOKART64", p.packName)
            assertEquals("MK64 HD", p.shown)
            assertEquals(5000, p.size)
            assertEquals("doc:${f.name}!MK64 HD/MARIOKART64_HIRESTEXTURES.hts", p.id)
            assertEquals("MK64 HD/MARIOKART64_HIRESTEXTURES.hts", p.entry)
            assertTrue(p.takenOut)
            assertTrue(p.converts)
            assertEquals(p, TexPack.of(p.toJson())) // kept in index.json
            // Taken out whole.
            val out = File(tmp, "out-${f.name}.hts")
            assertNull(extract(f, p.size) { n -> if (n == p.entry) out else null })
            assertTrue(out.readBytes().contentEquals(hts))
        }
    }

    @Test fun pngPackAndHtcInOneArchive() {
        val f = sevenZ("GE 4K.7z", mapOf(
            "GOLDENEYE/ui/GOLDENEYE#1234ABCD#0#2_all.png" to png,
            "GOLDENEYE/lvl/GOLDENEYE#89ABCDEF#3#1_all.png" to png,
            "PAPER MARIO_HIRESTEXTURES.htc" to hts))
        val packs = TexPacks.findInArchive(list(f).entries, "doc:GE 4K.7z", "doc:GE 4K.7z", "GE 4K.7z")
        assertEquals(2, packs.size)
        val ge = packs.first { it.png }
        assertEquals("GOLDENEYE/", ge.entry)
        assertEquals(600, ge.size)
        assertFalse(ge.takenOut)
        val htc = packs.first { it.htc }
        assertEquals("PAPER MARIO", htc.packName)
        assertTrue(htc.converts)
        // The PNG step takes only that pack's PNGs, below a folder named for the game.
        val dir = File(tmp, "conv/GOLDENEYE")
        assertNull(extract(f, ge.size) { n -> if (TexPacks.pngsOf(ge, n)) File(dir, n.removePrefix(ge.entry!!)) else null })
        assertTrue(File(dir, "ui/GOLDENEYE#1234ABCD#0#2_all.png").readBytes().contentEquals(png))
        assertTrue(File(dir, "lvl/GOLDENEYE#89ABCDEF#3#1_all.png").isFile)
        assertFalse(File(dir, "PAPER MARIO_HIRESTEXTURES.htc").exists())
        // A second run keeps what's there at its size (picks up where it left off).
        val stamp = File(dir, "ui/GOLDENEYE#1234ABCD#0#2_all.png").lastModified()
        assertNull(extract(f, ge.size) { n -> if (TexPacks.pngsOf(ge, n)) File(dir, n.removePrefix(ge.entry!!)) else null })
        assertEquals(stamp, File(dir, "ui/GOLDENEYE#1234ABCD#0#2_all.png").lastModified())
    }

    @Test fun namesOutsideThePackAreRefused() {
        assertTrue(TexArchives.unsafe("../evil.png"))
        assertTrue(TexArchives.unsafe("a/../../b"))
        assertTrue(TexArchives.unsafe("/abs/path"))
        assertTrue(TexArchives.unsafe("C:\\x\\y"))
        assertTrue(TexArchives.unsafe("a\\..\\b"))
        assertFalse(TexArchives.unsafe("GOLDENEYE/x..y.png"))
        val f = zip("bad.zip", mapOf("GOLDENEYE_HIRESTEXTURES.hts" to hts, "../outside.txt" to ByteArray(4)))
        val l = list(f)
        assertEquals(TexArchives.OUTSIDE, l.problem)
        assertTrue(l.entries.isEmpty())
        assertEquals(TexArchives.OUTSIDE, extract(f, 1) { File(tmp, "never") })
        assertFalse(File(tmp, "outside.txt").exists())
    }

    @Test fun aDamagedArchiveSaysSo() {
        val f = File(tmp, "broken.zip").apply { writeBytes(ByteArray(2000) { 0x41 }) }
        val e = try { list(f); null } catch (x: Exception) { x }
        // listChannel throws; list() (through a document) turns that into the line.
        assertTrue(e != null)
        assertEquals("Can't open it: the .zip is damaged", TexArchives.damaged("broken.zip").text(com.joeysretro.joey64.TestWords))
        assertEquals("Can't open it: the .7z is damaged", TexArchives.damaged("x.7Z").text(com.joeysretro.joey64.TestWords))
    }

    @Test fun anArchiveWithNoPackHasNone() {
        val f = zip("photos.zip", mapOf("a.png" to png, "b/readme.txt" to ByteArray(2)))
        assertTrue(TexPacks.findInArchive(list(f).entries, "t", "u", "photos.zip").isEmpty())
    }

    // The storage filling between two PNGs (each under the 4 MB between the checks inside one): stopped as "no room",
    // tried again later, with no `.part` left.
    @Test fun aFullStorageBetweenSmallFilesStops() {
        val f = zip("small.zip", mapOf("G/a.png" to png, "G/b.png" to png, "G/c.png" to png))
        val dir = File(tmp, "small")
        val before = TexArchives.roomAt
        var asked = 0
        try {
            TexArchives.roomAt = { if (++asked <= 1) 1L shl 30 else TexArchives.MIN_ROOM - 1 }
            assertEquals(TexArchives.NO_ROOM, extract(f, 3L * png.size) { n -> File(dir, n) })
        } finally { TexArchives.roomAt = before }
        assertTrue(TexArchives.NO_ROOM.reason.retried)
        assertEquals(listOf("a.png"), File(dir, "G").list()!!.toList())
    }

    // Audit 0.2.9: in a solid .7z the entries before the wanted one are unpacked inside the library's read; [hold] (which
    // waits while a game is played) is called during that too, not only between files.
    @Test fun solid7zSkipCallsHold() {
        // src/test/resources/solid.7z (7-Zip -ms=on, one LZMA2 block): big.bin, 200 KB of random bytes, then this test's hts
        // (commons-compress writes each file in its own block, where a skip reads nothing).
        val f = File(tmp, "solid.7z").also { o -> javaClass.classLoader!!.getResourceAsStream("solid.7z")!!.use { i -> o.outputStream().use { i.copyTo(it) } } }
        val out = File(tmp, "out.hts")
        var holds = 0
        val why = RandomAccessFile(f, "r").channel.use { ch ->
            TexArchives.extractChannel(ch, f.name, hts.size.toLong(), { n -> if (n.replace('\\', '/') == "P/P_HIRESTEXTURES.hts") out else null },
                { _, _ -> }, { holds++ }, tickEvery = 32L shl 10)
        }
        assertNull(why)
        assertTrue(out.readBytes().contentEquals(hts))
        assertTrue("holds $holds", holds >= 2) // one before the file, at least one while big.bin was skipped
    }

    // Audit 0.2.9: an entry that unpacks to more than the zip says it holds stops there (a deflate bomb filled storage).
    @Test fun zipEntryLargerThanItSaysStops() {
        val f = zip("liar.zip", mapOf("P/P_HIRESTEXTURES.hts" to hts))
        // The central directory's uncompressed size (offset 24 of its entry) says 100 bytes.
        val b = f.readBytes()
        var at = -1
        for (k in 0 until b.size - 4) if (b[k] == 0x50.toByte() && b[k + 1] == 0x4b.toByte() && b[k + 2] == 1.toByte() && b[k + 3] == 2.toByte()) { at = k; break }
        assertTrue(at >= 0)
        java.nio.ByteBuffer.wrap(b, at + 24, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(100)
        f.writeBytes(b)
        val out = File(tmp, "liar.hts")
        val why = extract(f, 100) { out }
        assertEquals(TexArchives.damaged(f.name), why)
        assertFalse(out.exists())
        assertFalse(File(out.path + ".part").exists())
    }
}
