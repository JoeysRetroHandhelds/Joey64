package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace

/** Under the game's view lock. Keep the outgoing tail until the new Auto reads back intact.
 * A refused rollback leaves the old bytes in place for recovery, never overwritten on retry. */
internal class AutoInstall(private val space: FileSpace, private val game: String) {
    private fun path(name: String) = listOf(DataKind.States.dir, name)
    private fun name(n: Int) = StateSlots.fileName(game, StateSlots.auto(n))
    private fun picture(n: Int) = StateSlots.thumbnailName(game, StateSlots.auto(n))

    private fun matches(name: String, bytes: ByteArray): Boolean {
        val input = space.openRead(path(name)) ?: return false
        input.use {
            val buffer = ByteArray(65536)
            var pos = 0
            while (pos < bytes.size) {
                val n = it.read(buffer, 0, minOf(buffer.size, bytes.size - pos))
                if (n <= 0) return false
                for (i in 0 until n) if (bytes[pos+i] != buffer[i]) return false
                pos += n
            }
            return it.read() == -1
        }
    }

    fun install(keep: Int, expected: ByteArray): Boolean {
        require(keep in 1..StateSlots.AUTO_MAX)
        val undo = mutableListOf<Pair<String,String>>()
        val retired = mutableListOf<String>()
        var published = false
        fun move(a: String, b: String) {
            check(!space.exists(path(b)))
            check(space.rename(path(a), b))
            undo.add(a to b)
        }
        try {
            val incoming = name(1) + ".new"
            if (expected.isEmpty() || !matches(incoming, expected)) return false
            for (n in keep downTo 1) {
                for ((a,b) in listOf(name(n) to name(n+1), picture(n) to picture(n+1))) {
                    if (!space.exists(path(a))) continue
                    if (n == keep) {
                        val parked = "$a.old"
                        move(a, parked)
                        retired.add(parked)
                    } else move(a, b)
                }
            }
            move(incoming, name(1))
            if (!matches(name(1), expected)) return false
            published = true
            // A picture is optional. A provider refusing cleanup cannot invalidate the state.
            runCatching {
                val thumb = picture(1)
                if (space.exists(path("$thumb.new"))) space.rename(path("$thumb.new"), thumb)
            }
            for (a in retired) runCatching { space.delete(path(a)) }
            for (n in keep+1..StateSlots.AUTO_MAX) {
                runCatching { space.delete(path(name(n))) }
                runCatching { space.delete(path(picture(n))) }
            }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            if (!published) for ((a,b) in undo.asReversed()) runCatching {
                if (!space.exists(path(a))) space.rename(path(b), a)
            }
        }
    }
}
