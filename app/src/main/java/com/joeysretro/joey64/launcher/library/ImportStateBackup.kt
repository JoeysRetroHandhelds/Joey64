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
    fun keep(space: FileSpace, name: String): Boolean {
        // Kept before, by a try whose own write then failed (a card going bad): one copy is enough.
        return keptAlready(space, name) || keepNew(space, name)
    }

    /** [from], a version of the state [name] that Save sync puts another one in place of, kept as [keep] keeps one. False when it can't be. */
    @Synchronized
    fun keepFile(space: FileSpace, name: String, from: java.io.File, sum: com.joeysretro.joey64.launcher.storage.SaveCheck.Sum, picture: ByteArray? = null): Boolean = try {
        val backups = listOf(DataKind.Backups.dir)
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HHmmss", java.util.Locale.US).format(java.util.Date())
        if (!space.exists(backups + DataKind.NO_MEDIA)) space.openWrite(backups + DataKind.NO_MEDIA).close()
        space.invalidateListing(backups)
        // The same one again, from a try that was cut off after this: one copy is enough.
        val had = space.list(backups).any { it.name.startsWith(PREFIX) && it.name.endsWith(" $name") && it.size == sum.length && sumOf(space, backups + it.name) == sum }
        had || run {
            var target = "$PREFIX$stamp $name"; var n = 2
            while (space.exists(backups + target)) { check(n <= 1000); target = "$PREFIX$stamp (${n++}) $name" }
            if (picture != null) FileCopy.createChecked(picture.inputStream(), space, backups + "$target.png", picture.size.toLong())
            from.inputStream().use { FileCopy.createChecked(it, space, backups + target, sum.length) } &&
                sumOf(space, backups + target) == sum
        }
    } catch (e: Exception) { false }

    private fun sumOf(space: FileSpace, path: List<String>) = space.openRead(path)?.use { com.joeysretro.joey64.launcher.storage.SaveCheck.sum(it) }

    private fun keepNew(space: FileSpace, name: String): Boolean = try {
        val states = listOf(DataKind.States.dir)
        val originals = space.list(states).filter { it.name == name || it.name == "$name.png" }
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

    /** The newest backup of [name] holds exactly the state as it is now, and its picture when it has one. */
    private fun keptAlready(space: FileSpace, name: String): Boolean = try {
        val originals = space.list(listOf(DataKind.States.dir)).filter { it.name == name || it.name == "$name.png" }
        val backups = listOf(DataKind.Backups.dir)
        val stamped = Regex(Regex.escape(PREFIX) + "\\d{4}-\\d\\d-\\d\\d \\d{6} (\\(\\d+\\) )?" + Regex.escape(name))
        val listed = space.list(backups)
        // By time, then by number: "(2)" sorts before the state's own name, so names alone wouldn't do.
        val last = listed.map { it.name }.filter { stamped.matches(it) }
            .maxWithOrNull(compareBy({ it.substring(PREFIX.length, PREFIX.length + 17) }, { Regex("^.{17} \\((\\d+)\\) ").find(it.substring(PREFIX.length))?.groupValues?.get(1)?.toInt() ?: 1 }))
        last != null && originals.any { it.name == name } && originals.all { !it.isDir && it.size > 0 } &&
            listed.any { it.name == "$last.png" } == originals.any { it.name == "$name.png" } &&
            originals.all { matches(space, listOf(DataKind.States.dir, it.name), backups + (last + it.name.removePrefix(name)), it.size) }
    } catch (e: Exception) { false }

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
