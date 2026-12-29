package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RingClockTest {
    private fun catalog(code: String): JSONObject {
        val file = listOf("debug", "main").map { File("src/$it/assets/companion/$code.json") }.single { it.exists() }
        return JSONObject(file.readText())
    }

    @Test fun mixedStrideAndFullAddresses() {
        val spec = catalog("NVPJ")
        val plan = PagePlan.of(spec)
        assertEquals(240, plan.title?.height)
        val allowed = spec.getJSONObject("allowed")
        val fields = spec.getJSONObject("fields")
        val row = fields.keys().asSequence().associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun read() = PageRules.values(spec, plan.names, plan.names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        val ptr = listOf(0x2a0088,0x29ffe8,0x29ff48,0x29fe78,0x29fda8,0x29fcd8,0x29fc08,0x29fb38,0x29fa68,0x29f998)
        for ((digit,offset) in ptr.withIndex()) {
            val address = Int.MIN_VALUE + offset
            row["second"] = address
            assertNotNull(read())
            assertEquals(digit, TourRing.digit(allowed,"second",address))
        }
        row["second"] = Int.MIN_VALUE + 0x29ff49
        assertNull(read())
        row["second"] = Int.MIN_VALUE + ptr.first()
        row["tenSeconds"] = Int.MIN_VALUE + ptr[6]
        assertNull(read())
        row["tenSeconds"] = Int.MIN_VALUE + ptr.first()
        row["frozen"] = 1
        assertNull(read())
        row["pauseMenu"] = 1
        assertEquals(PageRules.HELD,read())
        row["frozen"] = 0
        assertNull(read())
        row["pauseMenu"] = 0
        row["cmd0"] = 0
        assertNull(read())
    }

    @Test fun originalClockAndRevisionStayInDigitOrder() {
        val catalog = catalog("NWNE")
        val sums = catalog.getJSONObject("copies").keys().asSequence().toList() + catalog.getString("sha256")
        for (sum in sums) {
            val spec = requireNotNull(PageCopies.select(catalog,sum))
            assertEquals(144, PagePlan.of(spec).title?.height)
            val colon = spec.getJSONObject("fields").getJSONArray("colon").getInt(2)
            val allowed = spec.getJSONObject("allowed")
            for (digit in 0..9) assertEquals(digit, TourRing.digit(allowed,"second",colon + (10-digit)*160))
        }
    }
}
