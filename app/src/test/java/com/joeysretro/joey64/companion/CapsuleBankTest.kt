package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CapsuleBankTest {
    @Test fun sixPlaceBalanceSurvivesSuccessivePurchases() {
        val spec=JSONObject(File("src/debug/assets/companion/NUBJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("capsuleBank",plan.title?.scene)
        val k=plan.names.indexOf("balance")*PagePlan.STRIDE
        assertEquals(0xbab30,plan.rows[k])
        assertEquals(999999,plan.rows[k+3])
        for (n in listOf(2000,1500,1000,500)) {
            val row=plan.names.map { if (it=="balance") n else 0 }.toIntArray()
            assertEquals(n,PageRules.values(spec,plan.names,row,emptySet())?.get("balance"))
        }
    }
}
