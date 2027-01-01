package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NightSeaTest {
    @Test fun openingStopsAtTheSceneBoundary() {
        assertEquals(2, NightSea.cursor(0x8038f8e0.toInt()))
        assertEquals(100, NightSea.cursor(0x8038f942.toInt()))
        assertEquals(390, NightSea.cursor(0x8038fa64.toInt()))
        for (offset in listOf(0x38f8cc, 0x38f941, 0x38faa8)) {
            assertTrue(runCatching { NightSea.cursor(offset) }.isFailure)
        }
    }

    @Test fun everyReadingTheHostLetsThroughCanBeDrawn() {
        val plan = PagePlan.of(JSONObject(File("src/main/assets/companion/NYKJ.json").readText()))
        val at = plan.names.indexOf("reading") * PagePlan.STRIDE
        for (value in plan.rows[at + 2]..plan.rows[at + 3]) assertEquals(0, NightSea.shown(value) % 2)
        assertEquals(100, NightSea.shown(0x8038f943.toInt()))
    }

    @Test fun verifyTheEntireSeaAndLettering() {
        val spec = JSONObject(File("src/main/assets/companion/NYKJ.json").readText())
        val title = requireNotNull(PagePlan.of(spec).title)
        assertEquals("nightSea", title.scene)
        assertTrue(runCatching { title.pixels(ByteArray(496640)) }.isFailure)
        assertTrue(runCatching { NightSea.ocean(ByteArray(496636)) }.isFailure)
    }
}
