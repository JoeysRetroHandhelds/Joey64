package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ClancerTest {
    @Test fun gemBitsCrossHalfwordsAndSkipInterludes() {
        for (scene in listOf(2,15,16,31,32,47,49,54,56,59)) {
            val rooms = JSONObject().put(scene.toString(), JSONObject().put("stage",123).put("room",7))
            val row = mutableMapOf("scene" to scene,"room" to 7)
            for (word in 0..3) row["gems$word"] = 65535
            val key = "gems${scene/16}"
            row[key] = 65535 xor (1 shl (scene%16))
            Clancer.select(rooms,row)
            assertEquals(0,row["goldGem"])
            assertEquals(123,row["stage"])
            row[key] = 1 shl (scene%16)
            Clancer.select(rooms,row)
            assertEquals(1,row["goldGem"])
        }
    }

    @Test fun staleRoomAndMissingStageAreRejected() {
        val rooms = JSONObject().put("54",JSONObject().put("stage",123).put("room",7))
        val row = mutableMapOf("scene" to 54,"room" to 8,"gems3" to 0)
        assertThrows(IllegalArgumentException::class.java) { Clancer.select(rooms,row) }
        row["scene"] = 55
        row["room"] = 7
        assertThrows(IllegalArgumentException::class.java) { Clancer.select(rooms,row) }
    }
}
