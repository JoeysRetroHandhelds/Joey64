package com.joeysretro.joey64

import java.io.File

/**
 * Where a start unpacks its ROM (cache/current-<id>.rom) or 64DD disk (cache/dd-<id>). Each start has a name of its own, never
 * used again: a restart that Android runs late, or after its process went, finds its own file or none, never another game's.
 * A file handed to the next process stays until this one ends ([tidy]). RomCacheTest.
 */
internal class RomCache {
    private val handed = HashSet<String>()

    /** [path] goes to the next process. */
    @Synchronized fun hand(path: String) { handed += path }

    /** A new place in [dir]: [name]-<id>[ext]. */
    fun place(dir: File, name: String, ext: String = ""): File =
        File(dir, "$name-${java.util.UUID.randomUUID().toString().replace("-", "")}$ext")

    /** What earlier starts unpacked goes, but for what this process handed over. */
    @Synchronized fun tidy(dir: File) {
        dir.listFiles()?.forEach { if (OURS.matches(it.name) && !kept(it)) it.deleteRecursively() }
    }

    private fun kept(f: File) = handed.any { it == f.path || it.startsWith(f.path + File.separator) }

    /** Without an ID: the one name of versions before. */
    private companion object { val OURS = Regex("current(-[0-9a-f]+)?\\.rom|dd(-[0-9a-f]+)?") }
}
