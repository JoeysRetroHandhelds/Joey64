package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RallyGarageTest {
    @Test fun tutorialFontMovesButPartNamesStayInPlace() {
        val spec = JSONObject(File("src/main/assets/companion/NL2E.json").readText())
        val chunks = spec.getJSONArray("chunks")
        assertEquals(2, spec.getInt("artCopies"))
        assertEquals(0x7fd7a0, chunks.getJSONArray(0).getInt(0))
        assertEquals(0x7fe138, chunks.getJSONArray(1).getInt(0))
        val size = chunks.getJSONArray(0).getInt(1)
        assertEquals(size, chunks.getJSONArray(1).getInt(1))
        val shared = (2 until chunks.length()).sumOf { chunks.getJSONArray(it).getInt(1) }
        assertEquals(shared, spec.getInt("artSharedTail"))
        val bank = ByteArray(size + shared) { it.toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(bank).joinToString("") { "%02x".format(it) }
        spec.put("artSha256", hash)
        val snapshot = ByteArray(size) + bank
        assertArrayEquals(bank, PageArtwork.verifiedBank(spec, snapshot))
        snapshot[snapshot.lastIndex]++
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, snapshot) }
    }
}
