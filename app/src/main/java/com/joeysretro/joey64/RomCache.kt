package com.joeysretro.joey64

import java.io.File

/**
 * Where a start unpacks its ROM (cache/current.rom) or 64DD disk (cache/dd). A file handed to the next process stays as it
 * is: a start that comes after that, before this process ends, gets a place of its own. Android may never run the restart
 * the file was for, with the newer start's screen on top of it, so the newer one can't just wait for the end. RomCacheTest.
 */
internal class RomCache {
    private val handed = HashSet<String>()

    /** [path] goes to the next process. */
    @Synchronized fun hand(path: String) { handed += path }

    /** The first of [name][ext], [name]-1[ext], ... in [dir] that isn't handed over and holds nothing that is. */
    @Synchronized fun place(dir: File, name: String, ext: String = ""): File =
        generateSequence(0) { it + 1 }.map { File(dir, if (it == 0) name + ext else "$name-$it$ext") }.first { !kept(it) }

    /** The further places earlier starts used go, but for what is handed over. */
    @Synchronized fun tidy(dir: File) {
        dir.listFiles()?.forEach { if (EXTRA.matches(it.name) && !kept(it)) it.deleteRecursively() }
    }

    private fun kept(f: File) = handed.any { it == f.path || it.startsWith(f.path + File.separator) }

    private companion object { val EXTRA = Regex("(current-[0-9]+\\.rom|dd-[0-9]+)") }
}
