package com.joeysretro.joey64.companion

import java.io.File
import java.nio.ByteBuffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SpeedwaySignTest {
    private val spec=JSONObject(File("src/main/assets/companion/NR3E.json").readText())

    @Test fun onlyMatchingTracksInPlayCanMoveThePointer() {
        val names=listOf("courseID","racePhase","x","z","paused")
        fun race(id:Int,phase:Int=8,x:Float=0f)=PageRules.values(spec,names,
            intArrayOf(id,phase,x.toRawBits(),0,0),emptySet())
        val ids=spec.getJSONObject("courseArt").let { table -> table.keys().asSequence().map(table::getInt).toSet() }
        assertEquals(3,ids.size)
        for (id in ids) {
            spec.put("decodedCourse",id)
            for (live in ids) assertEquals(id==live,race(live)!=null)
            assertNull(race(id,54))
            assertNull(race(id,1944))
            assertNull(race(id,x=Float.NaN))
            assertNull(race(id,x=1024f))
        }
    }

    @Test fun tallTrackUsesMoreRowsAndKeepsItsOrigin() {
        val pos=spec.getInt("speedwayTransform")
        val data=ByteBuffer.allocate(pos+16)
        data.put(pos-2048+6*32,1.toByte())
        data.position(pos)
        data.putFloat(100f).putFloat(-20f).putFloat(.125f).putFloat(.125f)
        spec.put("decodedCourse",.125f.toRawBits())
        SpeedwaySign.prepare(spec,data)
        val marker=spec.getJSONArray("page").getJSONArray(3)
        assertEquals(689,marker.getInt(1))
        assertEquals(654,marker.getInt(2))
        assertEquals(.6875,marker.getDouble(6),.00001)
        assertEquals(-.6875,marker.getDouble(7),.00001)
        assertEquals(55,spec.getJSONObject("combine").getJSONArray("track").getJSONArray(1).getInt(2))
        data.putFloat(pos+12,.25f)
        assertTrue(runCatching { SpeedwaySign.prepare(spec,data) }.isFailure)
    }
}
