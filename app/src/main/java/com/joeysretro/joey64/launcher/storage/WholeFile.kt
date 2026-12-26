package com.joeysretro.joey64.launcher.storage

import java.io.IOException

/**
 * A small file that another program or device may change too (settings, lists in a data folder), read whole or not at all
 * and written only over what was read. The same rules as for saves ([SaveCheck], [FileCopy]): a read counts when it has
 * the size the storage gives, or, with none, when two full reads agree and [possible] says it can be a whole one; a write
 * goes to a temporary file of its own, takes the name only when it reads back right, and the old file is put back when
 * the new one doesn't.
 */
internal object WholeFile {
    /** A file as it was read: what [replace] and [delete] look for before they touch it. */
    class Was(val bytes: ByteArray, val size: Long, val modified: Long) {
        internal val sum get() = SaveCheck.Sum.of(bytes)
    }

    /**
     * The file at [path], null when there is none. An IOException when it's there and can't be read whole, or is longer than
     * [most]. [possible] is asked only when the storage gives no size: a provider can stop at the same place in every read,
     * so the caller says whether that many bytes can be a whole file.
     */
    fun read(space: FileSpace, path: List<String>, most: Int = 2 shl 20, possible: (Int) -> Boolean = { true }): Was? {
        // A replace cut off between its two renames: the old file goes back under its name first.
        if (space.entry(path) == null && space.exists(path.dropLast(1) + (path.last() + FileCopy.OLD_SUFFIX)))
            FileCopy.settleSwaps(space, path.dropLast(1))
        val entry = space.entry(path)
        if (entry == null) {
            if (space.exists(path)) throw IOException("${path.last()} can't be looked at")
            return null
        }
        if (entry.isDir) throw IOException("${path.last()} is a folder")
        if (entry.size > most) throw IOException("${path.last()} is too long: ${entry.size} bytes")
        val bytes = readOnce(space, path, most)
        if (entry.size > 0 || space is DirSpace) {
            if (bytes.size.toLong() != entry.size) throw IOException("${path.last()}: ${bytes.size} of ${entry.size} bytes read")
        } else {
            val own = try { space.openFd(path, "r")?.use { it.statSize } } catch (_: Exception) { null } ?: -1L
            if (own > 0 && own != bytes.size.toLong() || !possible(bytes.size) || !readOnce(space, path, most).contentEquals(bytes))
                throw IOException("${path.last()} can't be read whole (${bytes.size} bytes)")
        }
        return Was(bytes, bytes.size.toLong(), entry.modified)
    }

    /** Writes [bytes] as a new file. False when a file has the name already (it stays) or it couldn't be written whole. */
    fun create(space: FileSpace, path: List<String>, bytes: ByteArray): Boolean = FileCopy.putBytes(space, path, bytes, null)

    /** [bytes] in place of the file read as [was]. False when it's another one by now, or it couldn't be: the file there stays. */
    fun replace(space: FileSpace, path: List<String>, was: Was, bytes: ByteArray): Boolean = FileCopy.putBytes(space, path, bytes, was.sum)

    /** Removes the file read as [was]. False when it's another one by now, or it couldn't be: it stays. */
    fun delete(space: FileSpace, path: List<String>, was: Was): Boolean = FileCopy.deleteStill(space, path, was.sum)

    private fun readOnce(space: FileSpace, path: List<String>, most: Int): ByteArray {
        val input = space.openRead(path) ?: throw IOException("${path.last()} can't be opened")
        return input.use {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                if (n == 0) throw IOException("stalled file read")
                if (out.size() + n > most) throw IOException("${path.last()} is longer than $most bytes")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }
}
