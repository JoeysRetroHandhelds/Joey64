package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SumoEditTest {
    @Test fun shapeTabKeepsTheBodyAndEachFaceChoiceSeparate() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NO2J.json").readText()))
        assertEquals("sumoEdit",plan.title?.scene)
        val tab=plan.names.indexOf("tab")*PagePlan.STRIDE
        assertEquals(0x3258,plan.rows[tab+2])
        assertEquals(0x3258,plan.rows[tab+3])
        val values=mapOf("size" to 3,"head" to 3,"eyes" to 2,"mouth" to 1)
        assertEquals(listOf("body" to "size3","head" to "digit3","eyes" to "digit2","mouth" to "digit1"),SumoEdit.choices(values))
        values.keys.forEachIndexed { i,key ->
            val at=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(0x17984e+12*i,plan.rows[at])
            assertEquals(1,plan.rows[at+2])
            assertEquals(if (i==0) 3 else 9,plan.rows[at+3])
        }
    }
}
