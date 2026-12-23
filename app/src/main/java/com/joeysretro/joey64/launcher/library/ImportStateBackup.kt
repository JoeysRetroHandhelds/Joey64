package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileCopy.readNBytesCompat
import com.joeysretro.joey64.launcher.storage.FileSpace

/** Keep the old state and its picture together before replacing a slot, including Auto,
 * in backups/ under a common prefix. Removing that prefix restores the original slot names.
 * Serialize creation because some providers create duplicate folders on concurrent first use. */
internal object ImportStateBackup {
    /** Then the time and the state's own name (states/ReplacedStates reads them back). */
    const val PREFIX = "Before import "

    @Synchronized
    fun keep(space: FileSpace, name: String): Boolean = try {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HHmmss", java.util.Locale.US).format(java.util.Date())
        val backups = DataKind.Backups.dir
        val marker = listOf(backups, DataKind.NO_MEDIA)
        if (!space.exists(marker)) space.openWrite(marker).close()
        var prefix = "$PREFIX$stamp "
        var n = 2
        while (space.exists(listOf(backups, prefix + name)) || space.exists(listOf(backups, prefix + name + ".png"))) {
            check(n <= 1000)
            prefix = "$PREFIX$stamp (${n++}) "
        }
        val states = listOf(DataKind.States.dir)
        val originals = space.list(states).filter { it.name == name || it.name == "$name.png" }
        val state = originals.single { it.name == name }
        val picture = originals.filter { it.name == "$name.png" }
        check(picture.size <= 1 && space.exists(states + "$name.png") == picture.isNotEmpty())
        // Publish the slot last so a missing or short preview cannot leave a restorable-looking slot.
        val files = picture + state
        // Two identical short reads can compare equal. Require an independent positive length.
        check(files.all { !it.isDir && it.size > 0 })
        files.all { file ->
            val target = listOf(backups, prefix + file.name)
            space.openRead(states + file.name)?.use { FileCopy.createChecked(it, space, target, file.size) } == true
        } && files.all { file ->
            matches(space, states + file.name, listOf(backups, prefix + file.name), file.size)
        } && space.list(states).filter { it.name == name || it.name == "$name.png" }
            .sortedBy { it.name } == originals.sortedBy { it.name }
    } catch (e: Exception) {
        false
    }

    private fun matches(space: FileSpace, source: List<String>, backup: List<String>, size: Long): Boolean {
        val saved = space.list(backup.dropLast(1)).singleOrNull { it.name == backup.last() } ?: return false
        if (saved.isDir || saved.size != size) return false
        val a = ByteArray(65536)
        val b = ByteArray(a.size)
        (space.openRead(source) ?: return false).use { input ->
            (space.openRead(backup) ?: return false).use { copy ->
                var remaining = size
                while (remaining > 0) {
                    val count = minOf(remaining, a.size.toLong()).toInt()
                    if (input.readNBytesCompat(a, 0, count) != count ||
                        copy.readNBytesCompat(b, 0, count) != count || !a.contentEquals(b)) return false
                    remaining -= count
                }
                return input.read() == -1 && copy.read() == -1
            }
        }
    }
}
