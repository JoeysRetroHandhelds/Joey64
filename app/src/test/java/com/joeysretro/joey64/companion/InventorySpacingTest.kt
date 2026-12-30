package com.joeysretro.joey64.companion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InventorySpacingTest {
    @Test fun ocarinaCountsFitBetweenRowsWithShadows() {
        for (code in listOf("CZLE", "CZLJ", "NZLP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            fun check(title: JSONArray, grid: JSONArray, quest: JSONArray) {
                val top = grid.getInt(2)
                val icon = grid.getInt(3)
                val pitch = grid.getInt(9)
                val rows = grid.getInt(6) / grid.getInt(7)
                val shadow = 5
                val largestCount = 46
                assertTrue(code, pitch > icon + largestCount + 2 * shadow)
                assertTrue(code, title.getInt(5) > 0 && quest.getInt(5) > 0)
                assertTrue(code, title.getInt(2) + title.getInt(3)/2 + shadow < top - icon/2)
                assertTrue(code, top + (rows-1)*pitch + icon/2 + shadow < quest.getInt(2) - quest.getInt(3)/2)
            }
            val page = spec.getJSONArray("page")
            val full = spec.getJSONObject("unmapped")
            val fallback = spec.getJSONArray("fallback")
            check(page.getJSONArray(4), page.getJSONArray(5), page.getJSONArray(6))
            check(full.getJSONArray("4"), full.getJSONArray("5"), full.getJSONArray("6"))
            check(fallback.getJSONArray(3), fallback.getJSONArray(4), fallback.getJSONArray(5))
        }
    }
}
