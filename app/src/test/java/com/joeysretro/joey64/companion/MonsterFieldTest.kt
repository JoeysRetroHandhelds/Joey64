package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MonsterFieldTest {
    @Test fun weeklyPlanKeepsEmptyDaysAndRejectsUnknownFoods() {
        val spec = JSONObject(File("src/debug/assets/companion/NOMJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("monsterField",plan.title?.scene)
        val meals = intArrayOf(1,46,1,0,46,0,0)
        fun read() = PageRules.values(spec,plan.names,plan.names.map {
            when (it) {
                "menuArt" -> 0xf411f3cf.toInt()
                "heading" -> 65793
                "@resident" -> 0
                else -> meals[it.removePrefix("meal").toInt()]
            }
        }.toIntArray(),emptySet())
        assertEquals(0,read()!!["meal3"])
        for (i in meals.indices) meals[i]=if (i%2==0) 1 else 46
        for (i in meals.indices) assertEquals(meals[i],read()!!["meal$i"])
        meals[2]=45
        assertNull(read())
    }
}
