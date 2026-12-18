package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.IOException

internal object StateReader {
    private fun path(name: String) = listOf(DataKind.States.dir, name)

    // Null means genuinely absent. Never record a denied or partial read
    // as an empty slot: Undo would delete the new state on that assumption.
    fun read(space: FileSpace, name: String): ByteArray? {
        try {
            for (candidate in listOf(name, "$name.old")) {
                val path = path(candidate)
                val info = space.entry(path)
                val stream = space.openRead(path)
                if (stream == null) {
                    if (info != null || space.exists(path)) throw IOException("cannot read existing state")
                    continue
                }
                val data = stream.use { it.readBytes() }
                if (info != null && info.size > 0 && info.size != data.size.toLong())
                    throw IOException("incomplete state")
                return data
            }
            return null
        } catch (e: SecurityException) {
            throw IOException("state access denied", e)
        }
    }
}
