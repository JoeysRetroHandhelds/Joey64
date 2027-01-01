package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LeagueDomeTest {
    private val spec=JSONObject(File("src/main/assets/companion/NPLJ.json").readText())
    private val plan=PagePlan.of(spec)
    private val pictures=buildSet {
        addAll(listOf("crowd","board","label"))
        for (i in 0..9) add("digit$i")
        for (i in 0..15) add("mark$i")
        for (i in (0..15)+(20..31)) { add("text$i"); add("cloth$i") }
    }

    private fun page(vararg changed:Pair<String,Int>):Map<String,Int>? {
        val readings=mapOf("mode" to 9,"limit" to 10,"turn" to 0,"one" to 4,"two" to 0,
            "team0" to 0,"team1" to 0,"club" to 0)+changed
        for ((name,value) in readings) {
            val row=plan.names.indexOf(name)*PagePlan.STRIDE
            if (value !in plan.rows[row+2]..plan.rows[row+3]) return null
        }
        return PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),pictures)
    }

    @Test fun everyTeamAndLength() {
        assertEquals("leagueDome",plan.title?.scene)
        for (team in 0..15) for (limit in listOf(10,20,50,100)) for (pitch in listOf(0,1,limit)) {
            assertEquals(pitch,page("team0" to team,"limit" to limit,"one" to pitch)!!["one"])
            assertEquals(pitch,page("team1" to team,"turn" to 1,"limit" to limit,"one" to limit,"two" to pitch)!!["two"])
        }
    }

    @Test fun onlyInARace() {
        assertNull(page("mode" to 0))
        assertNull(page("mode" to 10))
        // Sudden death has no number of pitches.
        assertNull(page("limit" to 255))
        assertNull(page("limit" to 30))
    }
}
