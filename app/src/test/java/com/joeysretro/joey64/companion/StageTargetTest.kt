package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class StageTargetTest {
    private val stages = JSONObject("""{"24":10,"32":19}""")

    /** Folder 2 is the fourth save, with [best] seconds for the stage in [place]. */
    private fun row(best: Int, place: Int, stage: Int, difficulty: Int, ticks: Int, folder: Int = 2): Map<String, Int> {
        val row = mutableMapOf("stage" to stage, "difficulty" to difficulty, "ticks" to ticks, "folder" to folder)
        for (i in 0 until 5) {
            row["save$i"] = 0x80000000.toInt()
            for (n in 0 until 20) row["times${i}_$n"] = 0
        }
        row["save3"] = 0x02000000
        for (n in 0 until 30) row["limit$n"] = 80 shl 16 or 80
        for (b in 0 until 10) if (best shr (9 - b) and 1 == 1) {
            val at = 16 + place * 10 + b
            row["times3_${at / 32}"] = row.getValue("times3_${at / 32}") or (1 shl (31 - at % 32))
        }
        return row
    }

    private fun open(row: Map<String, Int>) = StageTarget.of(stages, row).getValue(StageTarget.OPEN)

    @Test fun aSlowerSavedTimeOpensTheTarget() {
        for (difficulty in 0..2) for ((stage, place) in listOf(24 to 10, 32 to 19)) {
            assertEquals(1, open(row(81, place + 20 * difficulty, stage, difficulty, 600)))
            assertEquals(1, open(row(1022, place + 20 * difficulty, stage, difficulty, 4800)))
        }
        assertEquals(4800, StageTarget.of(stages, row(81, 10, 24, 0, 600))[StageTarget.TICKS])
    }

    @Test fun everythingElseStaysClosed() {
        assertEquals("never finished", 0, open(row(0, 10, 24, 0, 600)))
        assertEquals("no time", 0, open(row(1023, 10, 24, 0, 600)))
        assertEquals("beaten", 0, open(row(80, 10, 24, 0, 600)))
        assertEquals("too late", 0, open(row(200, 10, 24, 0, 4801)))
        assertEquals("not started", 0, open(row(200, 10, 24, 0, 0)))
        assertEquals("another difficulty", 0, open(row(200, 10, 24, 1, 600)))
        assertEquals("007", 0, open(row(200, 10, 24, 3, 600)))
        assertEquals("another folder", 0, open(row(200, 10, 24, 0, 600, folder = 1)))
        assertEquals("another stage", 0, open(row(200, 10, 32, 0, 600)))
        assertEquals("no such stage", 0, open(row(200, 10, 90, 0, 600)))
    }
}
