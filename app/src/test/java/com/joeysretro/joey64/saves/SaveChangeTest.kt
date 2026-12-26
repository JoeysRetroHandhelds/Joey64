package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveChangeTest {
    @get:Rule val tmp = TemporaryFolder()
    private val name = "Game.srm"
    private fun real(text: String) = text.padEnd(296960)

    @Test fun keepOneCannotDiscardUnsyncedProgress() {
        val space = DirSpace(tmp.root)
        val working = File(tmp.newFolder("private"), name).apply { writeText("latest play") }
        File(tmp.newFolder("saves"), name).writeText("folder play")
        assertTrue(SaveBackups.keepAside(space, name, from = working))
        val change = SaveChange(space, working, name)
        assertTrue(change.keep { SaveBackups.backUp(space, "Game", BackupWhen.OnStart, 1).ok })
        assertTrue(change.delete { working.delete() })
        val retained = File(tmp.root,"backups").listFiles()!!.filter { it.extension == "srm" }
        assertEquals(setOf("latest play","folder play"), retained.map { it.readText() }.toSet())
    }

    @Test fun restoringOldestKeepsBothCurrentCopiesEvenIfRotationRemovesTheSelection() {
        val space = DirSpace(tmp.root)
        val working = File(tmp.newFolder("private"), name).apply { writeText(real("latest play")) }
        val target = File(tmp.newFolder("saves"), name).apply { writeText(real("old")) }
        val selected = SaveBackups.backUp(space, "Game", BackupWhen.OnStart, 1).made.single()
        val b = SaveManager.Backup(selected, name, 0L, 296960L)
        target.writeText(real("folder play"))
        val change = SaveChange(space, working, name)
        BackupRestore.restore(space, tmp.newFolder(), b) {
            change.keep { SaveBackups.backUp(space, "Game", BackupWhen.OnStart, 1).ok }
        }
        assertEquals("old", target.readText().trim())
        assertFalse(File(tmp.root,"backups/$selected").exists())
        val retained = File(tmp.root,"backups").listFiles()!!.filter { it.extension == "srm" }
        assertEquals(setOf("latest play","folder play"), retained.map { it.readText().trim() }.toSet())
    }

    @Test fun refusedFolderDeleteMustLeaveLocalAndStampAlone() {
        val denied = object : FileSpace by DirSpace(tmp.root) {
            override fun delete(path: List<String>) = false
        }
        var dropped = false
        assertFalse(SaveChange(denied, null, name).delete { dropped = true })
        assertFalse(dropped)
    }

    @Test fun refuseToProceedIfWorkingCopyCannotBeKept() {
        val denied = object : FileSpace by DirSpace(tmp.root) {
            override fun openWrite(path: List<String>): java.io.OutputStream = throw IOException()
        }
        val working = tmp.newFile(name).apply { writeText("local") }
        assertFalse(SaveChange(denied, working, name).keep { true })
        assertEquals("local", working.readText())
        assertTrue(SaveChange(denied, null, name).keep { true })
        assertFalse(SaveChange(denied, null, name).keep { false })
    }
}
