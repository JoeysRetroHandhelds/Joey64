package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PoleGridTest {
    @Test fun melbourneDrawsAllCarsAndTheSelectedDriverLast() {
        val spec = JSONObject(File("src/main/assets/companion/NHGE.json").readText())
        assertEquals(2,spec.getJSONObject("fields").getJSONArray("driver").getInt(3))
        for (driver in 0..2) {
            val order = (21 downTo 0).map { PoleGrid.carIndex(it,driver) }
            assertEquals((0..21).toList(),order.sorted())
            assertEquals(driver,order.last())
            for (flag in listOf(1,Int.MIN_VALUE,2)) {
                val row = PageRules.values(spec,listOf("driver","active"),intArrayOf(driver,flag),emptySet())
                assertEquals(flag==(if (driver==1) Int.MIN_VALUE else 1), row!=null)
            }
        }
    }
}
