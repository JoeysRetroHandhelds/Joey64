package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WreckDashTest {
    @Test fun bothRaceBanksFitTheNativeReadLimit() {
        val spec = JSONObject(File("src/main/assets/companion/NCDE.json").readText())
        val plan = PagePlan.of(spec)
        val ranges = plan.rows.toList().chunked(PagePlan.STRIDE).drop(plan.names.size).dropLast(requireNotNull(plan.title).requests.size / PagePlan.STRIDE)
        assertEquals(48, ranges.size)
        assertEquals(2, spec.getInt("artCopies"))
        val banks = ranges.chunked(24)
        assertEquals(11 * 512 + 10 * 128 + 12 * 64, banks.first().sumOf { it[2] })
        banks.first().zip(banks.last()).forEach { (city, hills) ->
            assertEquals(city[0] - 0x23200, hills[0])
            assertEquals(city[2], hills[2])
        }
    }
}
