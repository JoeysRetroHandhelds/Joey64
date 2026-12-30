package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SoccerBadgeTest {
    @Test fun trainingCalendarNeedsMatchingDatesInBothLists() {
        val base=JSONObject(File("src/debug/assets/companion/NSJJ.json").readText())
        val revision=base.getJSONObject("copies").keys().next()
        val other=requireNotNull(PageCopies.select(base,revision))
        for ((index,spec) in listOf(base,other).withIndex()) {
            val plan=PagePlan.of(spec)
            assertEquals("soccerBadge",plan.title?.scene)
            val at=plan.names.indexOf("practiceA")*PagePlan.STRIDE
            assertEquals(0x125636+index*0x1390,plan.rows[at])
            val row=plan.names.associateWith { 0 }.toMutableMap()
            for (list in listOf("A","B")) {
                for (key in listOf("month","week","practice")) row["$key${list}Bank"]=0x8037
                row["month$list"]=0x7c90
                row["week$list"]=0x7c90
                row["practice$list"]=0x7730
                row["sky${list}Bank"]=0x8038
                row["sky$list"]=0xd470
            }
            assertEquals(SoccerBadge.Training(0,0,2,1),SoccerBadge.training(row))
            assertNull(SoccerBadge.training(row+("practiceB" to 0x77f0)))
            assertNull(SoccerBadge.training(row+("monthA" to 0x7c91)))
            assertNull(SoccerBadge.training(row+("skyA" to 0xd920)))
        }
    }
}
