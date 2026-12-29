package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RingGoldTest {
    @Test fun captionFollowsThePlayerEvenWhenTheMessageChanges() {
        val spec = JSONObject(File("src/main/assets/companion/NW3E.json").readText())
        val names = spec.getJSONObject("fields").keys().asSequence().toList()
        val values = names.associateWith { 0 }.toMutableMap()
        values["active"] = 1
        values["player"] = 949
        val entries = spec.getJSONArray("captions").getJSONObject(0).getJSONObject("entries")
        assertEquals(64, entries.length())
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        for (id in 0..63) {
            val entry = entries.getJSONArray(id.toString())
            assertEquals(8848 + id * 25, entry.getInt(0))
            assertTrue(entry.getInt(1) in 3..24)
            for (key in listOf("wrestler","bout","slot")) values[key] = id
            assertEquals(949, page()?.get("player"))
            values["slot"] = id xor 1
            assertNull(page())
        }
    }
}
