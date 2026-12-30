package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HallClockTest {
    @Test fun onlyReadsTheConfirmedMorningHours() {
        val spec=JSONObject(File("src/debug/assets/companion/NHPJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("hallClock",plan.title?.scene)
        fun limits(name:String):IntRange {
            val at=plan.names.indexOf(name)*PagePlan.STRIDE
            return plan.rows[at+2]..plan.rows[at+3]
        }
        assertEquals(10..12,limits("hour"))
        assertEquals(0..0,limits("minute"))
        assertEquals(500000..500000,limits("cash"))
        assertEquals(listOf("1000","1100","1200"),limits("hour").map { HallClock.time(it,0) })
        assertEquals(0x29ff30..0x29ff30,limits("display"))
    }
}
