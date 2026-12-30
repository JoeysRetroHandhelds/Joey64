package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TackleCardTest {
    @Test fun lastTileSelectsACompleteCard() {
        val spec=JSONObject(File("src/debug/assets/companion/NIBJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("tackleCard",plan.title?.scene)
        val scene=spec.getJSONObject("cartridge")
        val layers=scene.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        assertEquals(8,layers.length())
        for (i in 1..7) {
            val layer=layers.getJSONArray(i)
            assertEquals("bubble${i-1}",layer.getString(0))
            assertTrue(layer.getString(1).toInt(16)+96*96/2<=scene.getInt("size"))
        }
        val ids=spec.getJSONObject("allowed").getJSONArray("lastTile")
        assertEquals(listOf(1,2,3,4),(0 until ids.length()).map { TackleCard.card(ids.getInt(it)) })
        assertTrue(runCatching { TackleCard.card(0xd600) }.isFailure)
        val tiles=spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        assertEquals(64,tiles.length())
        for (i in 0 until tiles.length()) {
            val tile=tiles.getJSONArray(i)
            assertEquals("card${i/16+1}_${i%16}",tile.getString(0))
            assertEquals(if (i%4==3) 8 else 64,tile.getInt(2))
            assertEquals(if (i%16>=12) 4 else 32,tile.getInt(3))
        }
    }
}
