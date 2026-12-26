package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DirSpace
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupRestoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val disk = "Game.d64.disk_save"

    /** [text] as a save of a length its kind can have. */
    private fun real(text: String, zip: Boolean = true) = text.padEnd(if (zip) 1 shl 20 else 296960)

    private fun archive(vararg names: String, content: String = real("earlier")): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for (name in names) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun attempt(bytes: ByteArray, valid: Boolean, size: Long = bytes.size.toLong(),
                        zip: Boolean = true, keep: Boolean = true) {
        val root = tmp.newFolder()
        val cache = File(root, "cache").apply { mkdir() }
        val save = File(File(root, "saves").apply { mkdir() }, if (zip) disk else "Game.srm")
        save.writeText("current")
        val selected = File(File(root, "backups").apply { mkdir() }, if (zip) "copy.zip" else "copy.srm")
        selected.writeBytes(bytes)
        val b = SaveManager.Backup(selected.name, save.name, 0L, size)
        var calls = 0
        val ok = try {
            BackupRestore.restore(DirSpace(root), cache, b) {
                calls++
                if (keep) assertTrue(selected.delete())
                keep
            }
            true
        } catch (_: IOException) { false }
        assertEquals(valid && keep, ok)
        assertEquals(if (valid) 1 else 0, calls)
        assertEquals(if (ok) "earlier" else "current", save.readText().trim())
        assertEquals(!ok, selected.exists())
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun rotationCannotLoseTheSelection() {
        attempt(archive(disk), true)
        attempt(real("earlier", zip = false).toByteArray(), true, size = -1, zip = false)
        attempt(archive(disk), true, keep = false)
    }

    @Test fun snapshotTruncatedDuringRotationCannotReplaceCurrentSave() {
        val cache = tmp.newFolder()
        val current = File(tmp.newFolder("saves"), "Game.srm").apply { writeText("current") }
        File(tmp.newFolder("backups"), "old.srm").writeText(real("earlier", zip = false))
        val b = SaveManager.Backup("old.srm", "Game.srm", 0L, 296960L)
        try {
            BackupRestore.restore(DirSpace(tmp.root), cache, b) {
                cache.listFiles()!!.single().writeText("ear")
                true
            }
            fail("accepted a truncated snapshot")
        } catch (_: IOException) {}
        assertEquals("current", current.readText())
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun rejectBeforeRetention() {
        attempt(archive("Other.d64.disk_save"), false)
        attempt(archive(disk, "extra"), false)
        attempt(archive(disk, content = ""), false)
        attempt(archive(disk).copyOf(50), false)
        attempt(archive(disk).apply { this[30 + disk.length + 2] = 0 }, false)
        attempt(archive(disk, content = "earlier"), false)
        attempt("earlier".toByteArray(), false, zip = false)
        attempt(byteArrayOf(), false, zip = false)
        attempt("ear".toByteArray(), false, size = 7, zip = false)
    }
}
