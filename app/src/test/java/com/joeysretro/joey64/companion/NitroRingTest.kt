package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NitroRingTest {
    @Test fun spiritMetersClockAndRefereeMoveTogether() {
        val spec = JSONObject(File("src/main/assets/companion/NW2E.json").readText())
        val chunks = spec.getJSONArray("chunks")
        assertEquals(2, spec.getInt("artCopies"))
        assertEquals(36, chunks.length())
        assertFalse(spec.has("artCopySha256"))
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
