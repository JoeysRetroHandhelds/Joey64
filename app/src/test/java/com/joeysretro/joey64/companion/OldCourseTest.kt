package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class OldCourseTest {
    @Test fun shotAndRemainingDistanceKeepTheGamesUnits() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NSTJ.json").readText()))
        assertEquals("oldCourse",plan.title?.scene)
        assertEquals(0x11c324,plan.rows[plan.names.indexOf("ordinal")*PagePlan.STRIDE])
        assertEquals(0x11c338,plan.rows[plan.names.indexOf("distance")*PagePlan.STRIDE])
        assertEquals("3RD SHOT",OldCourse.text(0x33524420,0x53484f54))
        assertEquals("196Y LEFT",OldCourse.text(0x20313936,0x59204c45,0x46540000))
        assertEquals("81F LEFT",OldCourse.text(0x20202038,0x3146204c,0x45465400))
    }
}
