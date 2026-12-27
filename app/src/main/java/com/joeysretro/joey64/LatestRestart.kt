package com.joeysretro.joey64

import java.io.File

/**
 * Which restart was sent last, in [file], for the restart's own process to ask. One that a newer start's screen came to lie
 * on top of runs only when that is gone: by then the newer game has sent its own, or runs, and the older must not come back.
 * With no newer one it still counts, so a newer start that comes to nothing leaves the older game to start. LatestRestartTest.
 */
internal class LatestRestart(private val file: File) {
    /** [id] is the newest now. In one step: the other process reads the one before or this one, never half of it. */
    fun sent(id: String) {
        val part = File(file.path + ".part")
        try { part.writeText(id); if (!part.renameTo(file)) file.delete() } catch (_: java.io.IOException) { file.delete() }
    }

    /** A newer one than [id] is known. Not when the file is missing or can't be read: a restart isn't dropped on a guess. */
    fun replaced(id: String?): Boolean {
        val last = try { file.readText() } catch (_: java.io.IOException) { "" }
        return id != null && last.isNotEmpty() && last != id
    }
}
