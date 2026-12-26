package com.joeysretro.joey64.states

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import org.json.JSONObject

/**
 * The names and pins of save states. A state file stays exactly as RetroArch reads it, so what the player gave it is kept
 * beside it: `states/labels/<state file name>.json`, one file per state, in a folder of its own that nothing takes for a
 * state (older versions skip it in a backup too).
 *
 * A label belongs to one state, not to its slot: it holds the state file's size, and a file of another size (another app's, or
 * one a restore brought) has no label. Whatever writes, moves or deletes a state here drops or rewrites its label.
 */
object StateLabels {
    private const val TAG = "Joey64States"
    const val FOLDER = "labels"
    private const val END = ".json"
    /** Longest name kept. */
    const val MAX_NAME = 40
    val DIR = listOf(DataKind.States.dir, FOLDER)

    /** [name] is empty when only pinned. */
    data class Label(val name: String, val pinned: Boolean = false) { val empty get() = name.isEmpty() && !pinned }

    fun path(saveName: String, slot: Int) = DIR + (StateSlots.fileName(saveName, slot) + END)

    /** A typed name as it's kept: one line, no spaces at its ends. */
    fun clean(name: String) = name.replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim()

    /** The label of the state in [slot], whose file has [size] bytes now (0 or less: not known). */
    fun read(space: FileSpace, saveName: String, slot: Int, size: Long): Label? = try {
        (space.openRead(path(saveName, slot)) ?: space.openRead(old(saveName, slot)))?.use { it.readBytes() }?.let { parse(String(it), size) }
    } catch (e: Exception) { JLog.w(TAG, "label of ${StateSlots.logName(slot)}: ${e.javaClass.simpleName}"); null }

    internal fun parse(text: String, size: Long): Label? {
        val o = JSONObject(text)
        val of = o.optLong("size")
        if (size > 0 && of > 0 && of != size) return null
        return Label(clean(o.optString("name")), o.optBoolean("pinned")).takeIf { !it.empty }
    }

    /** Every label of the game: [sizes] the numbered slots there are, with their files' sizes. */
    fun all(space: FileSpace, saveName: String, sizes: Map<Int, Long>): Map<Int, Label> {
        val there = try { space.list(DIR).mapTo(HashSet()) { it.name.removeSuffix(FileCopy.OLD_SUFFIX) } } catch (e: Exception) { return emptyMap() }
        if (there.isEmpty()) return emptyMap()
        return sizes.filterKeys { path(saveName, it).last() in there }.mapNotNull { (slot, size) -> read(space, saveName, slot, size)?.let { slot to it } }.toMap()
    }

    /** Gives the state in [slot], [size] bytes, this label; an empty one goes. False when it can't be written: the old one stays. */
    fun write(space: FileSpace, saveName: String, slot: Int, size: Long, label: Label): Boolean {
        if (label.empty) return drop(space, saveName, slot)
        val text = JSONObject().put("name", label.name).put("pinned", label.pinned).put("size", size).toString()
        return try { FileCopy.writeChecked(text.byteInputStream(), space, path(saveName, slot), known = true) }
            catch (e: Exception) { JLog.w(TAG, "label of ${StateSlots.logName(slot)} not written: ${e.javaClass.simpleName}"); false }
    }

    /** The state in [slot] went or another took its place. True when no label is left. */
    fun drop(space: FileSpace, saveName: String, slot: Int): Boolean = try {
        for (p in listOf(path(saveName, slot), old(saveName, slot))) if (space.exists(p)) space.delete(p)
        !space.exists(path(saveName, slot))
    } catch (e: Exception) { false }

    private fun old(saveName: String, slot: Int) = path(saveName, slot).let { it.dropLast(1) + (it.last() + FileCopy.OLD_SUFFIX) }

    /** The save name and slot of a state file's name, whatever the game; null for anything else and the auto save states. */
    fun slotIn(fileName: String): Pair<String, Int>? {
        val save = fileName.substringBeforeLast(".state", "")
        if (save.isEmpty()) return null
        return StateSlots.slotOf(save, fileName)?.let { save to it }
    }

    /**
     * An import never replaces a pinned state: when the state [fileName] is pinned, the file name of the next empty slot, or of
     * the one after the newest when Slots 1-10 are all taken. Null when it isn't pinned.
     */
    fun insteadOf(space: FileSpace, fileName: String): String? {
        val (save, slot) = slotIn(fileName) ?: return null
        val size = space.entry(listOf(DataKind.States.dir, fileName))?.size ?: return null
        if (read(space, save, slot, size)?.pinned != true) return null
        space.invalidateListing(listOf(DataKind.States.dir))
        val used = space.list(listOf(DataKind.States.dir)).mapNotNull { StateSlots.slotOf(save, it.name.removeSuffix(".old")) }
        val to = nextEmpty(slot, used) ?: StateSlots.nextNumbered(used) ?: throw java.io.IOException("no free slot")
        return StateSlots.fileName(save, to)
    }

    /** The state [fileName] was replaced by an import: its name was the old one's. */
    fun replaced(space: FileSpace, fileName: String) { slotIn(fileName)?.let { (save, slot) -> drop(space, save, slot) } }

    /** The first empty one of Slots 1-10 after [slot], then from the start; null when none is. */
    fun nextEmpty(slot: Int, used: Collection<Int>): Int? {
        val from = if (slot in 1..StateSlots.COUNT) slot else 0
        return (1..StateSlots.COUNT).map { (from + it - 1) % StateSlots.COUNT + 1 }.firstOrNull { it !in used }
    }
}
