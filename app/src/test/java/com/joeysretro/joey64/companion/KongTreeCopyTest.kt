package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KongTreeCopyTest {
    @Test fun tagAnywhereV5UsesItsOwnTitleAndTracksEachKongAcrossPauseAndLoad() {
        val base = JSONObject(File("src/main/assets/companion/NDOE.json").readText())
        val sum = "9bb19ac3da1db3e0063a1eb0968b6b140a1fecef2a07603968050b9309b0e663"
        assertNull(PageCopies.select(base, sum.dropLast(1) + "0"))
        val tag = requireNotNull(PageCopies.select(base, sum))
        fun logo(spec: JSONObject) = spec.getJSONObject("logo").getJSONArray("banks").getJSONObject(0)
        assertEquals("112f54e", logo(base).getString("offset"))
        assertEquals("200f68a", logo(tag).getString("offset"))
        assertEquals(19762, logo(tag).getInt("length"))
        for (index in 0..1) {
            val bank = tag.getJSONArray("captions").getJSONObject(index)
            assertEquals(17924266, bank.getJSONArray("deflate").getInt(0))
        }
        val names = PagePlan.of(tag).names
        val row = mutableMapOf("mode" to 6, "map" to 7, "level" to 0, "hp" to 4, "melons" to 1)
        fun read() = PageRules.values(tag, names, names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        for (kong in 0..4) {
            row["kong"] = kong
            row["held$kong"] = kong + 1
            row["fed$kong"] = 5
            row["g${kong}0"] = kong
            val live = requireNotNull(read())
            assertEquals(kong, live["kong"])
            assertEquals(kong + 6, live["total$kong"])
            assertEquals(kong, live["gold$kong"])
        }
        row["pause"] = 2
        assertEquals(PageRules.HELD, read())
        row["pause"] = 0
        row["kong"] = 0
        row["held0"] = 0
        val loaded = requireNotNull(read())
        assertEquals(0, loaded["kong"])
        assertEquals(5, loaded["total0"])
    }
}
