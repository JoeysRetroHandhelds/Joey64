package com.joeysretro.joey64.video

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Provider sizes can be unknown. Never treat an empty file as a completed texture. */
internal fun resumePng(target: File, size: Long, hold: () -> Unit, open: () -> InputStream?): Boolean {
    if (size > 0 && target.isFile && target.length() == size) return true
    hold() // Cancellation and pack removal must still propagate to the conversion service.
    return try {
        val parent = requireNotNull(target.parentFile)
        parent.mkdirs()
        val part = File.createTempFile("texture-", ".part", parent)
        try {
            val count = (open() ?: return false).use { input ->
                part.outputStream().use { input.copyTo(it, 1 shl 16) }
            }
            if (count == 0L || (size > 0 && count != size)) return false
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            true
        } finally {
            part.delete()
        }
    } catch (e: Exception) { false }
}
