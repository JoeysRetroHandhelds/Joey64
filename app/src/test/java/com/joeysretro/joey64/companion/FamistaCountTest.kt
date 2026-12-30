package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FamistaCountTest {
    @Test fun firstInningScoreAndCountAreBounded() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NFSJ.json").readText()))
        assertEquals("famistaCount",plan.title?.scene)
        fun check(key:String,address:Int,max:Int) {
            val row=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(address,plan.rows[row])
            assertEquals(0,plan.rows[row+2])
            assertEquals(max,plan.rows[row+3])
        }
        check("outs",0x32c778,2)
        check("strikes",0x32c77c,2)
        check("balls",0x32c780,2)
        check("away",0x32ccc0,0)
        check("home",0x32ccc4,4)
        assertFalse(FamistaCount.lit(0,0))
        assertTrue(FamistaCount.lit(2,1))
        assertFalse(FamistaCount.lit(2,2))
    }
}
