package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BlitzBadgeTest {
    @Test fun bothClubsUseTheirOwnBadgeAndCartridgeAbbreviation() {
        val spec = JSONObject(File("src/main/assets/companion/NSZE.json").readText())
        val rom = ByteArray(0x11a400)
        val keys = mutableSetOf<String>()
        repeat(31) { i ->
            val offset = spec.getJSONArray("clubOffsets").getInt(i)
            assertEquals(0x119750 + 100*i, offset)
            (if (i == 17) "N.E" else "T$i").toByteArray().copyInto(rom, offset)
            val bank = spec.getJSONArray("banks").getJSONObject(i + 2)
            val image = bank.getJSONArray("images").getJSONArray(0)
            assertEquals("badge$i", image.getString(0))
            keys.add(image.getString(0))
        }
        PageArtwork.words(spec, "words", rom)
        val ops = spec.getJSONObject("compute")
        assertEquals("home", ops.getJSONArray("leftClub").getString(1))
        assertEquals("away", ops.getJSONArray("rightClub").getString(1))
        assertEquals("N.E", ops.getJSONArray("rightClub").getJSONObject(2).getString("17"))
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val row = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), keys)
        row["away"] = 19
        assertNotNull(page())
        row["home"] = 29
        row["away"] = 1
        assertNotNull(page())
        keys.remove("badge29")
        assertNull(page())
    }
}
