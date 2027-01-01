package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class TreasureTest {
    @Test fun packedTreasuresStayInTheirOwnLevelAndContributeToTotalIQ() {
        val spec = JSONObject(File("src/main/assets/companion/NIJE.json").readText())
        val names = listOf("level","cash") + (0..10).map { "found$it" }
        val raw = IntArray(names.size)
        fun sample(level: Int): Map<String,Int> {
            raw[0] = level
            return requireNotNull(PageRules.values(spec,names,raw,emptySet()))
        }
        for (byte in 0..21) for (flag in 0..7) {
            val index = 8 * byte + flag
            val slot = 2 + byte / 2
            raw[slot] = (if (byte % 2 == 0) 256 else 1) shl flag
            for (level in 0..16) {
                val row = sample(level)
                assertEquals(if (index / 10 == level) 1 else 0,row["treasures"])
                assertEquals(when (index) {
                    in 0..159 -> 10
                    in 160..169 -> 40
                    else -> 0
                },row["iq"])
            }
            raw[slot] = 0
        }
        raw.fill(65535,2)
        for (level in 0..16) {
            assertEquals(10,sample(level)["treasures"])
            assertEquals(2000,sample(level)["iq"])
        }
    }
}
