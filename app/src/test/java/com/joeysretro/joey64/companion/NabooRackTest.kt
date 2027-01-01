package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NabooRackTest {
    @Test fun twoCampRoutesShareAHeadingButKeepSeparateCharts() {
        assertEquals((0..17).toSet(),(1..19).map(NabooRack::titleIndex).toSet())
        assertEquals(NabooRack.titleIndex(12),NabooRack.titleIndex(13))
        for (code in listOf("NNAE","NNAP")) {
            val spec=JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan=PagePlan.of(spec)
            assertEquals(19,spec.getJSONObject("cartridge").getJSONArray("banks").length())
            assertEquals(328,plan.rows[plan.names.indexOf("reserve")*PagePlan.STRIDE+9])
            assertEquals(19,spec.getJSONObject("fields").getJSONArray("mission").getInt(3))
            assertFalse(PageRows.paused(spec,mapOf("pause" to 0)))
            assertTrue(PageRows.paused(spec,mapOf("pause" to 5)))
            assertTrue(PageRows.paused(spec,mapOf("pause" to 7)))
        }
    }

    @Test fun firstVisibleOrderAndWeaponFollowTheLiveFlags() {
        assertEquals(92,NabooRack.objective(0x5c5d0000,2))
        assertEquals(93,NabooRack.objective(0x5c5d0000,1))
        assertEquals(128,NabooRack.objective(0x7d7e7f80,7))
        assertEquals(134,NabooRack.objective(0x85860000.toInt(),1))
        assertNull(NabooRack.objective(0x5c5d0000,3))
        assertEquals(40,NabooRack.weapon(2,0))
        assertEquals(41,NabooRack.weapon(2,6))
        assertEquals(43,NabooRack.weapon(5,0))
        assertEquals(46,NabooRack.weapon(5,56))
        assertNull(NabooRack.weapon(7,0))
        assertNull(NabooRack.ammunition(1,69,69))
        assertNull(NabooRack.ammunition(5,11,10))
        assertEquals(10,NabooRack.ammunition(5,10,10))
        assertEquals(0,NabooRack.ammunition(2,0,6))
    }
}
