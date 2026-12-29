package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LessonBoardTest {
    @Test fun capturedPawnAndStartMenu() {
        val spec = JSONObject(File("src/debug/assets/companion/NSHJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("lessonBoard", plan.title?.scene)
        val values = mutableMapOf("menu" to 0, "firstTo" to 27, "secondTo" to 27,
            "sq27" to 129, "check0" to 0x8001124c.toInt(), "check1" to 176)
        fun read() = PageRules.values(spec,plan.names,plan.names.map { values[it] ?: 0 }.toIntArray(),emptySet())
        assertEquals(129, read()!!["sq27"])
        values["menu"] = 1
        assertEquals(PageRules.HELD, read())
        values["menu"] = 0
        assertEquals(27, read()!!["secondTo"])
    }
}
