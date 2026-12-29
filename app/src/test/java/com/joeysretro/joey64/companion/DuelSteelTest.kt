package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DuelSteelTest {
    @Test fun namesAndBothDigitsMustAgreeWithTheSelectedFight() {
        for ((tag, width) in listOf(12674 to 75, 34432 to 116, 42624 to 119, 33418 to 76)) {
            val spec = JSONObject(File("src/main/assets/companion/NMEE.json").readText())
            val art = spec.getJSONObject("matchArt")
            val pair = art.keys().asSequence().map { art.getJSONArray(it) }.single { it.getInt(0) == tag }
            val bytes = byteArrayOf(4, 3, 2, 1)
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            art.put(hash, pair)
            spec.put("artSharedTail", 0)
            assertArrayEquals(bytes, PageArtwork.verifiedBank(spec, ByteArray(12) + bytes))
            val left = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images").getJSONArray(0)
            assertEquals(width, left.getJSONArray(7).getInt(2))
            val names = PagePlan.of(spec).names
            val values = names.associateWith { 0 }.toMutableMap()
            val name = spec.getJSONArray("matchFields").getString(0)
            values[name] = tag
            values["mordosTag"] = 41617
            fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
            fun clock(slot: String) {
                values["tens$slot"] = 4
                values["ones$slot"] = 3
                values["tens${slot}Tile"] = 0x80203cfc.toInt()
                values["ones${slot}Tile"] = 0x80203cdc.toInt()
            }
            assertNull(page())
            clock("Alt")
            assertEquals(4, page()?.get("tens"))
            assertEquals(3, page()?.get("ones"))
            values[name] = 0
            assertNull(page())
            values[name] = tag
            clock("")
            assertNull(page())
            values["onesAltTile"] = 0
            assertNotNull(page())
            values["ones"] = 2
            assertNull(page())
        }
    }
}
