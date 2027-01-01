package com.joeysretro.joey64.companion

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StoneGateTest {
    @Test fun everyFighterHasANameAndBothBarsAreTheGamesOwn() {
        for (code in listOf("NWAE", "NWAP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
            val keys = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            val fields = spec.getJSONObject("fields")
            for (side in listOf("duelA", "duelB")) {
                val range = fields.getJSONArray(side)
                for (id in range.getInt(2)..range.getInt(3)) assertTrue("name$id" in keys)
            }
            for (digit in 0..9) assertTrue("$digit" in keys)
            // The bar's width only counts while that slot draws the green bar.
            for (side in listOf("A", "B")) {
                assertEquals(116, fields.getJSONArray("bar$side").getInt(3))
                val green = fields.getJSONArray("green$side")
                assertEquals(0x800ea640.toInt(), green.getInt(2))
                assertEquals(0x800ea640.toInt(), green.getInt(3))
                assertEquals(fields.getJSONArray("bar$side").getString(0).toInt(16) + 8, green.getString(0).toInt(16))
            }
        }
    }

    @Test fun aPictureKeepsOnlyTheAskedPixels() {
        // Two clear, colour 5 twice, colour 9 once, colour 7 four times.
        val coded = byteArrayOf(2, 0x45, 0x89.toByte(), 0xc4.toByte(), 7)
        val rom = ByteBuffer.wrap(coded + ByteArray(600) { 3 })
        fun bank(skip: Int, size: Int) = JSONObject(
            "{\"pictures\":[[\"0\",5,5,$skip,$size]],\"palettes\":[\"5\"]}")
        val never = { _: Int, _: Int, _: Int -> error("not packed") }
        val whole = StoneGate.decode(rom, bank(0, 9), never).array()
        assertEquals(16 + 512, whole.size)
        assertEquals(listOf(0, 0, 5, 5, 9, 7, 7, 7, 7, 0), whole.take(10).map { it.toInt() })
        assertTrue(whole.drop(16).all { it.toInt() == 3 })
        val part = StoneGate.decode(rom, bank(3, 4), never).array()
        assertEquals(listOf(5, 9, 7, 7), part.take(4).map { it.toInt() })
        assertThrows(java.nio.BufferUnderflowException::class.java) { StoneGate.decode(rom, bank(0, 10), never) }
    }
}
