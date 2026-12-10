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
     * Global, [mergedAll]'s player). The `own` list is merged the same way when the copy has one.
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
        incoming.optJSONArray("own")?.let { inOwn ->
            val lOwn = localGame?.optJSONArray("own")
            out.put("own", JSONArray().apply {
                for (s in 0 until 4) put(when {
                    s !in kept -> inOwn.optJSONArray(s) ?: JSONArray()
                    else -> lOwn?.optJSONArray(s) ?: JSONArray()
                })
            })
        }
        return out
    }

    /** seen.txt as carried: the outside controllers only (this device's built-in pads left out). */
    fun outsideSeen(lines: List<String>, builtInDescriptors: Set<String>): List<String> =
        lines.filter { it.isNotBlank() && it !in builtInDescriptors }

    /** seen.txt brought onto another model: this device's and the copy's, together. */
    fun mergeSeen(local: List<String>, incoming: List<String>): List<String> = (local + incoming).filter { it.isNotBlank() }.distinct()

    /** Whether a copy made on [from] is from another model than [here]. An older copy without a model counts as the same, as before. */
    fun otherModel(from: String?, here: String): Boolean = !from.isNullOrEmpty() && from != here
}
