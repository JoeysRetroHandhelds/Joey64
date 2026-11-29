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

/** Queue 5t: texture packs in a .zip or .7z (approved mockup texzip5t.png). */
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
        assertEquals("Can't open it: the .zip is damaged", TexArchives.damaged("broken.zip"))
        assertEquals("Can't open it: the .7z is damaged", TexArchives.damaged("x.7Z"))
    }

    @Test fun anArchiveWithNoPackHasNone() {
        val f = zip("photos.zip", mapOf("a.png" to png, "b/readme.txt" to ByteArray(2)))
        assertTrue(TexPacks.findInArchive(list(f).entries, "t", "u", "photos.zip").isEmpty())
    }
}
