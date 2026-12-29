package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MarshAltarTest {
    @Test fun bayouCaptionAndCountersSurviveTheOpeningTransition() {
        val spec = JSONObject(File("src/main/assets/companion/NSDE.json").readText())
        val keys = spec.getJSONObject("fields").keys().asSequence().toList()
        val row = keys.associateWith { 0 }.toMutableMap()
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), emptySet())
        row["available"] = 8
        row["icons"] = 2150688168L.toInt()
        row["char60b05c"] = 1113684335
        row["char60b060"] = 1965052001
        row["scene"] = 1
        assertNull(page())
        row["scene"] = 0
        assertEquals(8, page()?.get("available"))
        row["paused"] = 1
        row["scene"] = 1
        assertEquals(PageRules.HELD, page())
        row["paused"] = 0
        row["scene"] = 0
        assertEquals(8, page()?.get("available"))
        row["char60b060"] = 0
        assertNull(page())
    }
}
