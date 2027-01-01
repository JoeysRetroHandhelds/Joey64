package com.joeysretro.joey64.companion

import org.json.JSONObject

/** Split screen loads a different race program. Probe only the player count and
 * the two starting grid pointers until one of the programs has set up its cars. */
internal class SpeedwayPlans(spec: JSONObject, private val solo: PagePlan) {
    private val split = PagePlan.of(spec.getJSONObject("splitGrid"))
    private fun field(plan: PagePlan, name: String, part: Int = 0) =
        plan.rows[plan.names.indexOf(name) * PagePlan.STRIDE + part]
    val probe = PagePlan(listOf("players", "soloGrid", "splitGrid"),
        listOf(field(solo,"players"), field(solo,"grid"), field(split,"grid")).flatMap { Versus.word(it) }.toIntArray())
    private var current = probe
    val waiting get() = current === probe

    fun change(sample: IntArray?): PagePlan? {
        if (sample != null && sample.size != current.names.size + 2) return null
        val next = when {
            !waiting -> if (sample == null) probe else return null
            sample == null -> return null
            sample[0] == 1 && sample[1] == field(solo,"grid",2) -> solo
            sample[0] == 2 && sample[2] == field(split,"grid",2) -> split
            else -> return null
        }
        current = next
        return next
    }
}
