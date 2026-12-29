package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LiveWordTest {
    @Test fun wormsUsesBothFontLocationsWithTheSamePaletteAndLiveLabels() {
        val spec = JSONObject(File("src/main/assets/companion/NADE.json").readText())
        val chunks = spec.getJSONArray("chunks")
        assertEquals(2, spec.getInt("artCopies"))
        repeat(3) {
            assertEquals(chunks.getJSONArray(it).getInt(0) - 64, chunks.getJSONArray(it + 3).getInt(0))
        }
        assertEquals(chunks.getJSONArray(6).getInt(1), spec.getInt("artSharedTail"))
        val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val keys = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
        assertTrue("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.".all { it.toString() in keys })
        val names = PagePlan.of(spec).names
        for (side in 0..1) for (slot in 0..4) assertTrue("label$side${slot}_0" in names)
        assertEquals("CPU", PageRows.liveWord(mapOf("label10_0" to 0x43505500), "label10"))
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
