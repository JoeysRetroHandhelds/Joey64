package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PaperBookCopyTest {
    @Test fun juniorUsesItsOwnCartridgeArtAndCaptionsAndFollowsTheOpeningBattle() {
        val base = JSONObject(File("src/main/assets/companion/NMQE.json").readText())
        val sum = "d8787f049f4fe5b3a23f482f43b777d904d05f37193b539f863337ff589f9dd6"
        assertNull(PageCopies.select(base, sum.dropLast(1) + "0"))
        val junior = requireNotNull(PageCopies.select(base, sum))
        fun title(spec: JSONObject) = spec.getJSONObject("logo").getJSONArray("banks")
            .getJSONObject(0).getString("offset")
        fun castle(spec: JSONObject) = spec.getJSONArray("captions").getJSONObject(0)
            .getJSONObject("entries").getJSONArray("25").getInt(0)
        assertEquals("27da76c", title(base))
        assertEquals("28b1cf0", title(junior))
        assertEquals(0x1c581fc, castle(base))
        assertEquals(castle(base) + 0x4908, castle(junior))

        val names = PagePlan.of(junior).names
        val row = mapOf("area" to 4, "level" to 1, "max" to 10, "fp" to 5, "fmax" to 5)
        fun read(mode: Int, hp: Int) = PageRules.values(junior, names, names.map {
            when (it) {
                "mode" -> mode
                "hp" -> hp
                "map" -> if (mode == 8) 7 else 0
                "location" -> if (mode == 8) 26 else 25
                else -> row[it] ?: 0
            }
        }.toIntArray(), emptySet())
        assertFalse(BattleBook.active(junior, requireNotNull(read(4, 10))))
        for (hp in listOf(10, 9, 3, 0)) {
            val battle = requireNotNull(read(8, hp))
            assertTrue(BattleBook.active(junior, battle))
            assertEquals(hp, battle["hp"])
        }
        assertNull(read(9, 0))
        assertEquals(PageRules.HELD, read(10, 10))
    }
}
