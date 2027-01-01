package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AlleyFightTest {
    @Test fun stageAndCoopMoveTheTilesButNotThePalettes() {
        for (code in listOf("NFFE","NFFP")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan=PagePlan.of(spec)
            val stage=plan.names.indexOf("stage")*PagePlan.STRIDE
            assertEquals(0,plan.rows[stage+2])
            assertEquals(24,plan.rows[stage+3])
            val base=if (code=="NFFE") 0xeebb8 else 0xeef28
            val first=plan.names.size*PagePlan.STRIDE
            for (i in 0 until 30) {
                val at=first+i*PagePlan.STRIDE
                if (i==1 || i==29) {
                    assertEquals(0,plan.rows[at+8])
                    assertEquals(512,plan.rows[at+2])
                } else {
                    assertEquals(base,plan.rows[at])
                    assertEquals(1,plan.rows[at+8])
                }
            }
            // The same digit and the four portraits after loading the second
            // room, and after starting a two-player game in the first.
            for (shift in listOf(0,0x4580,-0x7000)) {
                val end=0x1a8de0+shift
                assertEquals(0x1a0680+shift,end+plan.rows[first+9])
                assertEquals(0x180180+shift,end+plan.rows[first+28*PagePlan.STRIDE+9])
            }
        }
    }
}
