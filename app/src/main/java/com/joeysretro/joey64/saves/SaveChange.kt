package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File

internal class SaveChange(private val space: FileSpace, private val working: File?, private val name: String) {
    // Even when the folder has no save, the game can still have a local copy.
    fun keepForPak(hasSave: Boolean): Boolean = keep { !hasSave || SaveBackups.keepAside(space, name) }

    fun keep(backUpNow: () -> Boolean): Boolean {
        if (!backUpNow()) return false
        // A push can fail or preserve a conflict under backups/. Retention
        // above can rotate that very copy out. Keep the local bytes last,
        // without pruning the folder backup, before discarding either save.
        if (working == null || !working.exists()) return true
        return SaveBackups.keepAside(space, name, from = working)
    }

    fun delete(dropWorkingCopy: () -> Unit): Boolean {
        val ok = space.delete(listOf(DataKind.Saves.dir, name))
        if (ok) dropWorkingCopy()
        return ok
    }
}
