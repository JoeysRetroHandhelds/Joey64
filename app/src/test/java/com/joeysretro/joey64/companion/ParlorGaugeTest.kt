package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ParlorGaugeTest {
    @Test fun firstMachineCountersAndLaunchStrength() {
        val spec=JSONObject(File("src/debug/assets/companion/NPPJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("parlorGauge",plan.title?.scene)
        for ((balls,spins,strength) in listOf(Triple(0,0,0),Triple(117,0,37),Triple(200,3,37),Triple(260,7,64))) {
            val readings=mapOf("balls" to balls,"spins" to spins,"strength" to strength,
                "machine" to 0xffff,"face" to 0xf7ff)
            for ((key,value) in readings) {
                val i=plan.names.indexOf(key)*PagePlan.STRIDE
                assertTrue(value in plan.rows[i+2]..plan.rows[i+3])
            }
            val page=PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),setOf("panel","type","number","machine","gauge","fill"))
            for ((key,value) in readings) assertEquals(value,page!![key])
        }
    }
}
