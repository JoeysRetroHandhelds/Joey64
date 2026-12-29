package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TowerRaceTest {
    @Test fun relocatedRacersNeedTheCompleteRosterAndLapTiles() {
        val spec = JSONObject(File("src/main/assets/companion/NWBE.json").readText())
        val chunks = spec.getJSONArray("chunks")
        val half = chunks.length() / 2
        assertEquals(2, spec.getInt("artCopies"))
        assertEquals(1, spec.getJSONArray("artCopySha256").length())
        var size = 0
        repeat(half) { i ->
            val first = chunks.getJSONArray(i)
            val second = chunks.getJSONArray(i + half)
            assertEquals(first.getInt(0) - 0xb50, second.getInt(0))
            assertEquals(first.getInt(1), second.getInt(1))
            size += first.getInt(1)
        }
        assertEquals(8 * (512 + 2048) + 3 * 64, size)
        fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        val first = ByteArray(size) { 1 }
        val second = ByteArray(size) { 2 }
        spec.put("artSha256", digest(first))
        spec.put("artCopySha256", JSONArray().put(digest(second)))
        assertArrayEquals(first, PageArtwork.verifiedBank(spec, first + ByteArray(size)))
        assertArrayEquals(second, PageArtwork.verifiedBank(spec, ByteArray(size) + second))
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, second + first) }
        second[second.lastIndex] = 0
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, ByteArray(size) + second) }
    }
}
