package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject

/** Select the same positional arguments for validation and drawing. Never
 * mutate a profile when changing course or switching the number of players. */
internal object PageRows {
    const val PAUSED = "@paused"
    const val TITLE = "@title"
    /** Which of the profile's "moments" the reading is in, counted from 1. */
    const val MOMENT = "@moment"

    /** The profile's moment that [values] match in full, counted from 1, or 0. One marked "hint" tells what the game
     * hasn't yet, and only counts with [hints]. */
    fun moment(spec: JSONObject, values: Map<String, Int>, hints: Boolean): Int {
        val moments = spec.optJSONArray("moments") ?: return 0
        return (0 until moments.length()).firstOrNull { i ->
            val moment = moments.getJSONObject(i)
            (hints || !moment.optBoolean("hint")) && matches(moment, values, "when")
        }?.plus(1) ?: 0
    }

    /** The profile's part for the moment in [values], which has its own page, pictures and sums. */
    fun moment(spec: JSONObject, values: Map<String, Int>): JSONObject? =
        values[MOMENT]?.let { spec.getJSONArray("moments").getJSONObject(it - 1) }

    /** Compare complete, validated readings. Only a single fixed widget may
     * ignore changes to fields it never displays, or the fraction of a second
     * that its timer discards. Pause, title and artwork changes are separate. */
    fun sameDisplay(spec: JSONObject, old: Map<String,Int>?, next: Map<String,Int>?): Boolean {
        if (old == next) return true
        if (old == null || next == null || old.size != next.size) return false
        val page = spec.optJSONArray("page") ?: return false
        if (page.length() != 1 || spec.has("variants") || spec.has("placeWhen") || spec.has("moments")) return false
        val widget = page.getJSONArray(0)
        if (widget.length() != 4) return false
        val skip = when (widget.getString(0)) {
            "fieldOrders" -> "active"
            "furry" -> {
                val a = old["clock"] ?: return false
                val b = next["clock"] ?: return false
                if (Float.fromBits(a).toInt() != Float.fromBits(b).toInt()) return false
                "clock"
            }
            else -> return false
        }
        return next.all { (key,value) -> key == skip || old[key] == value }
    }

    // Names and standings come from the same frame, including after a rewind.
    // The profile supplies up to three aligned words per null-terminated name.
    fun liveWord(values: Map<String, Int>, key: String): String? {
        val name = StringBuilder()
        for (i in 0..4) {
            val word = values["${key}_$i"] ?: return null
            for (shift in 24 downTo 0 step 8) {
                val code = word ushr shift and 255
                if (code == 0) return name.toString().trimEnd().takeIf { it.isNotEmpty() }
                // A letter with an accent, as in Latin-1, needs a picture of its own like any other.
                if (code !in 32..126 && code !in 161..255) return null
                name.append(code.toChar().uppercaseChar())
            }
        }
        return null
    }

    fun paused(spec:JSONObject,values:Map<String,Int>) = matches(spec, values, "pauseWhen")
    fun held(spec:JSONObject,values:Map<String,Int>) = matches(spec, values, "holdWhen")
    fun title(spec:JSONObject,values:Map<String,Int>) = matches(spec, values, "titleWhen")
    private fun matches(spec:JSONObject,values:Map<String,Int>,key:String):Boolean {
        val tests=spec.optJSONArray(key) ?: return false
        fun match(test: JSONArray): Boolean {
            val value=values[test.getString(0)] ?: return false
            test.optJSONObject(1)?.let { rule ->
                if (rule.has("mask")) return (value and rule.getInt("mask")) == rule.getInt("equals")
                return value in rule.getInt("min")..rule.getInt("max")
            }
            return (1 until test.length()).any { test.getInt(it)==value }
        }
        return (0 until tests.length()).any { i ->
            val group = tests.optJSONObject(i)?.getJSONArray("all")
            if (group == null) match(tests.getJSONArray(i))
            else group.length() > 0 && (0 until group.length()).all { match(group.getJSONArray(it)) }
        }
    }

