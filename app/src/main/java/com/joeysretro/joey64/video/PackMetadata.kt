package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import org.json.JSONObject

/** Never rebuild a whole folder's metadata from one pack when the original cannot be read. */
internal fun updatePackMetadata(space: FileSpace, file: String, change: (JSONObject) -> Unit): Boolean {
    val path = listOf(DataKind.Textures.dir, file)
    fun read() = space.openRead(path)?.use { it.readBytes() }
    return try {
        val before = read()
        if (before == null && space.exists(path)) return false
        val entries = if (before == null) JSONObject() else JSONObject(before.decodeToString(throwOnInvalidSequence = true))
        val unchanged = entries.toString()
        change(entries)
        if (unchanged == entries.toString()) return true
        entries.toString(1).byteInputStream().use { input ->
            if (before == null) FileCopy.createChecked(input, space, path)
            else FileCopy.writeChecked(input, space, path) {
                try { before.contentEquals(read()) } catch (e: Exception) { false }
            }
        }
    } catch (e: Exception) { false }
}

internal fun removeKeptPack(space: FileSpace, name: String, file: String): Boolean {
    if (name.isBlank() || '/' in name || !name.endsWith(".hts", ignoreCase = true)) return false
    val dir = listOf(DataKind.Textures.dir)
    val path = dir + name
    return try {
        if (!space.delete(path)) return false
        // A provider can acknowledge a deletion while leaving the document behind.
        val after = if (space is TreeSpace) space.listOrNull(dir) ?: return false else space.list(dir)
        if (after.any { it.name == name } || space.exists(path)) return false
        updatePackMetadata(space, file) { it.remove(name) }
    } catch (e: Exception) { false }
}
