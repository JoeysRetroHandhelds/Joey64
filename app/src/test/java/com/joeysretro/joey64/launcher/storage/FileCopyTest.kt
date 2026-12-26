package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.saves.AppBackup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Checked writes from a stream (backup restore, settings copy, save push) and the settings copy's zip check (code audit 2026-11-07). */
class FileCopyTest {
    private fun stalled(which: String) {
        val from = space()
        val to = space()
        val path = listOf("progress")
        from.file("progress").writeText("whole")
        to.file("progress").writeText("prior")
        var calls = 0
        var closed = false
        fun broken(dir: FileSpace) = object : FileSpace by dir {
            override fun openRead(path: List<String>) = object : java.io.ByteArrayInputStream("whole".toByteArray()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (++calls == 1) return super.read(b, off, 2)
                    if (calls > 5) throw IOException("test loop cutoff")
                    return 0
                }
                override fun close() { closed = true; super.close() }
            }
        }
        when (which) {
            "source" -> assertFalse(FileCopy.replaceChecked(broken(from), path, to, path))
            "check" -> assertFalse(FileCopy.replaceChecked(from, path, broken(to), path))
            else -> org.junit.Assert.assertThrows(IOException::class.java) {
                FileCopy.sameContent(from, path, broken(to), path)
            }
        }
        assertEquals(2, calls)
        assertTrue(closed)
        assertEquals("prior", to.file("progress").readText())
        assertEquals(listOf("progress"), to.root.list()!!.toList())
        assertTrue(FileCopy.replaceChecked(from, path, to, path))
        assertTrue(FileCopy.sameContent(from, path, to, path))
        assertEquals("whole", from.file("progress").readText())
    }

    @Test fun stalledSourceDoesNotPublish() = stalled("source")
    @Test fun stalledVerificationDoesNotPublish() = stalled("check")
    @Test fun stalledComparisonFailsClosed() = stalled("compare")

    @Test fun comparisonClosesSourceWhenDestinationOpenThrows() {
        val dir = DirSpace(tmp.root)
        var closed = false
        val source = object : FileSpace by dir {
            override fun openRead(path: List<String>) = object : java.io.ByteArrayInputStream(byteArrayOf(1)) {
                override fun close() { closed = true }
            }
        }
        val denied = object : FileSpace by dir {
            override fun openRead(path: List<String>): InputStream = throw IOException("denied")
        }
        org.junit.Assert.assertThrows(IOException::class.java) {
            FileCopy.sameContent(source, listOf("original"), denied, listOf("copy"))
        }
        assertTrue(closed)
    }

    @get:Rule val tmp = TemporaryFolder()

    private fun space() = DirSpace(tmp.newFolder())
    private fun DirSpace.file(path: String) = File(root, path)

    @Test fun writesANewFile() {
        val s = space()
        assertTrue(FileCopy.writeChecked("new save".byteInputStream(), s, listOf("saves", "Mario.srm")))
        assertEquals("new save", s.file("saves/Mario.srm").readText())
        assertEquals(listOf("Mario.srm"), s.file("saves").list()!!.toList())
    }

    @Test fun replacesAnOldFileAndLeavesNothingElse() {
        val s = space()
        s.file("saves").mkdirs(); s.file("saves/Mario.srm").writeText("old save")
        assertTrue(FileCopy.writeChecked("new save".byteInputStream(), s, listOf("saves", "Mario.srm")))
        assertEquals("new save", s.file("saves/Mario.srm").readText())
        assertEquals(listOf("Mario.srm"), s.file("saves").list()!!.toList())
    }

    @Test fun aStreamThatBreaksKeepsTheOldFileWhole() {
        val s = space()
        s.file("saves").mkdirs(); s.file("saves/Mario.srm").writeText("old save")
        val breaking = object : InputStream() {
            var n = 0
            override fun read(): Int = if (n++ < 100) 'x'.code else throw IOException("card out")
        }
        assertFalse(FileCopy.writeChecked(breaking, s, listOf("saves", "Mario.srm")))
        assertEquals("old save", s.file("saves/Mario.srm").readText())
        assertEquals(listOf("Mario.srm"), s.file("saves").list()!!.toList())
    }

    @Test fun leavesTheStreamOpenForTheNextZipEntry() {
        val zipBytes = zip("a.srm" to "first".toByteArray(), "b.srm" to "second".toByteArray())
        val s = space()
        ZipInputStream(zipBytes.inputStream()).use { z ->
            var e = z.nextEntry
            while (e != null) { assertTrue(FileCopy.writeChecked(z, s, listOf("saves", e.name))); e = z.nextEntry }
        }
        assertEquals("first", s.file("saves/a.srm").readText())
        assertEquals("second", s.file("saves/b.srm").readText())
    }

    private fun readsWhole(bytes: ByteArray) =
        AppBackup.readsWhole(tmp.newFile().apply { writeBytes(bytes) })

    @Test fun aWholeSettingsCopyReadsWhole() {
        assertTrue(readsWhole(zip(AppBackup.MANIFEST to "{}".toByteArray(), "library.json" to ByteArray(5000) { (it % 7).toByte() })))
    }

    @Test fun interruptedSettingsCopyAfterACompleteEntryCannotAuthorizeRemovals() {
        val whole = zip(AppBackup.MANIFEST to "{}".toByteArray(), "library.json" to "[1]".toByteArray())
        val secondHeader = (1..whole.size - 4).first { offset ->
            whole[offset] == 0x50.toByte() && whole[offset + 1] == 0x4b.toByte() &&
                whole[offset + 2] == 3.toByte() && whole[offset + 3] == 4.toByte()
        }
        assertFalse(readsWhole(whole.copyOf(secondHeader)))
        assertFalse(readsWhole(whole.copyOf(whole.size - 1)))
    }

    @Test fun aCutShortOrForeignCopyDoesNot() {
        val whole = zip(AppBackup.MANIFEST to "{}".toByteArray(), "library.json" to ByteArray(50_000) { (it * 31).toByte() })
        assertFalse(readsWhole(whole.copyOf(whole.size / 2)))
        assertFalse(readsWhole(zip("library.json" to "{}".toByteArray())))  // no manifest
        assertFalse(readsWhole("not a zip".toByteArray()))
        assertArrayEquals(whole, whole.copyOf())
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, b) in entries) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
        return out.toByteArray()
    }

    @Test fun aCutOffReplaceIsFinishedAtTheNextStart() {
        val s = space()
        s.file("saves/transferpak").mkdirs()
        // Killed between the two renames: only the old copy, aside.
        s.file("saves/transferpak/ports.txt.joey64-old").writeText("old lines")
        // Killed after the swap, before the old copy went: junk.
        s.file("saves/Mario.srm").writeText("new save".padEnd(296960)); s.file("saves/Mario.srm.joey64-old").writeText("old save".padEnd(296960))
        assertEquals(1, FileCopy.settleSwaps(s, listOf("saves", "transferpak")))
        assertEquals(0, FileCopy.settleSwaps(s, listOf("saves")))
        assertEquals("old lines", s.file("saves/transferpak/ports.txt").readText())
        assertEquals(listOf("ports.txt"), s.file("saves/transferpak").list()!!.toList())
        assertEquals("new save".padEnd(296960), s.file("saves/Mario.srm").readText())
        assertEquals(setOf("Mario.srm", "transferpak"), s.file("saves").list()!!.toSet())
        assertEquals(0, FileCopy.settleSwaps(s, listOf("nothing", "here")))
    }
}
