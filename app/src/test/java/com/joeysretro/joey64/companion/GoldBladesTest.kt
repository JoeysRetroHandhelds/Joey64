package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoldBladesTest {
    private val spec = JSONObject(File("src/main/assets/companion/NKIE.json").readText())
    private val names = PagePlan.of(spec).names
    private val fields = spec.getJSONObject("fields")
    private val raw = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
    private fun page() = PageRules.values(spec, names, names.map { raw.getValue(it) }.toIntArray(), emptySet())

    @Test fun healthUsesTheRoundAndSlotIndependentlyOfTheFighter() {
        val widths = listOf(32,40,40,32,48,56,24,64,40,32,48)
        for (id in 1..11) {
            raw["leftID"] = id
            raw["leftWidth"] = widths[id-1]
            raw["rightID"] = 12-id
            raw["rightWidth"] = widths[11-id]
            raw["left"] = 33
            raw["right"] = 93
            for (stage in 0..1) {
                raw["leftStage"] = stage
                raw["rightStage"] = 1-stage
                val row = requireNotNull(page())
                assertEquals(33*(1-stage), row["leftGreen"])
                assertEquals(if (stage==0) 120 else 33, row["leftRed"])
                assertEquals(93*stage, row["rightGreen"])
                assertEquals(if (stage==1) 120 else 93, row["rightRed"])
            }
            raw["leftWidth"] = 0
            assertNull(page())
        }
    }
}
