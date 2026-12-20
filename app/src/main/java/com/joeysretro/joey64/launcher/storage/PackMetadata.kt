package com.joeysretro.joey64.launcher.storage

import org.json.JSONObject

/** Both folders have a pack list. Only attach labels to files this move verified. */
internal object PackMetadata {
    val path = listOf(DataKind.Textures.dir, "joey64-packs.json")

    private fun read(space: FileSpace): ByteArray? = space.openRead(path)?.use { input ->
        val expected = space.list(path.dropLast(1)).singleOrNull { !it.isDir && it.name == path.last() }?.size
            ?: return null
        if (expected !in 1L..4L * 1024 * 1024) return null
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val n = input.read(chunk)
            if (n == -1) break
            if (n <= 0 || out.size() + n > 4 * 1024 * 1024) return null
            out.write(chunk, 0, n)
        }
        if (expected == out.size().toLong()) out.toByteArray() else null
    }

    // Preserve unfamiliar or damaged lists as ordinary conflicts. Android JSON can parse
    // a prefix and ignore trailing content. Accept only the app's own serializations.
    private fun parse(bytes: ByteArray): JSONObject? {
        val obj = JSONObject(bytes.toString(Charsets.UTF_8))
        if (!obj.toString(1).toByteArray().contentEquals(bytes) &&
            !obj.toString().toByteArray().contentEquals(bytes)) return null
        return obj
    }

    class Merge(private val source: ByteArray, private val merged: ByteArray) {
        fun unchanged(from: FileSpace, to: FileSpace) = try {
            source.contentEquals(read(from)) && merged.contentEquals(read(to))
        } catch (_: Exception) { false }
    }

    fun combine(from: FileSpace, to: FileSpace, transferred: Set<String>): Merge? {
        try {
            val source = read(from) ?: return null
            val previous = read(to) ?: return null
            val incoming = parse(source) ?: return null
            val target = parse(previous) ?: return null
            if (incoming.length() == 0) return null
            var changed = false
            for (name in incoming.keys()) {
                if (!name.endsWith(".hts", true) || '/' in name || '\\' in name) return null
                val item = incoming.optJSONObject(name) ?: return null
                if (item.optString("packName").isBlank() || item.optString("shown").isBlank()) return null
                if (target.has(name)) {
                    // A previous attempt may have published the merge but failed to remove the source.
                    if (target.optJSONObject(name)?.toString() != item.toString() ||
                        (name !in transferred && from.exists(listOf(path.first(), name))) ||
                        !to.exists(listOf(path.first(), name))) return null
                } else {
                    if (name !in transferred || !to.exists(listOf(path.first(), name))) return null
                    target.put(name, item)
                    changed = true
                }
            }
            val merged = if (changed) target.toString(1).toByteArray() else previous
            if (merged.size > 4 * 1024 * 1024) return null
            if (changed && !FileCopy.writeChecked(merged.inputStream(), to, path) {
                    previous.contentEquals(read(to)) && source.contentEquals(read(from))
                }) return null
            return Merge(source, merged).takeIf { it.unchanged(from, to) }
        } catch (_: Exception) {
            return null
        }
    }
}
