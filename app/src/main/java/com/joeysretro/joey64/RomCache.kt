package com.joeysretro.joey64

import java.io.File

/**
 * Where a start unpacks its ROM (cache/current-<id>.rom) or 64DD disk (cache/dd-<id>). Each start has a name of its own, never
 * used again: a restart that Android runs late, or after its process went, finds its own file or none, never another game's.
 * A file handed to the next process stays until this one ends ([tidy]). RomCacheTest.
 */
internal class RomCache {
    private val handed = HashSet<String>()
    private val used = HashSet<String>()

    /** [path] goes to the next process. */
    @Synchronized fun hand(path: String) {
        handed += path
        dir(path)?.setLastModified(System.currentTimeMillis())   // for [tidyOld] in the next process
    }

    /** A game of this process plays [path] until [done]. */
    @Synchronized fun use(path: String) { used += path }

    /** The game that played [path] has ended: what was unpacked for it goes, but for what was handed over. */
    @Synchronized fun done(path: String, restartPath: String? = null) {
        // A rebuilt screen has the same intent. Keep its file in use across the gap between screens.
        if (path == restartPath) return
        used -= path
        dir(path)?.takeIf { !kept(it) }?.deleteRecursively()
    }

    /**
     * The library opens: what a play that Android ended or a version before left goes too, without waiting for the next game.
     * Not what is under ten minutes old, which a process before this one may have handed to a game just starting.
     */
    @Synchronized fun tidyOld(dir: File, now: Long = System.currentTimeMillis()) {
        dir.listFiles()?.forEach { if (OURS.matches(it.name) && !kept(it) && now - it.lastModified() > YOUNG_MS) it.deleteRecursively() }
    }

    /** The file or folder of ours that [path] is, or is in; null for any other file. */
    private fun dir(path: String) = File(path).let { f -> listOfNotNull(f, f.parentFile).firstOrNull { OURS.matches(it.name) } }

    /** A new place in [dir]: [name]-<id>[ext]. */
    fun place(dir: File, name: String, ext: String = ""): File =
        File(dir, "$name-${java.util.UUID.randomUUID().toString().replace("-", "")}$ext")

    /** A drive can open another disk long after the start. Reserve its directory before unpacking there. */
    fun driveDir(dir: File): File = place(dir, "dd").also { use(it.path) }

    /** What earlier starts unpacked goes, but for what this process handed over. */
    @Synchronized fun tidy(dir: File) {
        dir.listFiles()?.forEach { if (OURS.matches(it.name) && !kept(it)) it.deleteRecursively() }
    }

    private fun kept(f: File) = (handed + used).any { it == f.path || it.startsWith(f.path + File.separator) }

    /** Without an ID: the one name of versions before. */
    private companion object {
        val OURS = Regex("current(-[0-9a-f]+)?\\.rom|dd(-[0-9a-f]+)?")
        const val YOUNG_MS = 10 * 60_000L
    }
}
