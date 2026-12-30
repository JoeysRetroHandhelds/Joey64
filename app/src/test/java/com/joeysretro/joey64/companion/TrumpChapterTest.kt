package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TrumpChapterTest {
    @Test fun memoryRoundKeepsEachScoreWithItsPortrait() {
        val spec=JSONObject(File("src/debug/assets/companion/NTCJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("trumpChapter",plan.title?.scene)
        fun address(key:String)=plan.rows[plan.names.indexOf(key)*PagePlan.STRIDE]
        assertEquals(0x1a73c8,address("remainingTime"))
        assertEquals(0x1a7d90,address("shownTime"))
        assertEquals(0x1a743c,address("activeSeat"))
        assertEquals(listOf(0x1b1e88,0x1b1e84,0x1b1e8c,0x1b1e80),
            TrumpChapter.seats.map { address("points$it") })
    }
}
