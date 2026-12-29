package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PinDeckTest {
    @Test fun brunswickSignsKeepTheRackAndPauseChecks() {
        val spec = JSONObject(File("src/main/assets/companion/NOWE.json").readText())
        val names = spec.getJSONObject("fields").keys().asSequence().toList()
        val fields = spec.getJSONObject("fields")
        val rack = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { rack.getValue(it) }.toIntArray(), emptySet())
        rack["standing"] = 3
        for (pin in listOf(1,2,3,5,7,8,9)) rack["p$pin"] = 1
        for (sign in listOf(0, 17476)) {
            rack["check1"] = sign
            assertNotNull(page())
            rack["paused"] = 1
            assertNull(page())
            rack["paused"] = 0
        }
        rack["check1"] = 1
        assertNull(page())
    }
}
