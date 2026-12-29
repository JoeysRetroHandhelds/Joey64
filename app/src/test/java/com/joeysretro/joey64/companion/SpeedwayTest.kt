package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SpeedwayTest {
    @Test fun onlyTheLiveCircuitCanUseItsMapAndLapLimit() {
        val spec = JSONObject(File("src/main/assets/companion/NICE.json").readText())
        val courses = spec.getJSONObject("courseArt")
        val counts = spec.getJSONObject("coursePoints")
        val limits = mapOf(2150246728L to (119 to 6),2150217256L to (126 to 8),2150175728L to (96 to 10))
        assertEquals(3,courses.length())
        val names = listOf("courseID","lap")
        fun live(course:Long,lap:Int) =
            PageRules.values(spec,names,intArrayOf(course.toInt(),lap),emptySet())
        for (hash in courses.keys()) {
            val course = courses.getLong(hash)
            val (points,last) = limits.getValue(course)
            assertEquals(points,counts.getInt(hash))
            spec.put("decodedCourse",course.toInt())
            assertNotNull(live(course,last))
            assertNull(live(course,last+1))
            for (other in limits.keys-course) assertNull(live(other,1))
        }
    }
}
