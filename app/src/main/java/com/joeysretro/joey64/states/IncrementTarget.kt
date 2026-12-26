package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import com.joeysretro.joey64.launcher.storage.raw
import java.io.File

/** Unlike the picker, a failed folder read must never become permission to write Slot 1. */
internal object IncrementTarget {
    fun choose(space: FileSpace, game: String, onTheirWay: Collection<Int> = emptyList()): Int? =
        fromNames(game, names(space), onTheirWay)

    /** What the states folder holds, read now; null when it can't be read. */
    fun names(space: FileSpace): List<String>? {
        val folder = DataKind.States.dir
        return try {
            when (val space = space.raw()) {
                is TreeSpace -> space.freshNames(folder)
                is DirSpace -> {
                    val dir = File(space.root, folder)
                    dir.list()?.toList() ?: if (space.root.list()?.none { it.equals(folder, true) } == true)
                        emptyList() else null
                }
                else -> null
            }
        } catch (_: Exception) { null }
    }

    // An interrupted replacement may leave the only good copy under .old. Never reuse it.
    /** [onTheirWay]: slots saved but not in the folder yet. */
    fun fromNames(game: String, names: List<String>?, onTheirWay: Collection<Int> = emptyList()): Int? =
        numbers(game, names)?.let { StateSlots.nextNumbered(it + onTheirWay) }

    /** The slots [names] take, pictures and copies set aside too; null when that can't be told. */
    fun numbers(game: String, names: List<String>?): Set<Int>? {
        if (names == null) return null
        val stem = game.lowercase()
        val seen = HashSet<String>()
        val slots = HashSet<Int>()
        for (n in names) {
            val name = n.lowercase()
            val slot = StateSlots.slotOf(stem, name.removeSuffix(".old").removeSuffix(".png")) ?: continue
            // SAF permits distinct documents with the same name. Keep backups and thumbnails distinct.
            if (!seen.add(name)) return null
            slots += slot
        }
        return slots
    }
}
