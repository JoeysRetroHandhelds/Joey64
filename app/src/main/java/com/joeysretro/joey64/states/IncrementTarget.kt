package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import java.io.File

/** Unlike the picker, a failed folder read must never become permission to write Slot 1. */
internal object IncrementTarget {
    fun choose(space: FileSpace, game: String, onTheirWay: Collection<Int> = emptyList()): Int? {
        val folder = DataKind.States.dir
        val names = try {
            when (space) {
                is TreeSpace -> space.freshNames(folder)
                is DirSpace -> {
                    val dir = File(space.root, folder)
                    dir.list()?.toList() ?: if (space.root.list()?.none { it.equals(folder, true) } == true)
                        emptyList() else null
                }
                else -> null
            }
        } catch (_: Exception) { null }
        return fromNames(game, names, onTheirWay)
    }

    // An interrupted replacement may leave the only good copy under .old. Never reuse it.
    /** [onTheirWay]: slots saved but not in the folder yet. */
    fun fromNames(game: String, names: List<String>?, onTheirWay: Collection<Int> = emptyList()): Int? {
        if (names == null) return null
        val stem = game.lowercase()
        val seen = HashSet<String>()
        return StateSlots.nextNumbered(names.mapNotNull {
            val name = it.lowercase()
            val slot = StateSlots.slotOf(stem, name.removeSuffix(".old").removeSuffix(".png"))
                ?: return@mapNotNull null
            // SAF permits distinct documents with the same name. Keep backups and thumbnails distinct.
            if (!seen.add(name)) return null
            slot
        } + onTheirWay)
    }
}
