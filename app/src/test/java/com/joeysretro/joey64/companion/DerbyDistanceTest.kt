package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DerbyDistanceTest {
    @Test fun requiresMatchingPortraitAndBothEndsOfTheRange() {
        val spec=JSONObject(File("src/debug/assets/companion/NDAJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("derbyDistance",plan.title?.scene)
        val row=plan.names.associateWith { 0 }.toMutableMap()
        for ((key,line) in listOf("long" to "1800  2400","short" to "1600  2000")) {
            row["studField"]=if (key=="long") 0x294b90 else 0x294030
            row["studHorse"]=if (key=="long") 0x260930 else 0x25f970
            line.forEachIndexed { i,ch ->
                row["$key$i"]=if (ch==' ') 0x99f8 else 0x9a10+4*(ch-'0')
            }
            assertTrue(DerbyDistance.matches(row))
            for (i in line.indices) assertFalse(DerbyDistance.matches(row+("$key$i" to 0)))
            assertFalse(DerbyDistance.matches(row+("studHorse" to 0)))
        }
        assertFalse(DerbyDistance.matches(row+("studField" to 0x294b90)))
    }
}
