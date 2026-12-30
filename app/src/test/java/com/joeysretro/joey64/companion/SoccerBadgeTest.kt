package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SoccerBadgeTest {
    @Test fun bothRevisionsUseTheForegroundCrest() {
        val base=JSONObject(File("src/debug/assets/companion/NSJJ.json").readText())
        val revision=base.getJSONObject("copies").keys().next()
        val other=requireNotNull(PageCopies.select(base,revision))
        for ((index,spec) in listOf(base,other).withIndex()) {
            val plan=PagePlan.of(spec)
            assertEquals("soccerBadge",plan.title?.scene)
            val at=plan.names.indexOf("crestA0")*PagePlan.STRIDE
            assertEquals(0x126096+index*0x1390,plan.rows[at])
            for (team in 0..17) {
                val row=plan.names.associateWith { 0 }.toMutableMap()
                val offset=0x7a10+816*team
                for (key in listOf("A0","B1")) {
                    row["bank$key"]=0x8038
                    row["crest$key"]=offset
                    row["palette$key"]=offset-40
                }
                assertEquals(team,SoccerBadge.club(row))
                assertNull(SoccerBadge.club(row+("paletteB1" to 0)))
                assertNull(SoccerBadge.club(row+mapOf("crestB1" to offset+816,"paletteB1" to offset+776)))
            }
        }
    }
}
