package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import org.json.JSONObject
import com.joeysretro.joey64.launcher.storage.SpaceEntry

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

/** A missing metadata file permits filename fallback. A failed read must wait for retry. */
internal fun adoptNewKept(space: FileSpace, files: List<SpaceEntry>, hts: List<SpaceEntry>,
                          have: Set<String>, sidecar: String): List<TexPack>? {
    if (hts.none { it.name !in have }) return emptyList()
    val matches = files.filter { it.name == sidecar }
    if (matches.size > 1 || matches.firstOrNull()?.isDir == true) return null
    val path = listOf(DataKind.Textures.dir, sidecar)
    val side = try {
        val bytes = space.openRead(path)?.use { it.readBytes() }
        if (bytes == null) {
            if (matches.isNotEmpty() || space.exists(path)) return null
            null
        } else {
            val expected = matches.firstOrNull()?.size ?: 0
            if (expected > 0 && bytes.size.toLong() != expected) return null
            JSONObject(bytes.decodeToString(throwOnInvalidSequence = true))
        }
    } catch (e: Exception) { return null }
    return TexPacks.newKept(hts, have, side)
}
