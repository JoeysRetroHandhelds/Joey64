package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject

/** Select the same positional arguments for validation and drawing. Never
 * mutate a profile when changing course or switching the number of players. */
internal object PageRows {
    const val PAUSED = "@paused"
    const val TITLE = "@title"

    fun paused(spec:JSONObject,values:Map<String,Int>) = matches(spec, values, "pauseWhen")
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
        val known=hasPlace(spec,values)
        val common = spec.getJSONArray(if (known) "page" else "fallback")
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

/** Whether the page last shown is of a moment the game has left (a state loaded, a reset). */
internal class PagePast {
    private var last: Int? = null
    private var left = false
    private var waited = 0

    fun at(jumps: Int) {
        if (last != null && last != jumps) {
            left = true
            waited = 0
        }
        last = jumps
    }

    /** With a reading of the new moment: true, once, when that is a pause or a film, which would keep the old page. */
    fun over(row: Map<String, Int>?): Boolean {
        if (row == null || !left) return false
        left = false
        return row[PageRows.PAUSED] == 1
    }

    /** Nothing read of the new moment: true, once, when the game stays held for a second (a load closes the menu sooner). */
    fun unread(held: Boolean): Boolean {
        if (!left) return false
        waited = if (held) waited + 1 else 0
        if (waited < 8) return false
        left = false
        return true
    }
}

/** One per panel. A missing sample starts a single grace period. Any
 * positive scene signal cancels it, even if that scene is a long film. */
internal class PageHold {
    private var lostAt: Long? = null

    fun retain(values: Map<String, Int>?, now: Long): Boolean {
        if (values != null) {
            lostAt = null
            return values[PageRows.PAUSED] == 1
        }
        val start = lostAt ?: now.also { lostAt = it }
        return now - start < 3000L
    }
}
