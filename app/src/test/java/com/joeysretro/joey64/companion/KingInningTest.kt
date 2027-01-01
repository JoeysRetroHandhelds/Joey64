package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class KingInningTest {
    private val spec=JSONObject(File("src/main/assets/companion/NPKJ.json").readText())
    private val plan=PagePlan.of(spec)

    private fun allowed(name:String):IntRange {
        val row=plan.names.indexOf(name)*PagePlan.STRIDE
        return plan.rows[row+2]..plan.rows[row+3]
    }

    @Test fun everyClubInningAndScore() {
        assertEquals("kingInning",plan.title?.scene)
        for (name in listOf("awayClub","homeClub")) assertEquals(0..14,allowed(name))
        assertEquals(0..14,allowed("inning"))
        assertEquals(0..1,allowed("half"))
        for (name in listOf("away","home")) assertEquals(0..99,allowed(name))
    }

    @Test fun onlyWhileTheScoreboardIsThere() {
        for (name in listOf("scene","board","stand")) assertFalse(0 in allowed(name))
    }

    @Test fun scoreAndHalfUseTheLiveInningRecord() {
        for ((i,key) in listOf("inning","half","away","home").withIndex()) {
            assertEquals(0x379190+i,plan.rows[plan.names.indexOf(key)*PagePlan.STRIDE])
        }
    }

    @Test fun twoDigitsStandInOnePlace() {
        assertEquals(listOf("d7"),KingInning.digits(7))
        assertEquals(listOf("d1","d5"),KingInning.digits(15))
    }
}
