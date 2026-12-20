package com.joeysretro.joey64.launcher.storage

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The launcher owns the data-folder preference. The converter runs in another process
 * where SharedPreferences can be stale. Publish the selected tree under the same file
 * lock that excludes a folder move during the final checked copy and sidecar update.
 * A missing destination keeps the playable conversion in conv/ until the next kick.
 */
internal class TextureDestination private constructor(
    private val root: File, private val handle: RandomAccessFile
) : Closeable {
    fun clear() {
        val file = File(root, NAME)
        check(!file.exists() || file.delete()) { "Cannot invalidate texture destination" }
    }

    fun publish(tree: String?) {
        if (tree == null) return clear()
        if (current(root) == tree) return
        clear()
        val temp = File(root, "$NAME.tmp")
        temp.writeText(tree)
        check(temp.renameTo(File(root, NAME))) { "Cannot publish texture destination" }
    }

    override fun close() {
        try { handle.close() } finally { held.set(false) }
    }

    companion object {
        private const val NAME = "texture-destination"
        // Never close a second descriptor on a file already locked by this process.
        private val held = AtomicBoolean()

        fun current(root: File): String? = try {
            File(root, NAME).readText().takeIf { it.isNotBlank() }
        } catch (_: java.io.IOException) { null }

        fun acquire(root: File): TextureDestination? {
            if (!held.compareAndSet(false, true)) return null
            var file: RandomAccessFile? = null
            var acquired = false
            try {
                file = RandomAccessFile(File(root, "$NAME.lock"), "rw")
                if (file.channel.tryLock() == null) return null
                acquired = true
                return TextureDestination(root, file)
            } catch (_: java.io.IOException) {
                return null
            } finally {
                if (!acquired) try { file?.close() } finally { held.set(false) }
            }
        }
    }
}
