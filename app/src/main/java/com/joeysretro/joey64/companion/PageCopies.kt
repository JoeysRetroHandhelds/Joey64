package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject

/** The code on the cartridge locates a file. Only the digest of the entire normalized
 * cartridge chooses a page. Alternate copies share the drawing and replace checked
 * leaves, so a later edit cannot silently move a correction onto another bank. */
internal object PageCopies {
    private val digest = Regex("[0-9a-f]{64}")

    /** A different game can keep the cartridge code but need a completely different
     * drawing. These profiles are independent and can only name their exact image. */
    fun resolve(base: JSONObject, sum: String, edition: () -> JSONObject?): JSONObject? {
        if (!digest.matches(sum)) return null
        select(base, sum)?.let { return it }
        // Only full-cartridge readers can supply a different set of banks.
        if (base.has("chunks")) return null
        val page = edition() ?: return null
        return page.takeIf { it.optString("sha256") == sum && !it.has("copies") }
    }

    fun select(base: JSONObject, sum: String): JSONObject? {
        if (!digest.matches(sum)) return null
        if (sum == base.getString("sha256")) return base
        val changes = base.optJSONObject("copies")?.optJSONArray(sum) ?: return null
        val selected = JSONObject(base.toString())
        selected.remove("copies")
        // Multiplayer locations have only been checked on the original cartridge.
        selected.remove("versus")
        val seen = mutableSetOf<String>()
        for (i in 0 until changes.length()) {
            val change = changes.getJSONArray(i)
            require(change.length() == 3)
            val path = change.getString(0)
            val keys = path.split('/')
            require(keys.first() !in setOf("copies", "sha256") && seen.add(path))
            var node: Any = selected
            for (key in keys.dropLast(1)) node = child(node, key)
            val key = keys.last()
            val old = child(node, key)
            require((old is String || old is Number) && old == change.get(1)) { "Unexpected original value at $path" }
            val value = change.get(2)
            require((old is Number && value is Number) || (old is String && value is String))
            when (node) {
                is JSONArray -> node.put(key.toInt(), value)
                is JSONObject -> node.put(key, value)
            }
        }
        selected.put("sha256", sum)
        return selected
    }

    private fun child(parent: Any, key: String): Any = when (parent) {
        is JSONObject -> parent.get(key)
        is JSONArray -> parent.get(key.toInt())
        else -> error("Expected a page object or array")
    }
}
