package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LiveWordTest {
    @Test fun wormsUsesBothFontLocationsWithTheSamePaletteAndLiveLabels() {
        for (code in listOf("NADE", "NWUP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
            val keys = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            assertTrue("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.-'ÄÉÑÖÜß".all { it.toString() in keys })
            val names = PagePlan.of(spec).names
            for (side in 0..1) for (slot in 0..4) for (word in 0..4) assertTrue("label$side${slot}_$word" in names)
        }
        assertEquals("CPU", PageRows.liveWord(mapOf("label10_0" to 0x43505500), "label10"))
        // Names made by players: accents, and as long as the game keeps them.
        assertEquals("ÉLODIE", PageRows.liveWord(mapOf("w_0" to 0xe96c6f64.toInt(), "w_1" to 0x69650000), "w"))
        assertEquals("FOUL STENCH II", PageRows.liveWord(mapOf("w_0" to 0x466f756c, "w_1" to 0x20537465,
            "w_2" to 0x6e636820, "w_3" to 0x49490000), "w"))
        assertNull(PageRows.liveWord(mapOf("w_0" to 0x80415200.toInt()), "w"))
    }

    @Test fun liveNamesMustBeTerminatedAndDrawableOnThisFrame() {
        val spec = JSONObject(File("src/main/assets/companion/NRVE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val row = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        val font = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.".map { it.toString() }.toSet()
        fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), font)
        repeat(4) {
            row["rank$it"] = it + 1
            row["car${it}_0"] = 0x43617200
        }
        row["car2_0"] = 0x44722e20
        row["car2_1"] = 0x58000000
        assertNotNull(page())
        assertEquals("DR. X", PageRows.liveWord(row, "car2"))
        for (bad in listOf(0x413f0000, 0x01000000, 0)) {
            row["car2_0"] = bad
            assertNull(page())
        }
        repeat(3) { row["car2_$it"] = 0x41414141 }
        assertNull(page())
    }
}
