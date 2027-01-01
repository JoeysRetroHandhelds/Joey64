package com.joeysretro.joey64.launcher.storage

import java.io.File

/**
 * The temporary files that are being written under a name of their own, kept in a file: a run that ends halfway leaves one,
 * and the next run removes it ([sweep]). Only names noted here are ever removed, so another device's or program's stay.
 */
internal object PartNotes {
    private var file: File? = null
    private val earlier = LinkedHashSet<String>()
    private val now = LinkedHashSet<String>()

    @Synchronized fun open(at: File) {
        if (file == at) return
        file = at; earlier.clear(); now.clear()
        try { if (at.isFile) earlier += at.readLines().filter { it.isNotBlank() }.takeLast(MOST) } catch (_: Exception) { }
    }
    @Synchronized fun begin(path: List<String>) { if (file != null) { now += path.joinToString("/"); write() } }
    @Synchronized fun end(path: List<String>) { if (file != null && now.remove(path.joinToString("/"))) write() }
    /** What earlier runs didn't finish. */
    @Synchronized fun left(): List<List<String>> = earlier.map { it.split('/') }
    @Synchronized fun gone(path: List<String>) { if (earlier.remove(path.joinToString("/"))) write() }

    /** Removes what earlier runs left in [spaces]. One stays noted until every space that can have it was there to look in. */
    fun sweep(spaces: List<FileSpace>, all: Boolean): Int {
        var n = 0
        for (path in left()) {
            if (!path.last().endsWith(FileCopy.PART_SUFFIX)) continue
            var sure = all
            for (space in spaces) try {
                space.invalidateListing(path.dropLast(1))
                if (space.exists(path)) { if (space.delete(path)) n++ else sure = false }
            } catch (_: Exception) { sure = false }
            if (sure) gone(path)
        }
        return n
    }

    private fun write() = try { file!!.parentFile?.mkdirs(); file!!.writeText((earlier + now).joinToString("\n")) } catch (_: Exception) { }
    private const val MOST = 200
}
