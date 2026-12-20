package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import org.json.JSONObject
import java.io.File

/** Confirm the final provider name before dropping the private conversion. */
internal fun keptPackMatches(local: File, expected: Long, space: FileSpace, name: String): Boolean = try {
    expected > 0 && local.isFile && local.length() == expected &&
        FileCopy.sameContent(DirSpace(requireNotNull(local.parentFile)), listOf(local.name),
            space, listOf(DataKind.Textures.dir, name))
} catch (e: Exception) { false }

/** Leave the playable conversion alone until the provider and local index agree. */
internal fun recordKeptPack(pack: TexPack, name: String, size: Long, destination: FileSpace, sidecar: String,
                            read: () -> List<TexPack>?, write: (List<TexPack>) -> Unit): Boolean {
    if (read()?.singleOrNull { it.id == pack.id } != pack) return false
    val metadata = JSONObject().put("shown", pack.shown).put("packName", pack.packName)
        .put("addedFrom", pack.source).put("addedAt", pack.addedAt)
    if (!updatePackMetadata(destination, sidecar) { it.put(name, metadata) }) return false
    val path = listOf(DataKind.Textures.dir, sidecar)
    val stored = try {
        destination.openRead(path)?.use { JSONObject(it.readBytes().decodeToString(throwOnInvalidSequence = true)) }
            ?.optJSONObject(name) ?: return false
    } catch (_: Exception) { return false }
    if (metadata.keys().asSequence().any { metadata.get(it).toString() != stored.opt(it)?.toString() }) return false
    val list = read() ?: return false
    if (list.singleOrNull { it.id == pack.id } != pack) return false
    val kept = pack.copy(kept = name, size = size)
    write(list.map { if (it.id == pack.id) kept else it })
    return read()?.singleOrNull { it.id == pack.id } == kept
}
