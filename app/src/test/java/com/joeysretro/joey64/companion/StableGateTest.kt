package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StableGateTest {
    @Test fun bothRevisionsReadTheSameHorseRecord() {
        val base = JSONObject(File("src/debug/assets/companion/NGSJ.json").readText())
        val revision = "4f21d245206efb17a208af9acabbd5e786705c668334ff293494853c785c0359"
        for (digest in listOf(base.getString("sha256"),revision)) {
            val spec = requireNotNull(PageCopies.select(base,digest))
            val plan = PagePlan.of(spec)
            assertEquals("stableGate",plan.title?.scene)
            val row = mutableMapOf("frame" to 0xaaaaaa,"yard" to 0xfd10027f.toInt(),
                "number" to 14,"starts" to 10,"weight" to 466,"previous" to 454,"purse" to 1990,"total" to 3694)
            listOf(2,0,0,3,2,0,0,3).forEachIndexed { i,v -> row["finish$i"] = v }
            fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
            assertTrue(StableGate.valid(requireNotNull(read())))
            row["starts"] = 6
            assertNull(read())
            listOf(1,0,0,2,1,0,0,2).forEachIndexed { i,v -> row["finish$i"] = v }
            assertNotNull(read())
        }
    }
}
