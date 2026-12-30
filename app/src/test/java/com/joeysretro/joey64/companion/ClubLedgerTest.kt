package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ClubLedgerTest {
    @Test fun ticketAndBonusStayWithSelectedClub() {
        val spec=JSONObject(File("src/debug/assets/companion/NPMP.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("clubLedger",plan.title?.scene)
        val id=plan.names.indexOf("clubId")*PagePlan.STRIDE
        val clubs=plan.rows[id+2]..plan.rows[id+3]
        assertTrue(11 in clubs)
        assertFalse(12 in clubs)
        assertFalse(255 in clubs)
        for ((ticket,bonus) in listOf(15 to 0,17 to 0,19 to 100,19 to 200,19 to 300)) {
            val readings=mapOf("clubId" to 11,"ticket" to ticket,"bonus" to bonus,
                "cash" to 10000000,"seats" to 40204)
            for ((key,value) in readings) {
                val i=plan.names.indexOf(key)*PagePlan.STRIDE
                assertTrue(value in plan.rows[i+2]..plan.rows[i+3])
            }
            val page=PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),setOf("club","ground","font"))
            assertEquals(ticket,page!!["ticket"])
            assertEquals(bonus,page["bonus"])
        }
    }
}
