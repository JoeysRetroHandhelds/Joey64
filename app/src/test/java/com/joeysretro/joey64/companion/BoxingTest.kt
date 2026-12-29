package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BoxingTest {
    @Test fun theLiveNameCanBeShorterThanThePriorOpponent() {
        val spec = JSONObject(File("src/main/assets/companion/N22E.json").readText())
        val source = java.nio.ByteBuffer.allocate(58392)
        source.put(58368, 65.toByte())
        source.put(58370, 66.toByte())
        source.put(58380, 67.toByte())
        PageCaptions.prepare(source, spec)
        for (key in spec.getJSONArray("captions").getJSONObject(0).getJSONObject("entries").keys()) {
            val row = mapOf("leftWord" to key.toInt())
            assertEquals("A", PageCaptions.value(spec, 0, row))
            assertEquals("C", PageCaptions.value(spec, 1, row))
        }
    }

    @Test fun theSharedFontIsPartOfEveryPortraitCheck() {
        val expected = ByteArray(12) { it.toByte() }
        val digest = MessageDigest.getInstance("SHA-256").digest(expected).joinToString("") { "%02x".format(it) }
        val spec = JSONObject().put("artCopies", 2).put("artSharedTail", 4).put("artSha256", digest)
        val data = ByteArray(8) + expected
        assertArrayEquals(expected, PageArtwork.verifiedBank(spec, data))
        data[data.lastIndex] = 0
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, data) }
    }

    @Test fun bothBoxingProfilesStayWithinHostLimitsAndRejectStaleNames() {
        for (code in listOf("NRDE","N22E")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val chunks = spec.getJSONArray("chunks")
            assertTrue(chunks.length() <= 48)
            assertTrue((0 until chunks.length()).sumOf { chunks.getJSONArray(it).getInt(1) } <= 96*1024)
            val fields = spec.getJSONObject("fields")
            val names = fields.keys().asSequence().toList()
            val values = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
            val keys = spec.getJSONArray("matchFields")
            val pairs = spec.getJSONObject("matchArt")
            fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
            for (key in pairs.keys()) {
                val pair = pairs.getJSONArray(key)
                spec.put("decodedTeams", pair)
                repeat(2) { values[keys.getString(it)] = pair.getInt(it) }
                assertNotNull(page())
                values[keys.getString(0)] = pair.getInt(0) xor 1
                assertNull(page())
            }
        }
    }
}
