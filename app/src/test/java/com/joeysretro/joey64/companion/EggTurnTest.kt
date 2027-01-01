package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EggTurnTest {
    @Test fun allFourBoardCasesKeepTheirOwnCount() {
        val spec=JSONObject(File("src/main/assets/companion/NTWJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("eggTurn",plan.title?.scene)
        val row=mutableMapOf("turn" to 2,"text" to 0,"@resident" to 0,
            "piece0" to 61,"piece1" to 62,"piece2" to 64,"piece3" to 61)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        for (turn in 0..3) {
            row["turn"]=turn
            assertEquals(row["piece$turn"],read()?.get("piece$turn"))
        }
        row["text"]=1
        assertEquals(PageRules.HELD,read())
    }

    @Test fun anyPlayerMayHaveAnyEgg() {
        val spec = org.json.JSONObject(java.io.File("src/main/assets/companion/NTWJ.json").readText())
        val parts = spec.getJSONArray("artParts")
        assertEquals(4, parts.length())
        for (i in 0..3) assertEquals("[${2048 + 32 * i},32]", parts.getJSONArray(i).toString())
        assertEquals(5, spec.getJSONArray("artKnown").length())
    }
}
