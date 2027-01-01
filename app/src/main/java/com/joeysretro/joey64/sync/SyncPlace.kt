package com.joeysretro.joey64.sync

import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import com.joeysretro.joey64.launcher.storage.raw
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The place can't be reached now: no connection. */
internal class PlaceOffline(why: String) : IOException(why)
/** The place answers, but not with what was asked for: half a file, an error, a folder that can't be read. */
internal class PlaceBroken(why: String) : IOException(why)

/** A file as it was read whole: [at] is only for showing. [tag]: the place's own mark of this version, if it has one. */
internal data class Got(val sha: String, val sum: SaveCheck.Sum, val at: Long, val tag: String? = null)

/**
 * Where saves are kept: one small part for each kind of place. Everything that decides is above it ([SaveSync]). Paths are
 * `saves/<file>`, `states/<file>` and `devices/<file>`. Every call throws [PlaceOffline] or [PlaceBroken] rather than guess.
 */
internal interface SyncPlace {
    /** The names in [dir]; empty when it isn't there. */
    fun names(dir: List<String>): List<String>
    /** [path] read whole into [to]; null only when it is known not to be there. */
    fun fetch(path: List<String>, to: File): Got?
    /** [from] (holding [what]) at [path], over [over] and nothing else; null: only where there is none. False: something else is there now. */
    fun put(path: List<String>, from: File, what: Got, over: Got?): Boolean
    /** Removes [path] while it still holds [was]. */
    fun remove(path: List<String>, was: Got): Boolean
}

/** A folder: the data folder itself, or one another program keeps the same on two devices. [alive]: whether it can be read at all. */
internal class FolderPlace(private val space: FileSpace, private val alive: () -> Boolean) : SyncPlace {
    override fun names(dir: List<String>): List<String> = list(dir).map { it.name }

    private fun list(dir: List<String>): List<com.joeysretro.joey64.launcher.storage.SpaceEntry> {
        space.invalidateListing(dir)
        val all = try { space.listKnown(dir) } catch (e: Exception) { null } ?: throw PlaceBroken("can't list ${dir.joinToString("/")}")
        // A folder that went away can look like an empty one.
        if (all.isEmpty() && !alive() || space.unlisted(dir)) throw PlaceBroken("can't list ${dir.joinToString("/")}")
        return all.filter { !it.isDir }
    }

    override fun fetch(path: List<String>, to: File): Got? {
        val dir = path.dropLast(1); val name = path.last()
        fun there() = list(dir).map { it.name }
        // A replace that was cut off: its old file goes back under its name first.
        if (there().any { it == name + FileCopy.OLD_SUFFIX }) try { FileCopy.settleSwaps(space.raw(), dir) } catch (e: Exception) { throw PlaceBroken("$name: $e") }
        val same = there().count { it == name }
        if (same > 1) throw PlaceBroken("two files are named $name")
        if (same == 0) {
            if (space.exists(path) || there().any { it == name + FileCopy.OLD_SUFFIX }) throw PlaceBroken("can't tell whether $name is there")
            return null
        }
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val crc = java.util.zip.CRC32(); var n = 0L
            (space.openRead(path) ?: throw PlaceBroken("can't open $name")).use { i -> to.outputStream().use { o ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val r = i.read(buf)
                    if (r < 0) break
                    if (r == 0) throw PlaceBroken("$name stalled")
                    o.write(buf, 0, r); digest.update(buf, 0, r); crc.update(buf, 0, r); n += r
                    if (n > MOST) throw PlaceBroken("$name is longer than a save can be")
                }
            } }
            val sum = SaveCheck.Sum(n, crc.value)
            if (to.length() != n) throw IOException("no space here")
            if (n == 0L || SaveCheck.judge(space, path, sum) != SaveCheck.Answer.Whole) throw PlaceBroken("$name isn't whole ($n bytes)")
            return Got(hex(digest.digest()), sum, space.entry(path)?.modified ?: 0L)
        } catch (e: PlaceBroken) { throw e } catch (e: Exception) { throw PlaceBroken("$name: $e") }
    }

    override fun put(path: List<String>, from: File, what: Got, over: Got?): Boolean = try {
        FileCopy.putFile(space, path, from, what.sum, over?.sum)
    } catch (e: Exception) { throw PlaceBroken("${path.last()}: $e") }

    override fun remove(path: List<String>, was: Got): Boolean =
        try { FileCopy.deleteStill(space, path, was.sum) } catch (e: Exception) { throw PlaceBroken("${path.last()}: $e") }

    companion object {
        /** No save is longer ([SaveCheck]: a 64DD disk is the longest). */
        const val MOST = 80L shl 20
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    }
}
