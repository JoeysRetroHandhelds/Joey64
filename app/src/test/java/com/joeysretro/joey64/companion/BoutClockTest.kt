package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BoutClockTest {
    @Test fun aFrozenClockCannotBorrowPanelMarkersFromAnotherArena() {
        val spec = JSONObject(File("src/main/assets/companion/NKKE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val row = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), emptySet())
        assertNull(page())
        val marks = mapOf("clock" to 0x30303a30, "roundText" to 0x5f524f55, "panel" to 0x5348504e)
        for (mask in 0..7) {
            marks.entries.forEachIndexed { i, (key, mark) ->
                val moved = mask and (1 shl i) != 0
                row[key] = if (moved) 0 else mark
                row[key+"2"] = if (moved) mark else 0
            }
            assertEquals(mask == 0 || mask == 7, page() != null)
        }
    }
}
