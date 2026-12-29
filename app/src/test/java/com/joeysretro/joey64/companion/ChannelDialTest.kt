package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ChannelDialTest {
    @Test fun firstChannelWaitsForGameplayAfterMissionSelection() {
        val spec = JSONObject(File("src/main/assets/companion/NX2E.json").readText())
        val keys = spec.getJSONObject("fields").keys().asSequence().toList()
        val row = keys.associateWith { 0 }.toMutableMap()
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), emptySet())
        row["scene"] = 25
        row["lives"] = 5
        row["view"] = 1130102784
        assertEquals(5, page()?.get("lives"))
        row["scene"] = 1
        for (transition in listOf(129, 144, 0)) {
            row["transition"] = transition
            assertNull(page())
        }
        row["levelReady"] = 100
        assertEquals(5, page()?.get("lives"))
        row["transition"] = 1
        assertNull(page())
        row["transition"] = 0
        row["scene"] = 2
        assertNull(page())
        row["scene"] = 1
        row["view"] = 1137180672
        assertEquals(PageRules.HELD, page())
    }
}
