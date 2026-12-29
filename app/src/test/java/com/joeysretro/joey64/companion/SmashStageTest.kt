package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SmashStageTest {
    private val spec = JSONObject(File("src/main/assets/companion/NALE.json").readText())
    private fun read(vararg changes: Pair<String,Int>): Map<String,Int>? {
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val v = names.associateWith { fields.getJSONArray(it).getInt(2) } + mapOf(
            "phase" to 1,"scene" to 53,"rule" to 5,"battle" to 2,"humans" to 1,
            "type0" to 0,"type1" to 2,"type2" to 2,"type3" to 2,"minutes" to 100,
            "stage" to 23,"id0" to 6,"targetCount" to 9,"targetTicks" to 230
        ) + changes
        return PageRules.values(spec,names,names.map { v.getValue(it) }.toIntArray(),emptySet())
    }
    private fun widgets(row:Map<String,Int>): List<String> {
        val rows = PageRows.select(spec,row)
        return (0 until rows.length()).map { rows.getJSONArray(it).getString(0) }
    }

    @Test fun onlyTargetPracticeUsesTheBonusClock() {
        assertEquals(listOf("smashTargets"),widgets(read()!!))
        assertEquals(listOf("smashTargets"),widgets(read("id0" to 0,"stage" to 17)!!))
        assertEquals(listOf("smashStage"),widgets(read("stage" to 29)!!))
        val match = read("scene" to 22,"battle" to 1,"rule" to 1,"minutes" to 3,
            "stage" to 0,"targetCount" to 255,"targetTicks" to -1)!!
        assertEquals(listOf("smashStage","text"),widgets(match))
        assertEquals(PageRules.HELD,read("phase" to 2))
    }

    @Test fun inconsistentTargetDataStaysHidden() {
        assertNull(read("id0" to 0))
        assertNull(read("targetCount" to 11))
        assertNull(read("targetTicks" to -1))
        assertNotNull(read("targetCount" to 10,"targetTicks" to 0))
        assertNotNull(read("targetCount" to 0))
        assertEquals("00:04:25",SmashStage.targetTime(255))
        assertEquals("01:00:00",SmashStage.targetTime(3600))
    }
}
