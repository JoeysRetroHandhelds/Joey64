package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DuelSteelTest {
    @Test fun everyFighterHasANamePlateAndBothDigitsMustAgree() {
        for ((code, base) in listOf("NMEE" to 0x80203c7c.toInt(), "NMEP" to 0x80203d3c.toInt())) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val names = PagePlan.of(spec).names
            val banks = spec.getJSONArray("banks")
            assertEquals((0..17).map { "name$it" }, (0..17).map {
                banks.getJSONObject(it).getJSONArray("images").getJSONArray(0).getString(0)
            })
            val values = names.associateWith { 0 }.toMutableMap()
            fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
            fun clock(slot: String) {
                values["tens$slot"] = 4
                values["ones$slot"] = 3
                values["tens${slot}Tile"] = base + 4 * 32
                values["ones${slot}Tile"] = base + 3 * 32
            }
            assertNull(page())
            clock("Alt")
            for (fighter in 0..17) {
                values["left"] = fighter
                values["right"] = 17 - fighter
                assertEquals(fighter, page()?.get("left"))
                assertEquals(17 - fighter, page()?.get("right"))
                assertEquals(4, page()?.get("tens"))
                assertEquals(3, page()?.get("ones"))
            }
            clock("")
            assertNull(page())
            values["onesAltTile"] = 0
            assertNotNull(page())
            values["ones"] = 2
            assertNull(page())
        }
    }
}
