package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class PalmSignTest {
    @Test fun worldsBossesAndSideRoomsShareTheCarrotMask() {
        for (code in listOf("N2VE","N2VP","NV2J")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            val play = plan.names.indexOf("play")*PagePlan.STRIDE
            // Attract playback can otherwise have exactly the same readings.
            assertEquals(3,plan.rows[play+2])
            assertEquals(3,plan.rows[play+3])
            for (stage in 1..49) {
                val active = stage in 1..6 || stage in 21..26 || stage in 41..46 || stage in 48..49
                val raw = mapOf("play" to 3, "stage" to stage, "mode" to if (stage in 21..26) 2 else 3,
                    "ticks" to 80, "hp" to 8, "coins" to 12, "flags0" to 127, "paused" to 0)
                val values = plan.names.map { raw.getValue(it) }.toIntArray()
                val row = PageRules.values(spec,plan.names,values,emptySet())
                assertEquals(if (active) 6 else null,row?.get("carrots"))
            }
        }
    }
}
