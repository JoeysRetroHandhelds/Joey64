package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PaperRouteTest {
    @Test fun groundProjectionPreservesFlatRoutesAndAccountsForHills() {
        assertEquals(120f,PaperRoute.ground(120f,0f,-600f),0.001f)
        assertEquals(150f,PaperRoute.ground(75f,230f,-600f),0.001f)
        assertEquals(50f,PaperRoute.ground(95f,230f,500f),0.001f)
    }

    @Test fun activeHousesKeepTheirCoordinatesAndDeliveryStatusAcrossRoutes() {
        for (code in listOf("NYPE","NYPP")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val names=PagePlan.of(spec).names
            assertTrue("rawstopY26" in names && "subscriber26" in names)
            val maps=spec.getJSONObject("courseArt")
            assertEquals(12,maps.length())
            for (hash in maps.keys()) {
                val id=maps.getInt(hash)
                val row=mutableMapOf("courseID" to id,"deliveryID" to id,"houses" to 27,
                    "deliveryMode" to 0,"left" to 1,"mapUnit" to 0.25f.toRawBits())
                repeat(27) { i ->
                    row["subscriber$i"]=if (i==1 || i==26) 1 else 0
                    row["done$i"]=if (i==1) 1 else 0
                    row["rawstopX$i"]=(10f*i).toRawBits()
                    row["rawstopY$i"]=(-12f*i).toRawBits()
                }
                PaperRoute.select(row)
                assertEquals(2,row["total"])
                assertEquals(1,row["delivered"])
                assertEquals(-312f,Float.fromBits(row.getValue("rawstopY26")),0f)
                row["deliveryID"]=id+1
                assertTrue(runCatching { PaperRoute.select(row) }.isFailure)
                row["deliveryID"]=id
                row["left"]=2
                assertTrue(runCatching { PaperRoute.select(row) }.isFailure)
            }
        }
    }
}
