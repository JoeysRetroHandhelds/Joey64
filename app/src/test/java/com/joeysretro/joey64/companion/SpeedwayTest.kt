package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SpeedwayTest {
    @Test fun waitForTheMatchingGridAfterLoadingOrChangingModes() {
        val spec = JSONObject(File("src/main/assets/companion/NICE.json").readText())
        val solo = PagePlan.of(spec)
        val grid = SpeedwayPlans(spec,solo)
        val one = 0x8011da28.toInt()
        val two = 0x80120e18.toInt()
        assertNull(grid.change(intArrayOf(2,one,0,0,0)))
        val split = requireNotNull(grid.change(intArrayOf(2,one,two,0,0)))
        assertTrue("x9" in split.names && "x10" !in split.names)
        assertEquals(0x12158e,split.rows[split.names.indexOf("lap")*PagePlan.STRIDE])
        assertNull(grid.change(IntArray(split.names.size+2)))
        assertSame(grid.probe,grid.change(null))
        assertNull(grid.change(intArrayOf(1,0,two,0,0)))
        assertSame(solo,grid.change(intArrayOf(1,one,two,0,0)))
        assertTrue("x19" in solo.names)
    }

    @Test fun onlyTheLiveCircuitCanUseItsMapAndLapLimit() {
        val spec = JSONObject(File("src/main/assets/companion/NICE.json").readText())
        val courses = spec.getJSONObject("courseArt")
        val counts = spec.getJSONObject("coursePoints")
        val plan=PagePlan.of(spec)
        val slot=(plan.names.size+2)*PagePlan.STRIDE
        assertEquals(7,plan.rows[slot+4])
        assertEquals(plan.names.indexOf("pointCount")+1,plan.rows[slot+5])
        assertEquals((0..23).toSet(),courses.keys().asSequence().map { courses.getInt(it) }.toSet())
        val names = listOf("courseID","lap","lapLimit","pointCount")
        fun live(course:Int,lap:Int,last:Int,n:Int) =
            PageRules.values(spec,names,intArrayOf(course,lap,last,n),emptySet())
        for (hash in courses.keys()) {
            val course=courses.getInt(hash)
            val points=counts.getInt(hash)
            assertTrue(points in 60..206)
            spec.getJSONArray("route").put(1,points)
            spec.put("decodedCourse",course)
            for (last in listOf(4,6,8,10,30,40,50,200,208)) {
                assertNotNull(live(course,last,last,points))
                assertNull(live(course,last+1,last,points))
                assertNull(live(course,1,last,points-1))
            }
            for (other in 0..23) if (other!=course) assertNull(live(other,1,6,points))
        }
    }
}
