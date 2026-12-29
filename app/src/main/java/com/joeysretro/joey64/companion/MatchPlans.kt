package com.joeysretro.joey64.companion

import org.json.JSONObject

/** Keep just one fight's textures in the host. Only the chunk addresses change. */
internal class MatchPlans(val source: JSONObject, initial: PagePlan) {
    private val fields = source.getJSONArray("matchFields")
    private val first = initial.names.indexOf(fields.getString(0))
    private val second = initial.names.indexOf(fields.getString(1))
    private val plans = mutableMapOf<Pair<Int,Int>, PagePlan>()
    private var current = initial

    init {
        require(first >= 0 && second >= 0)
        val original = source.getJSONObject("matchArt").getJSONArray(source.getString("artSha256"))
        plans[original.getInt(0) to original.getInt(1)] = initial
        val alternatives = source.getJSONArray("matchChunkOffsets")
        for (i in 0 until alternatives.length()) {
            val offsets = alternatives.getJSONArray(i)
            val spec = JSONObject(source.toString())
            val chunks = spec.getJSONArray("chunks")
            require(offsets.length() == chunks.length() + 2)
            for (j in 0 until chunks.length()) {
                chunks.getJSONArray(j).put(0, offsets.getInt(j + 2))
            }
            val plan = PagePlan.of(spec)
            require(plan.names == initial.names)
            plans[offsets.getInt(0) to offsets.getInt(1)] = plan
        }
    }

    fun ready(values: IntArray, install: (IntArray) -> Boolean): Boolean {
        val next = plans[values[first] to values[second]] ?: return false
        if (next === current) return true
        if (install(next.rows)) current = next
        return false // Wait for a fresh snapshot of the selected pair.
    }
}
