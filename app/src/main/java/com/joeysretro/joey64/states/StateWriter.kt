package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.IOException
import com.joeysretro.joey64.launcher.storage.DirSpace

internal object StateWriter {
    private fun path(name: String) = listOf(DataKind.States.dir, name)

    fun write(space: FileSpace, name: String, bytes: ByteArray) {
        val part = "$name.part"
        val old = "$name.old"
        var published = false
        try {
            space.openWrite(path(part)).use { it.write(bytes) }
            // A local file is renamed on the same filesystem. A document
            // provider may copy on rename, so verify the final name as well.
            verify(space, part, bytes)
            if (space.exists(path(name))) {
                if (space.exists(path(old)) && !space.delete(path(old))) throw IOException("cannot clear stale state")
                if (!space.rename(path(name), old)) throw IOException("cannot set state aside")
            }
            // If there was no current name, .old may be all that survived
            // an interrupted write. Keep it until this retry succeeds.
            if (!space.rename(path(part), name)) throw IOException("cannot publish state")
            published = true
            if (space !is DirSpace) verify(space, name, bytes)
        } catch (e: Exception) {
            if (published) runCatching { space.rename(path(name), part) }
            runCatching {
                if (!space.exists(path(name)) && space.exists(path(old))) space.rename(path(old), name)
            }
            runCatching { space.delete(path(part)) }
            throw IOException("cannot save $name", e)
        }
        runCatching { space.delete(path(old)) }
    }

    private fun verify(space: FileSpace, name: String, bytes: ByteArray) {
        if (space is DirSpace) {
            if (java.io.File(java.io.File(space.root, DataKind.States.dir), name).length() != bytes.size.toLong())
                throw IOException("incomplete state")
            return
        }
        val input = space.openRead(path(name)) ?: throw IOException("state unavailable")
        input.use {
            val buffer = ByteArray(64 * 1024)
            var offset = 0
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                if (read == 0 || read > bytes.size - offset) throw IOException("invalid state length")
                for (i in 0 until read) if (buffer[i] != bytes[offset + i]) throw IOException("state differs")
                offset += read
            }
            if (offset != bytes.size) throw IOException("incomplete state")
        }
    }
}
