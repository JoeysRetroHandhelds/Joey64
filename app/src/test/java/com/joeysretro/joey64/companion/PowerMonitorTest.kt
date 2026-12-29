package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PowerMonitorTest {
    @Test fun combatRequiresBothNamePlatesAndThePowerPanel() {
        val spec=JSONObject(File("src/debug/assets/companion/NEVJ.json").readText())
        val plan=PagePlan.of(spec)
        val row=mutableMapOf("left" to 0x464e3031,"right" to 0x464e3041,"panel" to 0x494d3030,
            "life0" to 33f.toBits(),"life1" to 99f.toBits(),"internal" to 1,"ticks" to 5760)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        row["paused"]=1
        assertEquals(PageRules.HELD,read())
        row["right"]=0
        assertNull(read())
        row["paused"]=0
        assertNull(read())
        row["titleA"]=0x5f544954
        row["titleB"]=0x4c453033
        assertEquals(1,read()?.get("@title"))
        repeat(5) {
            val index=plan.names.indexOf("segments$it")*PagePlan.STRIDE
            assertEquals(3,plan.rows[index+4])
            assertEquals(7,plan.rows[index+6])
            assertEquals(4,plan.rows[index+7])
        }
    }
}
