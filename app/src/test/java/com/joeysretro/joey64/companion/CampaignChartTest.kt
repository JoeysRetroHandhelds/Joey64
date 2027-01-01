package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CampaignChartTest {
    private val index = JSONObject().put("123", JSONArray(
        "[7,4,456,-6,-8,10,8,-4,6,1,1,2,0,8,-2]"
    ))
    private fun sample() = mutableMapOf("town1" to 123, "base2" to 456, "count" to 4,
        "px" to 2f.toBits(), "pz" to 0f.toBits())

    @Test fun cameraAndTownShareTheSameProjection() {
        val row = sample()
        CampaignChart.locate(index,row)
        assertEquals(7, row["level"])
        assertEquals(620f.toBits(), row["chartX"])
        assertEquals(540f.toBits(), row["chartZ"])
        assertEquals(row["chartX"], row["chartX2"])
        assertEquals(row["chartZ"], row["chartZ2"])
        assertEquals(2f.toBits(), row["px"])
    }

    @Test fun rejectPartialMapChanges() {
        for (key in listOf("count","base2")) {
            val row = sample()
            row[key] = row.getValue(key)+1
            assertThrows(IllegalArgumentException::class.java) { CampaignChart.locate(index,row) }
        }
    }
}
