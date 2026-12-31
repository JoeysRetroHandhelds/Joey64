package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException

/**
 * Pictures that took long to draw from the player's own cartridge, kept in Android's cache folder so the next play has
 * them at once. [stamp] changes with every install of the app: pictures drawn by another build are dropped, never read.
 * Every failure only means drawing the picture again.
 */
internal class PageCache(root: File, stamp: String, private val cartridge: String) {
    private val current = File(root, "pages/$stamp")

    init {
        File(root, "pages").listFiles()?.filter { it.name != stamp }?.forEach { it.deleteRecursively() }
    }

    fun picture(name: String, draw: () -> Bitmap): Bitmap {
        val file = File(current, "$cartridge/$name.png")
        if (file.isFile) BitmapFactory.decodeFile(file.path)?.let { return it }
        return draw().also { keep(file) { out -> it.compress(Bitmap.CompressFormat.PNG, 100, out) } }
    }

    companion object {
        /** Whole or not at all: a play that ends halfway leaves no half picture. */
        internal fun keep(file: File, write: (java.io.OutputStream) -> Boolean) {
            val part = File(file.path + ".part")
            try {
                file.parentFile?.mkdirs()
                if (!part.outputStream().buffered().use(write) || !part.renameTo(file)) part.delete()
            } catch (_: IOException) { part.delete() }
        }
    }
}

/** What one page's start leaves for later: pictures still to draw, by name, and where drawn ones are kept. */
internal class PageWork(val cache: PageCache) {
    val later = mutableMapOf<String, () -> Bitmap>()
}
