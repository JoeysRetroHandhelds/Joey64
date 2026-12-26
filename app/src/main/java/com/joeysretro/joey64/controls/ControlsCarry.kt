package com.joeysretro.joey64.controls

import org.json.JSONArray
import org.json.JSONObject

/**
 * Controls carried by Back up Joey64 or the data folder's settings copy onto another device model (settings audit
 * 2026-12-10, C4): built-in controls' setups stay with their device. A player slot where either this device or the
 * copy has the built-in pad keeps this device's setup; the other slots (outside controllers, by descriptor, and None)
 * take the copy's. The same model takes everything, as before. Pure JSON, so it's tested without a device.
 */
object ControlsCarry {
    private fun builtIn(p: JSONObject?) = p?.optJSONObject("device")?.optString("kind") == "builtin"
    private fun players(o: JSONObject?) = o?.optJSONArray("players")

    /** The slots that keep this device's setup: [local] (this device's all.json, null = none yet: the defaults) or [incoming] on the built-in pad. */
    fun keptSlots(local: JSONObject?, incoming: JSONObject): Set<Int> {
        val l = players(local ?: ControlsSet.defaults().toJson()); val i = players(incoming)
        return (0 until 4).filter { s -> builtIn(l?.optJSONObject(s)) || builtIn(i?.optJSONObject(s)) }.toSet()
    }

    /** all.json: the copy's, with [kept] slots this device's. */
    fun mergeAll(local: JSONObject?, incoming: JSONObject, kept: Set<Int>): JSONObject {
        val l = players(local ?: ControlsSet.defaults().toJson())
        val i = players(incoming)
        val out = JSONObject(incoming.toString())
        out.put("players", JSONArray().apply {
            for (s in 0 until 4) put(if (s in kept) l?.optJSONObject(s) ?: JSONObject() else i?.optJSONObject(s) ?: JSONObject())
        })
        return out
    }

    /**
     * A game's own controls: the copy's, with [kept] slots this device's own rows ([localGame], or none: the slot follows
     * Global, [mergedAll]'s player). Each slot keeps its source format for the `own` list.
     */
    fun mergeGame(localGame: JSONObject?, incoming: JSONObject, mergedAll: JSONObject, kept: Set<Int>): JSONObject {
        if (kept.isEmpty()) return incoming
        val lg = players(localGame); val i = players(incoming); val a = players(mergedAll)
        val out = JSONObject(incoming.toString())
        out.put("players", JSONArray().apply {
            for (s in 0 until 4) put(when {
                s !in kept -> i?.optJSONObject(s) ?: JSONObject()
                else -> lg?.optJSONObject(s) ?: a?.optJSONObject(s) ?: JSONObject()
            })
        })
        val inOwn = incoming.optJSONArray("own")
        val lOwn = localGame?.optJSONArray("own")
        if (inOwn != null || lOwn != null) {
            // ControlsStore.resolve infers a legacy slot's overrides when its list is absent.
            // An empty array means the slot explicitly follows Global for every row.
            out.put("own", JSONArray().apply {
                for (s in 0 until 4) put(when {
                    s !in kept -> inOwn?.optJSONArray(s) ?: JSONObject.NULL
                    lg?.optJSONObject(s) == null -> JSONArray()
                    else -> lOwn?.optJSONArray(s) ?: JSONObject.NULL
                })
            })
        }
        return out
    }

    /** seen.txt brought onto another model: this device's and the copy's, together. */
    fun mergeSeen(local: List<String>, incoming: List<String>): List<String> = (local + incoming).filter { it.isNotBlank() }.distinct()

    /**
     * One install's controls files, [files]: the controllers a handheld passed on, saved under the descriptor they all
     * share, get their names as ids ([PadIds.moves]). Which of the files changed.
     */
    fun byName(files: List<JSONObject>): List<Int> {
        /** Each controller in a file: where its id is, the key and the name. */
        fun pads(o: JSONObject): List<Triple<JSONObject, String, String>> {
            fun each(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            return each("players").mapNotNull { p -> p.optJSONObject("device")?.takeIf { it.optString("kind") == "pad" }?.let { Triple(it, "descriptor", it.optString("name")) } } +
                each("pads").map { Triple(it, "id", it.optString("name")) }
        }
        val moves = PadIds.moves(files.map { o -> pads(o).map { (at, key, name) -> at.optString(key) to name } })
        if (moves.isEmpty()) return emptyList()
        return files.indices.filter { i ->
            var changed = false
            for ((at, key, name) in pads(files[i])) moves[at.optString(key) to name]?.let { at.put(key, it); changed = true }
            changed
        }
    }

    /** pads.json brought onto another model: the copy's controllers over this device's, the built-in controls this device's own. */
    fun mergePads(local: JSONObject?, incoming: JSONObject): JSONObject {
        fun list(o: JSONObject?) = o?.optJSONArray("pads")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        val out = LinkedHashMap<String, JSONObject>()
        fun PadIds.Moving.of(p: JSONObject) = current(p.optString("id"), p.optString("name"))
        val here = PadIds.Moving(); val there = PadIds.Moving()
        for (p in list(local)) here.of(p).let { out[it] = JSONObject(p.toString()).put("id", it) }
        for (p in list(incoming)) {
            val id = there.of(p)
            if (id.isEmpty() || id == ControlsStore.BUILT_IN) continue
            val names = out.mapValues { it.value.optString("name") }
            val name = p.optString("name").ifEmpty { names[id].orEmpty() }
            val apart = out[id]?.optBoolean("apart") == true
            out[id] = JSONObject(p.toString()).put("id", id).put("name", if (name.isEmpty()) "" else PadIds.name(id, name, names))
            // Two controllers here are two, whatever the copy knows of them ([ControlsStore.keepApart]).
            if (apart) out.getValue(id).put("apart", true)
        }
        return JSONObject(incoming.toString()).put("pads", JSONArray().apply { out.values.forEach { put(it) } })
    }

    /** Whether a copy made on [from] is from another model than [here]. An older copy without a model counts as the same, as before. */
    fun otherModel(from: String?, here: String): Boolean = !from.isNullOrEmpty() && from != here
}
