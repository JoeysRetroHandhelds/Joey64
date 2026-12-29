package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StoneGateTest {
    @Test fun onlySelectedActorsSupplyHealth() {
        val spec = JSONObject(File("src/main/assets/companion/NWAE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { 0 }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        for ((id, opponent, hp) in listOf(Triple(0,2,3455),Triple(1,8,3724),Triple(8,5,3520),Triple(5,0,4096))) {
            val base = fields.getJSONArray("hpA$id").getString(0).toInt(16) - 0x1a0
            assertEquals(base + 0x460, fields.getJSONArray("hpB$id").getString(0).toInt(16))
            values["duelA"] = id
            values["duelB"] = opponent
            values["base$id"] = Int.MIN_VALUE + base
            values["next$id"] = Int.MIN_VALUE + base + 0x2c0
            values["hpA$id"] = hp
            values["hpB$id"] = 4096
            assertEquals(hp, page()?.get("healthA"))
            assertEquals(4096, page()?.get("healthB"))
            values["hpB$id"] = 4097
            assertNull(page())
            values["hpB$id"] = 0
            values["next$id"] = 0
            assertNull(page())
        }
    }
}
