package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NitroRingTest {
    @Test fun playerTwoChangesTheOpponentLabelAtTheSameAddress() {
        val spec = JSONObject(File("src/main/assets/companion/NA2J.json").readText())
        val cpu = ByteArray(16)
        val two = cpu.copyOf().also { it[12] = 2 }
        fun hash(bank: ByteArray) = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bank).joinToString("") { "%02x".format(it) }
        val variants = spec.getJSONObject("artVariants")
        assertEquals(0, variants.getInt(variants.keys().next()))
        spec.put("artSha256", hash(cpu))
        spec.put("artVariants", JSONObject().put(hash(two), 0))
        assertSame(cpu, PageArtwork.verifiedBank(spec, cpu))
        assertSame(two, PageArtwork.verifiedBank(spec, two))
        two[0] = 1
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, two) }
    }

    @Test fun spiritMetersClockAndRefereeMoveTogether() {
        val spec = JSONObject(File("src/main/assets/companion/NW2E.json").readText())
        val chunks = spec.getJSONArray("chunks")
        assertEquals(2, spec.getInt("artCopies"))
        assertEquals(36, chunks.length())
        assertFalse(spec.has("artVariants"))
        repeat(18) { i ->
            val first = chunks.getJSONArray(i)
            val moved = chunks.getJSONArray(i + 18)
            assertEquals(first.getInt(0) + 0x1e0, moved.getInt(0))
            assertEquals(first.getInt(1), moved.getInt(1))
        }
        val fields = spec.getJSONObject("fields")
        for (key in listOf("left", "right", "blue", "red")) {
            val row = fields.getJSONArray(key)
            assertEquals(row.getInt(2), row.getInt(3))
        }
    }
}
