package com.joeysretro.joey64.launcher.boxart

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** A new pick can share both path and modification time with the previous picture. */
internal class CoverKeys {
    private val picks = ConcurrentHashMap<String, Long>()

    fun key(file: File): String = file.path + "@" + file.lastModified() + "#" + (picks[file.path] ?: 0L)

    fun replaced(file: File) {
        picks.merge(file.path, 1L) { old, increment -> old + increment }
    }
}