    fun hasPlace(spec:JSONObject,values:Map<String,Int>):Boolean {
        val tests=spec.optJSONArray("placeWhen") ?: return true
        return (0 until tests.length()).all { i ->
            val test=tests.getJSONArray(i)
            val key=test.getString(0)
            val raw=values[key] ?: return@all false
            val field=spec.optJSONObject("fields")?.optJSONArray(key)
            val n=if (field!=null && field.optString(field.length()-1)=="float")
                Float.fromBits(raw).toDouble() else raw.toDouble()
            if (test.optJSONArray(1)!=null) {
                val ids=test.getJSONArray(1)
                (0 until ids.length()).any { ids.getDouble(it)==n }
            } else n in test.getDouble(1)..test.getDouble(2)
        }
    }
    fun active(row: JSONArray, values: Map<String, Int>): JSONArray? {
        val last = row.length() - 1
        val condition = row.optJSONObject(last) ?: return row
        if (!condition.has("when")) return row
        val value = values.getValue(condition.getString("when"))
        val allowed = condition.getJSONArray("in")
        if ((0 until allowed.length()).none { allowed.getInt(it) == value }) return null
        // A trailing argument can mean a tint, alternate icon or starting rank.
        return JSONArray().apply { for (i in 0 until last) put(row.get(i)) }
    }

    fun select(spec: JSONObject, values: Map<String, Int>): JSONArray {
        if ("briefing" in values && spec.has("watchTable")) return GadgetWatch.rows(spec, values)
        val moment = moment(spec, values)
        val known = moment == null && hasPlace(spec,values)
        val common = moment?.getJSONArray("page") ?: spec.getJSONArray(if (known) "page" else "fallback")
        val extra = if (!known) null else spec.optJSONObject("variants")?.let { variants ->
            val key = values.getValue(variants.getString("field")).toString()
            val rows = variants.getJSONObject("rows")
            if (rows.has(key)) rows.getJSONArray(key) else null
        }
        var result: JSONArray? = null
        for (i in 0 until common.length()) {
            val row = common.getJSONArray(i)
            val chosen = active(row, values)
            if (chosen !== row && result == null) {
                result = JSONArray()
                for (j in 0 until i) result.put(common.getJSONArray(j))
            }
            if (chosen != null) result?.put(chosen)
        }
        if (extra == null) return result ?: common
        val layout = result ?: JSONArray().apply {
            for (i in 0 until common.length()) put(common.getJSONArray(i))
        }
        for (i in 0 until extra.length()) active(extra.getJSONArray(i), values)?.let { layout.put(it) }
        return layout
    }
}

/** A missing reading never evicts a scene. Only a change of timeline starts a
 * bounded black interval, so the previous save cannot show through the new one. */
internal class PageHold {
    private var moment: Int? = null
    private var until: Long? = null
    private var waiting = false
    val dark get() = until != null

    fun jumped(now: Int, loading: Boolean, time: Long): Boolean {
        val old = moment
        moment = now
        val requested = loading && !waiting
        waiting = loading
        if (!requested && (old == now || (old == null && now == 0))) return false
        until = time + 3000L
        return true
    }

    // A fallback has counters but no valid place yet. Give the map the same
    // chance to arrive as the first reading, then allow a genuine fallback.
    fun waitForScene(row: Map<String, Int>?, placed: Boolean, loading: Boolean, time: Long): Boolean {
        val deadline = until ?: return false
        val ready = !loading && (row?.get(PageRows.TITLE) == 1 || (!retain(row) && placed))
        if (!ready && time < deadline) return true
        until = null
        return false
    }

    companion object {
        fun dim(values: Map<String, Int>?) = values?.get(PageRows.PAUSED) == 1
        fun retain(values: Map<String, Int>?) = values == null || dim(values)
    }
}
