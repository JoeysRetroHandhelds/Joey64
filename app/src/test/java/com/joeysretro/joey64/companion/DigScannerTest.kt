package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DigScannerTest {
    private val spec = JSONObject().put("scannerMaps",JSONArray().put(
        JSONArray("[15,8,2,123,-512,0,456]")))
    private fun sample() = mutableMapOf("map" to 0, "area" to 15, "mask" to 123, "layout" to 456,
        "flags" to 3, "cap" to 96, "hp" to 84, "px" to -1, "pz" to 512, "fog1" to 127)

    @Test fun negativeOriginAndByteBoundary() {
        val row = sample()
        DigScanner.locate(spec,row)
        assertEquals(0,row.getValue("column"))
        assertEquals(1,row.getValue("line"))
    }

    @Test fun rejectsStaleGridOrUnrevealedPlayer() {
        for ((key,value) in mapOf("area" to 16, "layout" to 457, "mask" to 124,
            "fog1" to 255, "px" to -513, "hp" to 97)) {
            assertThrows(IllegalArgumentException::class.java) {
                DigScanner.locate(spec,sample().apply { put(key,value) })
            }
        }
    }

    @Test fun noScannerNeedsNoGridOrRevealMask() {
        val row = mutableMapOf("flags" to 0, "cap" to 112, "hp" to 1)
        DigScanner.locate(JSONObject(),row)
        assertEquals(null,row["column"])
    }
}
