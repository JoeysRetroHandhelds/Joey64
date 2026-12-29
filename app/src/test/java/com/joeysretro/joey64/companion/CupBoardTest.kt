package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CupBoardTest {
    @Test fun bothShieldsMustMoveTogetherAndResolveToKnownPictures() {
        val spec = JSONObject(File("src/main/assets/companion/N8WE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = PagePlan.of(spec).names
        val row = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        row.putAll(mapOf("homeA" to 36403, "homeB" to 34952, "homeC" to 31675,
            "awayA" to 35140, "awayB" to 17476, "awayC" to 17476))
        val pictures = setOf("flag36098470", "flag34328772")
        fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), pictures)
        assertNotNull(page())
        row["homePtr"] = 0x80360f80.toInt()
        assertNull(page())
        row["awayPtr"] = 0x8034c558.toInt()
        assertNotNull(page())
        row["awayC"] = 0
        assertNull(page())
        row["awayC"] = 17476
        row["homePtr"] = 0x80360d00.toInt()
        row["awayPtr"] = 0x8034c2d8.toInt()
        assertNull(page())
    }
}
