package com.joeysretro.joey64.launcher.boxart

import java.util.concurrent.ConcurrentHashMap

/** A cover's key in memory: a replaced picture has the same name, so each replacement counts it up. */
internal class CoverKeys {
    private val picks = ConcurrentHashMap<String, Long>()

    /** [width]: decoded for a tile this wide; 0 whole. */
    fun key(name: String, width: Int = 0): String = name + "#" + (picks[name] ?: 0L) + "@" + width

    fun replaced(name: String) {
        picks.merge(name, 1L) { old, increment -> old + increment }
    }
}
