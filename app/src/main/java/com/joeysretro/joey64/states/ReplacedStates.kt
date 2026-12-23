package com.joeysretro.joey64.states

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.ImportStateBackup
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import java.io.IOException
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * The save states another one replaced (an import, or a file another app put in the slot), which [ImportStateBackup] keeps
 * in backups/: the Saves page's Replaced save states (approved replaced-states mockup A, 2026-12-22). Putting one back
 * keeps the state that is in the slot first, and the kept copy goes only once the slot has it, so a cut-off run leaves
 * both. The caller holds the game's locks.
 */
internal object ReplacedStates {
    private const val TAG = "Joey64States"
    private val BACKUPS = listOf(DataKind.Backups.dir)
    private const val STAMP = "yyyy-MM-dd HHmmss"
    private val NUMBER = Regex("""\(\d+\) """)

    /** A kept state: [file] in backups/, of [slot] (StateSlots), replaced [at]. */
    data class Kept(val file: String, val slot: Int, val at: Long, val size: Long, val hasPicture: Boolean)

    /** [saveName]'s kept states, the last replaced first, then by slot (the auto save states before the slots). */
    fun list(entries: List<SpaceEntry>, saveName: String): List<Kept> {
        val files = entries.filter { !it.isDir }.groupBy { it.name }
        return files.values.mapNotNull { same ->
            // Some providers can hold two files of one name: neither can be told from the other.
            val e = same.singleOrNull() ?: return@mapNotNull null
            if (e.size <= 0) return@mapNotNull null
            val (at, rest) = parse(e.name) ?: return@mapNotNull null
            // "(2) " is ours when a second one was kept in the same second, unless the game's own name starts that way.
            val slot = slotOf(saveName, rest) ?: NUMBER.matchAt(rest, 0)?.let { slotOf(saveName, rest.substring(it.value.length)) } ?: return@mapNotNull null
            Kept(e.name, slot, at, e.size, files["${e.name}.png"]?.size == 1)
        }.sortedWith(compareByDescending<Kept> { it.at }.thenBy { if (StateSlots.isAuto(it.slot)) StateSlots.autoNumber(it.slot) - 100 else it.slot }.thenByDescending { it.file })
    }

    private fun slotOf(saveName: String, name: String): Int? = StateSlots.slotOf(saveName, name)
        ?: (1..StateSlots.AUTO_MAX).map { StateSlots.auto(it) }.firstOrNull { StateSlots.fileName(saveName, it) == name }

    /** When it was replaced, and the rest of the name after the prefix. */
    private fun parse(name: String): Pair<Long, String>? {
        if (!name.startsWith(ImportStateBackup.PREFIX)) return null
        val stamp = name.removePrefix(ImportStateBackup.PREFIX)
        if (stamp.length <= STAMP.length || stamp[STAMP.length] != ' ') return null
        val at = SimpleDateFormat(STAMP, Locale.US).apply { isLenient = false }.parse(stamp, ParsePosition(0)) ?: return null
        return at.time to stamp.substring(STAMP.length + 1)
    }

    /** The first empty one of Slots 1-10, or null; [used] the numbered slots there are. */
    fun firstEmpty(used: Collection<Int>): Int? = (1..StateSlots.COUNT).firstOrNull { it !in used }

    fun picture(space: FileSpace, k: Kept): ByteArray? =
        if (!k.hasPicture) null else try { space.openRead(BACKUPS + "${k.file}.png")?.use { it.readBytes() } } catch (e: IOException) { null }

    /**
     * Puts [k] in [into]. A state that is there is kept first when [mayReplace], else nothing is done.
     * False when it couldn't be put whole: [k] stays, and so does the state that was there, in its slot or in the list.
     */
    fun put(space: FileSpace, saveName: String, k: Kept, into: Int, mayReplace: Boolean, keep: (FileSpace, String) -> Boolean = ImportStateBackup::keep): Boolean {
        space.invalidateListing(BACKUPS)
        if (list(space.list(BACKUPS), saveName).none { it.file == k.file && it.size == k.size }) return false
        val name = StateSlots.fileName(saveName, into)
        val target = listOf(DataKind.States.dir, name)
        val thumb = StateSlots.thumbnailName(saveName, into)
        val bytes = try { space.openRead(BACKUPS + k.file)?.use { it.readBytes() } } catch (e: IOException) { null }
        if (bytes == null || bytes.size.toLong() != k.size) { JLog.w(TAG, "a kept ${StateSlots.logName(k.slot)} can't be read whole"); return false }
        val png = picture(space, k)
        if (space.exists(target)) {
            if (!mayReplace) return false
            if (!keep(space, name)) { JLog.w(TAG, "${StateSlots.logName(into)} can't be kept: left as it is"); return false }
        }
        try { StateWriter.write(space, name, bytes) } catch (e: IOException) { JLog.e(TAG, "can't put a kept state in ${StateSlots.logName(into)}: $e"); return false }
        // The picture of the state before must not stand for this one.
        val shown = png != null && try { StateWriter.write(space, thumb, png); true } catch (e: IOException) { JLog.w(TAG, "its picture: $e"); false }
        if (!shown) space.delete(listOf(DataKind.States.dir, thumb))
        // Read back whole before the kept copy goes.
        val there = try { space.openRead(target)?.use { it.readBytes() } } catch (e: IOException) { null }
        if (there == null || !there.contentEquals(bytes)) { JLog.e(TAG, "${StateSlots.logName(into)} doesn't read back: its kept copy stays"); return false }
        delete(space, k)
        JLog.i(TAG, "a kept ${StateSlots.logName(k.slot)} put in ${StateSlots.logName(into)}")
        return true
    }

    /** Deletes [k] and its picture; true when the state is gone. */
    fun delete(space: FileSpace, k: Kept): Boolean {
        if (!space.delete(BACKUPS + k.file)) return false
        space.delete(BACKUPS + "${k.file}.png")
        return true
    }
}
