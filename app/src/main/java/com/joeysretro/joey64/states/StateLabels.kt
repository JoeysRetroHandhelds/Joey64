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
    data class Label(val name: String, val pinned: Boolean = false, val unknown: Boolean = false) {
        val empty get() = name.isEmpty() && !pinned
        /** Nothing replaces or deletes its state by itself: pinned, or it can't be told. */
        val held get() = pinned || unknown
    }

    /** There may be a label, and it can't be read. */
    val UNKNOWN = Label("", unknown = true)

    fun path(saveName: String, slot: Int) = DIR + (StateSlots.fileName(saveName, slot) + END)

    /** The state file a label's file is of. */
    fun stateOf(label: String) = label.removeSuffix(END)

    /** A typed name as it's kept: one line, no spaces at its ends. */
    fun clean(name: String) = name.replace(Regex("\\s+"), " ").trim().take(MAX_NAME).trim()

    /** The label of the state in [slot], whose file has [size] bytes now (0 or less: not known); [UNKNOWN] when that can't be told. */
    fun read(space: FileSpace, saveName: String, slot: Int, size: Long): Label? = all(space, saveName, mapOf(slot to size))[slot]

    internal fun parse(text: String, size: Long): Label? {
        val o = JSONObject(text)
        val of = o.optLong("size")
        if (size > 0 && of > 0 && of != size) return null
        return Label(clean(o.optString("name")), o.optBoolean("pinned")).takeIf { !it.empty }
    }

    /** Every label of the game: [sizes] the numbered slots there are, with their files' sizes. One that can't be told is [UNKNOWN]. */
    fun all(space: FileSpace, saveName: String, sizes: Map<Int, Long>): Map<Int, Label> {
        if (sizes.isEmpty()) return emptyMap()
        val there = (try { space.listKnown(DIR) } catch (e: Exception) { null })?.mapTo(HashSet()) { it.name }
            ?: run { JLog.w(TAG, "the labels can't be listed"); return sizes.mapValues { UNKNOWN } }
        return sizes.mapNotNull { (slot, size) ->
            val listed = listOf(path(saveName, slot), old(saveName, slot)).filter { it.last() in there }
            // Some providers list a folder that has files as empty: by name then.
            if (listed.isEmpty() && there.isNotEmpty()) null else one(space, listed, slot, size, saveName)?.let { slot to it }
        }.toMap()
    }

    private fun one(space: FileSpace, listed: List<List<String>>, slot: Int, size: Long, saveName: String): Label? {
        // The copy a replace set aside says something only while there's no other.
        return try {
            val bytes = (if (listed.isEmpty()) listOf(path(saveName, slot), old(saveName, slot)) else listed.take(1))
                .firstNotNullOfOrNull { p -> space.openRead(p)?.use { it.readBytes() } }
            if (bytes != null) parse(String(bytes), size) else if (listed.isNotEmpty()) UNKNOWN else null
        } catch (e: Exception) { JLog.w(TAG, "label of ${StateSlots.logName(slot)}: ${e.javaClass.simpleName}"); UNKNOWN }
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
        !space.exists(path(saveName, slot)) && !space.exists(old(saveName, slot))
    } catch (e: Exception) { false }

    private fun old(saveName: String, slot: Int) = path(saveName, slot).let { it.dropLast(1) + (it.last() + FileCopy.OLD_SUFFIX) }

    /** The save name and slot of a state file's name, whatever the game; null for anything else and the auto save states. */
    fun slotIn(fileName: String): Pair<String, Int>? {
        val save = fileName.substringBeforeLast(".state", "")
        if (save.isEmpty()) return null
        return StateSlots.slotOf(save, fileName)?.let { save to it }
    }

    /** Where an import puts a state: [create], only where nothing is. */
    data class Place(val fileName: String, val create: Boolean)

    /**
     * An import never replaces a pinned state: when the state [fileName] is pinned, or that can't be told, it goes to the next
     * empty slot, or the one after the newest when Slots 1-10 are all taken. An IOException when it can't be told what's there.
     */
    fun placeFor(space: FileSpace, fileName: String): Place {
        val (save, slot) = slotIn(fileName) ?: return Place(fileName, create = false)
        val dir = listOf(DataKind.States.dir)
        space.invalidateListing(dir)
        val there = space.listKnown(dir) ?: throw java.io.IOException("the states can't be listed")
        val size = there.firstOrNull { it.name == fileName }?.size ?: return Place(fileName, create = true)
        if (read(space, save, slot, size)?.held != true) return Place(fileName, create = false)
        val used = there.mapNotNull { StateSlots.slotOf(save, it.name.removeSuffix(".old").removeSuffix(FileCopy.OLD_SUFFIX)) }
        val to = nextEmpty(slot, used) ?: StateSlots.nextNumbered(used) ?: throw java.io.IOException("no free slot")
        return Place(StateSlots.fileName(save, to), create = true)
    }

    /** Another state is at [fileName] now: a label there was the old one's, or of none. True when none is left. */
    fun replaced(space: FileSpace, fileName: String): Boolean {
        val (save, slot) = slotIn(fileName) ?: return true
        return drop(space, save, slot).also { if (!it) JLog.w(TAG, "the old label of ${StateSlots.logName(slot)} is still there") }
    }

    /** The first empty one of Slots 1-10 after [slot], then from the start; null when none is. */
    fun nextEmpty(slot: Int, used: Collection<Int>): Int? {
        val from = if (slot in 1..StateSlots.COUNT) slot else 0
        return (1..StateSlots.COUNT).map { (from + it - 1) % StateSlots.COUNT + 1 }.firstOrNull { it !in used }
    }
}
