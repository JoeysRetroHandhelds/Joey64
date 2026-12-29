package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BoardGoodsTest {
    @Test fun bothFramesAndOnlyKnownCards() {
        val spec=JSONObject(File("src/debug/assets/companion/NGPJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("boardGoods",plan.title?.scene)
        val row=mutableMapOf("selected" to 0x28ad50,"left" to 0x28be40,"right" to 0x2c8940,
            "border" to 0x80291e78.toInt(),"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["selected"],read()?.get("selected"))
        row["border"]=0x80291848.toInt()
        assertEquals(row["border"],read()?.get("border"))
        for (k in listOf("left","right","selected","border")) {
            val v=row.getValue(k)
            row[k]=v-4
            assertNull(read())
            row[k]=v
        }
    }
}
