package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GrassCourtTest {
    @Test fun bothPortraitsFollowTheSinglesSelection() {
        val spec = JSONObject(File("src/main/assets/companion/NTNE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        for ((pair, slots) in listOf(1 to 0x101, 65536 to 0x1010000, 2 to 0x202)) {
            values["tennisPair"] = pair
            values["singlesSlots"] = slots
            values["second"] = 0x15
            assertNotNull(page())
            values["singlesSlots"] = slots xor 1
            assertNull(page())
        }
        values["tennisPair"] = 3
        values["singlesSlots"] = 0x303
        assertNull(page())
    }
}
