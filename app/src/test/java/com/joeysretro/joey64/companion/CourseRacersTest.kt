package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

class CourseRacersTest {
    @Test fun activeSlotsUseEachCartridgesList() {
        for (code in listOf("NDYE", "NDYP", "NDYJ")) {
            val base = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val sums = base.optJSONObject("copies")?.keys()?.asSequence()?.toList().orEmpty() + base.getString("sha256")
            for (sum in sums) {
                val profile = requireNotNull(PageCopies.select(base, sum))
                val p = PagePlan.of(profile)
                val count = p.names.indexOf("racers")
                val address = p.rows[p.names.indexOf("driver")*PagePlan.STRIDE]
                for (slot in 0..7) for (key in listOf("port", "character", "kartX", "kartZ")) {
                    val index = p.names.indexOf("$key$slot")
                    assertTrue(count in 0 until index)
                    val at = index * PagePlan.STRIDE
                    assertEquals(address, p.rows[at])
                    assertEquals(count, p.rows[at+5])
                    assertEquals(slot+1, p.rows[at+6])
                    assertEquals(0, p.rows[at+7])
                    assertEquals(slot*4, p.rows[at+9])
                }
            }
        }
    }

    @Test fun projectedPositionsIncludeTheBankBeyondTheRoad() {
        val v = mapOf("kind" to 0, "course" to 3, "racers" to 1, "port0" to 0, "character0" to 9,
            "kartX0" to 1633.589f.toBits(), "kartZ0" to 5563.914f.toBits())
        val p = CourseRacers.positions(v,48,60,false).single()
        assertEquals(597.87f,p.x,.02f)
        assertEquals(58.37f,p.y,.02f)
        val reverse = v + mapOf("kartX0" to 800.565f.toBits(), "kartZ0" to 6125.631f.toBits())
        val q = CourseRacers.positions(reverse,48,60,true).single()
        assertEquals(213.85f,q.x,.02f)
        assertEquals(114.6f,q.y,.02f)
        for (kind in 1..255) assertTrue(CourseRacers.positions(v + ("kind" to kind),48,60,false).isEmpty())
        val tracks = mapOf("tracks" to 1, "trial" to 0, "magic" to 4)
        assertTrue(CourseRacers.mirrored(tracks))
        assertFalse(CourseRacers.mirrored(tracks + ("trial" to 1)))
        assertTrue(CourseRacers.mirrored(mapOf("adventureTwo" to 1)))
    }

    @Test fun crowdedStartKeepsEveryAnchorAndSeparatesThePortraits() {
        val markers = List(8) { CourseRacers.Marker(if (it < 4) it else -1, it, 420f, 400f) }
        val fan = CourseRacers.arrange(markers)
        assertEquals(8,fan.size)
        for ((i,m) in fan.withIndex()) {
            assertEquals(420f,m.x,0f)
            assertEquals(400f,m.y,0f)
            for (other in fan.take(i)) {
                assertTrue(max(abs(m.cx-other.cx),abs(m.cy-other.cy)) >= (m.size+other.size)/2)
            }
        }
    }
}
