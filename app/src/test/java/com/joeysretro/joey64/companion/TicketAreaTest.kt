package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TicketAreaTest {
    @Test fun eachSceneUsesOnlyItsOwnTicketsOutsideTheDemo() {
        for (code in listOf("NSUE","NSUP")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan=PagePlan.of(spec)
            val flags=plan.names.indexOf("flags")*PagePlan.STRIDE
            assertEquals(plan.names.indexOf("area"),plan.rows[flags+5])
            assertEquals(16,plan.rows[flags+7])
            val names=listOf("scene","area","screenMode","gear","total","tickets","flags")
            fun sample(scene:Int,area:Int,mode:Int=0)=PageRules.values(spec,names,
                intArrayOf(scene,area,mode,200,1400,84,4095),emptySet())
            val seen=mutableSetOf<Int>()
            val areas=spec.getJSONArray("ticketAreas")
            assertEquals(7,areas.length())
            for (area in 0..6) {
                val list=areas.getJSONArray(area)
                assertTrue(list.length()>0)
                for (j in 0 until list.length()) {
                    val scene=list.getInt(j)
                    assertTrue(seen.add(scene))
                    assertEquals(4095,sample(scene,area)?.get("flags"))
                    assertNull(sample(scene,(area+1)%7))
                    assertEquals(1,sample(scene,area,2)?.get(PageRows.TITLE))
                }
            }
            assertEquals(39,seen.size)
            assertNull(sample(129,0))
        }
    }
}
