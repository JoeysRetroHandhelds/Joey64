package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RallyRoadTest {
    @Test fun lapSkipsOverlapClosesOnceAndRejectsBrokenLinks() {
        val data = ByteBuffer.allocate(1024)
        fun address(i: Int) = 0x80025c00L.toInt()+i
        data.putInt(112,address(128)).putInt(116,address(312)).putInt(120,address(680)).putInt(124,3)
        for ((here,next) in listOf(128 to 312,312 to 128,496 to 128)) {
            data.putInt(here,address(next)).putInt(here+8,address(next)).putShort(here+20,2)
            data.putFloat(here+76,here.toFloat()).putFloat(here+116,here+1f)
        }
        val branches = mutableSetOf<Int>()
        val points = RallyRoad.lap(data,branches)
        assertEquals(setOf(5),branches)
        assertEquals(72,points.remaining())
        assertEquals(312f,points.getFloat(16),0f)
        assertEquals(points.getLong(0),points.getLong(32))
        data.putInt(312,address(312))
        assertThrows(IllegalArgumentException::class.java) { RallyRoad.lap(data,mutableSetOf()) }
        data.putInt(312,address(128)).putInt(136,address(1000))
        assertThrows(IllegalArgumentException::class.java) { RallyRoad.lap(data,mutableSetOf()) }
    }

    @Test fun mirrorsShareOnlyTheirOwnHeader() {
        val headers = JSONArray()
        repeat(5) { headers.put(JSONArray().put(it).put(1).put(2).put(3)) }
        val spec = JSONObject().put("rallyHeaders",headers)
        val row = mapOf("firstSection" to 2,"lastSection" to 1,"startX" to 2,"startY" to 3,"cars" to 20)
        for (id in -1..10) {
            val sample = row + ("course" to id)
            assertEquals(id==2 || id==7,RallyRoad.matches(spec,sample))
            assertFalse(RallyRoad.matches(spec,sample+("startY" to 4)))
            assertFalse(RallyRoad.matches(spec,sample+("cars" to 0)))
        }
    }
}
