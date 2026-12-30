package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SnowRunJapanTest {
    @Test fun titleAndSpeedUnitsFollowTheCartridge() {
        for (code in listOf("NSBE","NSBJ")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            val mark = requireNotNull(plan.title)
            assertEquals("snowRun",mark.scene)
            val metric = code == "NSBJ"
            assertEquals(if (metric) 512 else 500,mark.width)
            val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
            val keys = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            assertEquals(metric,"k" in keys)
            assertEquals(!metric,"m" in keys)
            assertEquals(if (metric) 36 else 22,SnowRun.speed(10f.toBits(),metric))
        }
        assertEquals(88,SnowRun.speed(1103409604,true))
    }
}
