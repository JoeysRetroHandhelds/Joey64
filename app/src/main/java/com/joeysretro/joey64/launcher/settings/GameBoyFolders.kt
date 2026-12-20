package com.joeysretro.joey64.launcher.settings

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Folder hints only. A settings archive can never give this install permission to read a tree. */
internal object GameBoyFolders {
    private const val KEY = "gb_folders"
    private const val LIMIT = 512
    private fun valid(value: String): Boolean {
        if (value.length !in 1..4096) return false
        val uri = try { URI(value) } catch (_: java.net.URISyntaxException) { return false }
        return uri.scheme == "content" && uri.rawAuthority?.matches(Regex("[a-zA-Z0-9_.-]+")) == true &&
            uri.rawQuery == null && uri.rawFragment == null && uri.rawPath.matches(Regex("/tree/[^/]+")) &&
            uri.path.none { it.isISOControl() }
    }

    fun write(target: JSONObject, trees: Set<String>) {
        target.put(KEY, JSONArray(trees.filter(::valid).sorted().take(LIMIT)))
    }

    fun read(source: JSONObject): Set<String> {
        val a = source.optJSONArray(KEY) ?: return emptySet()
        if (a.length() > LIMIT) return emptySet()
        return (0 until a.length()).mapNotNull { a.opt(it) as? String }.filter(::valid).toSet()
    }

    // Never discard this installation's other choices during import or a cancelled reconnect.
    fun merge(local: Set<String>, restored: Set<String>) =
        local + (restored - local).take((LIMIT - local.size).coerceAtLeast(0))

    fun reconnect(local: Set<String>, previous: String?, selected: String, readable: Boolean): Set<String> =
        if (!readable) local else (if (previous == null) local else local - previous) + selected
}
