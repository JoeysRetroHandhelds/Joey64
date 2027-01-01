package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CommandDeckTest {
    @Test fun cameraLimitsUseWorldTiles() {
        for (w in listOf(64,96,128,192)) for (h in listOf(64,96,128,192)) {
            val scale = when (maxOf(w,h)) { 64 -> 1; 192 -> 4; else -> 2 }
            val size = ((w/scale) shl 16) or (h/scale)
            val row = mapOf("size" to size, "dimensions" to size, "radarScale" to scale,
                "cameraX" to w-19, "cameraY" to h-14)
            assertTrue(CommandDeck.camera(row))
            assertTrue(CommandDeck.camera(row + mapOf("cameraX" to -1, "cameraY" to -1)))
            assertFalse(CommandDeck.camera(row + ("cameraX" to w-18)))
            assertFalse(CommandDeck.camera(row + ("cameraY" to h-13)))
            assertFalse(CommandDeck.camera(row + ("dimensions" to size+1)))
            assertFalse(CommandDeck.camera(row + ("radarScale" to 3)))
        }
    }

    @Test fun fixedPlanesKeepTheirOriginalReadPlan() {
        val profiles = File("src/main/assets/companion").listFiles().orEmpty()
        for (file in profiles.filter { it.extension == "json" }) {
            val spec = JSONObject(file.readText())
            val map = spec.optJSONArray("indexedMap") ?: continue
            val plan = PagePlan.of(spec)
            val start = plan.names.indexOf(map.getString(0))*PagePlan.STRIDE
            val fields = if (spec.optBoolean("indexedSize"))
                listOf("size","dimensions","radarScale").map { plan.names.indexOf(it)+1 }
            else listOf(0,0,0)
            assertArrayEquals(file.name, intArrayOf(4,-1,map.getInt(1),map.getInt(2),0,map.getInt(3),
                fields[0],fields[1],fields[2],0), plan.rows.copyOfRange(start+4,start+PagePlan.STRIDE))
        }
    }
}
