package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class IronGateTest {
    @Test fun onlyAnIntactCopyMaySupplyTheHud() {
        val data = ByteArray(16) { it.toByte() }
        val sum = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        val spec = JSONObject().put("artSha256", sum)
        assertSame(data, PageArtwork.verifiedBank(spec, data))
        spec.put("artCopies", 2)
        val damaged = data.clone().apply { this[0] = 42 }
        assertArrayEquals(data, PageArtwork.verifiedBank(spec, damaged + data))
        assertArrayEquals(data, PageArtwork.verifiedBank(spec, data + damaged))
        val other = data.clone().apply { this[15] = 42 }
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, damaged + other) }
    }

    @Test fun rejectMixedSelectionsAndReadHealthFromEachSlot() {
        val spec = JSONObject(File("src/main/assets/companion/NM4E.json").readText())
        val names = PagePlan.of(spec).names
        val fields = spec.getJSONObject("fields")
        val raw = names.associateWith { fields.optJSONArray(it)?.getInt(2) ?: 0 }.toMutableMap()
        val pictures = spec.getJSONObject("combine").keys().asSequence().toSet()
        fun page() = PageRules.values(spec, names, names.map { raw.getValue(it) }.toIntArray(), pictures)
        raw["leftEdge"] = 65455
        raw["rightEdge"] = 6
        for (fighter in 0..17) {
            val left = fighter
            val right = 17 - fighter
            raw["p1"] = left
            raw["selected"] = left
            raw["p2"] = right
            raw["opponent"] = right
            val row = requireNotNull(page())
            assertEquals(100, row["leftBar"])
            assertEquals(175, row["rightBar"])
            assertTrue("name$left" in pictures && "name$right" in pictures)
            raw["selected"] = (left + 1) % 18
            assertNull(page())
            raw["selected"] = left
            raw["opponent"] = (right + 1) % 18
            assertNull(page())
        }
        for (side in listOf("p1", "p2", "selected", "opponent")) assertEquals(17, fields.getJSONArray(side).getInt(3))
    }
}
