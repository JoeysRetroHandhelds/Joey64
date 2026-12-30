package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BassFileTest {
    @Test fun lakeClockFollowsTheFishingSession() {
        val spec = JSONObject(File("src/debug/assets/companion/NVBJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("bassFile", plan.title?.scene)
        fun row(name: String) = plan.names.indexOf(name) * PagePlan.STRIDE
        assertEquals(0x1c84a4, plan.rows[row("seconds")])
        assertEquals(21600, plan.rows[row("seconds")+2])
        assertEquals(64799, plan.rows[row("seconds")+3])
        assertEquals(0x1c9584, plan.rows[row("paused")])
        assertTrue(PageRows.paused(spec, mapOf("paused" to 1)))
        assertFalse(PageRows.paused(spec, mapOf("paused" to 0)))
        assertEquals("06:00", BassFile.clock(21600))
        assertEquals("06:23", BassFile.clock(22980))
        assertEquals("12:00", BassFile.clock(43200))
        assertEquals("17:59", BassFile.clock(64799))
    }
}
