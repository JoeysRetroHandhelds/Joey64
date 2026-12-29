package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LiveWordTest {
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
