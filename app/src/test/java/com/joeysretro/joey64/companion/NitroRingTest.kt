package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NitroRingTest {
    @Test fun picturesAreFollowedWhereverTheMatchLoadedThem() {
        for (code in listOf("NW2E", "NW2P")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val chunks = spec.getJSONArray("chunks")
            assertEquals(18, chunks.length())
            repeat(18) { assertEquals("ptr", chunks.getJSONArray(it).getJSONArray(2).getString(0)) }
            val fields = spec.getJSONObject("fields")
            for (key in listOf("blue", "red")) {
                val row = fields.getJSONArray(key)
                assertEquals(row.getInt(2), row.getInt(3))
            }
            // The low bytes are who wrestles: any of them.
            val cpu = fields.getJSONArray("right")
            assertEquals(0x1000000 to 0x1ffffff, cpu.getInt(2) to cpu.getInt(3))
        }
    }
}
