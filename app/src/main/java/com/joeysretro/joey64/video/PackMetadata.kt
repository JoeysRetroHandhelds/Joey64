package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
import org.json.JSONObject
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import com.joeysretro.joey64.launcher.storage.raw

/** Never rebuild a whole folder's metadata from one pack when the original cannot be read. */
internal fun updatePackMetadata(space: FileSpace, file: String, change: (JSONObject) -> Unit): Boolean {
    val path = listOf(DataKind.Textures.dir, file)
    fun read(): ByteArray? {
        val bytes = space.openRead(path)?.use { it.readBytes() } ?: return null
        // Even two identical reads can both stop after a valid JSON prefix.
        val expected = space.entry(path)?.size ?: 0L
        if (expected > 0L && expected != bytes.size.toLong()) throw java.io.IOException("Incomplete texture metadata")
        return bytes
    }
    return try {
        val before = read()
        if (before == null) {
            // A missing final name during an interrupted swap is not a new folder.
            if (space.exists(path) || space.exists(listOf(DataKind.Textures.dir, file + FileCopy.OLD_SUFFIX)) ||
                space.exists(listOf(DataKind.Textures.dir, file + FileCopy.PART_SUFFIX))) return false
        }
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
        val after = (space.raw() as? TreeSpace).let { if (it != null) it.listOrNull(dir) ?: return false else space.list(dir) }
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
    if (matches.isEmpty() && files.any { it.name == sidecar + FileCopy.OLD_SUFFIX || it.name == sidecar + FileCopy.PART_SUFFIX }) return null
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

/** A crash after publishing the HTS but before updating the index leaves the
 * playable private conversion under its original ID. Let the converter verify
 * bytes and finish the handoff. Do not mint another ID on a launcher scan. */
internal fun pendingKeptNames(cached: List<TexPack>, files: List<SpaceEntry>,
                              converted: (TexPack) -> java.io.File?): Set<String> {
    if (files.isEmpty()) return emptySet()
    val held = mutableSetOf<String>()
    for (pack in cached) {
        if (!pack.converts || pack.kept != null) continue
        val size = converted(pack)?.takeIf(TexPacks::htsWhole)?.length() ?: continue
        val base = com.joeysretro.joey64.controls.ControlsStore.safe(pack.packName) + "_HIRESTEXTURES"
        val target = Regex(Regex.escape(base) + """(?: \((?:[2-9]|[1-9][0-9]+)\))?\.hts""")
        for (entry in files) {
            if (!entry.isDir && (entry.size <= 0 || entry.size == size) && target.matches(entry.name)) held += entry.name
        }
    }
    return held
}
