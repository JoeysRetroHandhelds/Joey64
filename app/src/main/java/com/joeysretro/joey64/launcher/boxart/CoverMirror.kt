package com.joeysretro.joey64.launcher.boxart

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolder
import com.joeysretro.joey64.launcher.storage.DataFolderRules
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.DataKind
import java.io.File
import java.io.IOException

/**
 * Covers kept in the data folder too (Joey 2026-12-07, a reinstall onto the same Joey64 folder downloaded every cover
 * again: "Yes, keep it there"). Joey64 still shows them from `files/boxart/` (fast, plain files); a picked data folder
 * holds a copy, `boxart/<md5>.jpg` for downloaded covers and `boxart/custom/<md5>.jpg` for pictures the user chose, so
 * a new install, or another device on the same folder, takes them from there instead of ScreenScraper. Nothing to do
 * while the data folder is Joey64's own storage (the copy would be the same files). Room covers stay internal only.
 */
internal class CoverMirror(context: Context, private val local: File) {
    private val folder: DataFolder = DataFolders.current(context)
    val on: Boolean get() = !folder.isInternal

    private var listed: Set<String>? = null
    private var listedCustom: Set<String>? = null

    private fun names(custom: Boolean): Set<String> {
        val dir = if (custom) listOf(DIR, CUSTOM) else listOf(DIR)
        val cached = if (custom) listedCustom else listed
        if (cached != null) return cached
        val got = runCatching { folder.space.list(dir).filter { !it.isDir && it.name.endsWith(".jpg") }.map { it.name }.toSet() }
            .getOrElse { JLog.w(TAG, "covers in the data folder: can't list ($it)"); emptySet() }
        if (custom) listedCustom = got else listed = got
        return got
    }

    /** The data folder has [md5]'s cover (a chosen picture when [custom]). */
    fun has(md5: String, custom: Boolean) = on && "$md5.jpg" in names(custom)

    /** The data folder's copy of [md5]'s cover, for [BoxArt.keep]; null when it isn't there or can't be read. */
    fun read(md5: String, custom: Boolean): ByteArray? {
        if (!has(md5, custom)) return null
        val path = if (custom) listOf(DIR, CUSTOM, "$md5.jpg") else listOf(DIR, "$md5.jpg")
        return try { folder.space.openRead(path)?.use { it.readBytes() } } catch (e: IOException) {
            JLog.w(TAG, "cover $md5 in the data folder: can't read ($e)"); null
        }
    }

    /** Copies [file] (a kept cover) into the data folder, over the copy there. */
    fun put(file: File, custom: Boolean): Boolean {
        if (!on || !file.isFile) return false
        val dir = if (custom) listOf(DIR, CUSTOM) else listOf(DIR)
        val part = dir + (file.name + ".part")
        try {
            DataFolderRules.hideFromGallery(folder.space, listOf(DataKind.BoxArt))
            folder.space.openWrite(part).use { out -> file.inputStream().use { it.copyTo(out) } }
            folder.space.delete(dir + file.name)
            if (!folder.space.rename(part, file.name)) throw IOException("can't rename ${file.name}.part")
            if (custom) listedCustom = listedCustom?.plus(file.name) else listed = listed?.plus(file.name)
            return true
        } catch (e: Exception) {
            runCatching { folder.space.delete(part) }
            JLog.w(TAG, "cover ${file.name}: not copied to the data folder ($e)")
            return false
        }
    }

    /** Removes [md5]'s copy from the data folder (a chosen picture when [custom]). */
    fun drop(md5: String, custom: Boolean) {
        if (!on) return
        val path = if (custom) listOf(DIR, CUSTOM, "$md5.jpg") else listOf(DIR, "$md5.jpg")
        runCatching { folder.space.delete(path) }.onFailure { JLog.w(TAG, "cover $md5: not removed from the data folder ($it)") }
        if (custom) listedCustom = listedCustom?.minus("$md5.jpg") else listed = listed?.minus("$md5.jpg")
    }

    /** Copies every kept cover the data folder doesn't have yet into it. Returns how many. */
    fun fill(): Int {
        if (!on) return 0
        var n = 0
        for (custom in listOf(false, true)) {
            val dir = if (custom) File(local, CUSTOM) else local
            val there = names(custom)
            dir.listFiles { f -> f.isFile && f.name.endsWith(".jpg") }?.forEach { f ->
                if (f.name !in there && put(f, custom)) n++
            }
        }
        if (n > 0) JLog.i(TAG, "covers: $n copied to the data folder")
        return n
    }

    companion object {
        private const val DIR = "boxart"
        private const val CUSTOM = "custom"
        private const val TAG = "Joey64BoxArt"
    }
}
