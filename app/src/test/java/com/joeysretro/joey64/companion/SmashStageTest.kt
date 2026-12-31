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
        assertNull(read("stage" to 29))
        val match = read("scene" to 22,"battle" to 1,"rule" to 1,"minutes" to 3,
            "stage" to 0,"targetCount" to 255,"targetTicks" to -1)!!
        assertEquals(listOf("smashStage","text"),widgets(match))
        assertEquals(PageRules.HELD,read("phase" to 2))
    }

    @Test fun aStockMatchWithAClockShowsBothInEveryRemixVersion() {
        val editions = File("src/main/assets/companion-editions/NALE").listFiles()!!.filter { it.extension == "json" }
        assertTrue(editions.size >= 5)
        for (file in editions) {
            val page = JSONObject(file.readText())
            val fields = page.getJSONObject("fields")
            val names = fields.keys().asSequence().toList()
            fun read(vararg change: Pair<String,Int>): Map<String,Int>? {
                val v = names.associateWith { fields.getJSONArray(it).getInt(2) } + mapOf("phase" to 1,
                    "scene" to 22,"battle" to 1,"rule" to 3,"humans" to 1,"cpus" to 3,"minutes" to 8,
                    "ticks" to 27845,"type0" to 0,"type1" to 1,"type2" to 1,"type3" to 1,"stock0" to 2) + change
                return PageRules.values(page,names,names.map { v.getValue(it) }.toIntArray(),emptySet())
            }
            val rows = PageRows.select(page,read()!!)
            assertEquals(file.name,listOf("smashStage","text"),
                (0 until rows.length()).map { rows.getJSONArray(it).getString(0) })
            assertEquals(3,read()!!.getValue("left0"))
            assertNull(read("rule" to 4))
        }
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

    @Test fun platformPracticeAndCampaignUseTheSameStageAndDifferentClocks() {
        fun board(vararg change: Pair<String,Int>) = read("stage" to 35,"platformCount" to 9,
            "ticks" to 360000,"targetCount" to 128,*change)
        assertEquals(listOf("smashPlatforms"),widgets(board()!!))
        assertEquals(listOf("smashPlatforms"),widgets(board("stage" to 29,"id0" to 0,
            "minutes" to 2,"ticks" to 6812,"targetTicks" to 388)!!))
        assertNotNull(board("stage" to 40,"id0" to 11,"platformCount" to 0))
        assertNull(board("stage" to 41))
        assertNull(board("minutes" to 2))
        assertNull(board("platformCount" to 11))
        assertNull(board("targetTicks" to -1))
        assertNull(board("cpus" to 1))
        assertNull(board("scene" to 22,"battle" to 1,"rule" to 1))
        assertEquals(PageRules.HELD,board("phase" to 2))
    }

    @Test fun raceRequiresTheOnePlayerMatchAndThePlayersOwnModel() {
        val owner = 0x802c7160.toInt()
        fun race(vararg change: Pair<String,Int>) = read("stage" to 15,"scene" to 1,
            "battle" to 5,"rule" to 9,"minutes" to 1,"ticks" to 2833,"targetTicks" to 767,
            "matchPtr" to 0x800a4b18.toInt(),"fighter" to owner,"modelOwner" to owner,"cpus" to 3,"type1" to 1,"type2" to 1,
            "type3" to 1,"raceX" to 3818f.toBits(),"raceY" to 1968f.toBits(),*change)
        assertEquals(listOf("smashRace"),widgets(race()!!))
        assertEquals(listOf("smashStage","text"),widgets(race("stage" to 0)!!))
        assertEquals(PageRules.HELD,race("phase" to 2))
        assertNull(race("scene" to 53,"battle" to 2,"rule" to 5))
        assertNull(race("minutes" to 2))
        assertNull(race("ticks" to 3601))
        assertNull(race("fighter" to 0))
        assertNull(race("modelOwner" to owner+8))
        assertNull(race("raceX" to Float.NaN.toBits()))
        assertNull(race("raceY" to (-8000f).toBits()))
        assertEquals("00:48",SmashStage.raceTime(2833))
        assertEquals("01:00",SmashStage.raceTime(3600))
        assertEquals("00:01",SmashStage.raceTime(1))
        assertEquals("00:00",SmashStage.raceTime(0))
    }
}
