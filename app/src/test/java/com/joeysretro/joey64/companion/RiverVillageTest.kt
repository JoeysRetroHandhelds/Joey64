package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RiverVillageTest {
    @Test fun houseToBridgeAcrossRevisions() {
        val base = JSONObject(File("src/debug/assets/companion/NUTJ.json").readText())
        val revision = PageCopies.select(base,base.getJSONObject("copies").keys().next())!!
        for ((spec, address) in listOf(base to "14fae4", revision to "14fad4")) {
            val plan = PagePlan.of(spec)
            assertEquals("riverVillage",plan.title?.scene)
            assertEquals(address,spec.getJSONObject("fields").getJSONArray("x").getString(0))
            val values = mutableMapOf("x" to 87,"y" to 11,"dx" to 8,"dy" to 12,
                "zone" to 3,"tile3346400" to 738200577,"tile1898368" to 2541188)
            fun read() = PageRules.values(spec,plan.names,plan.names.map { values[it] ?: 0 }.toIntArray(),setOf("map"))
            assertEquals(87,read()!!["x"])
            values.putAll(mapOf("x" to 101,"y" to 14,"dx" to 6))
            assertEquals(14,read()!!["y"])
            val x = plan.names.indexOf("x") * PagePlan.STRIDE
            assertEquals(77,plan.rows[x+2])
            assertEquals(104,plan.rows[x+3])
        }
    }
}
