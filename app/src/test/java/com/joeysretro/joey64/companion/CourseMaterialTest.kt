package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CourseMaterialTest {
    private fun materials(code: String): Map<String, Int> {
        val banks = JSONObject(File("src/main/assets/companion/$code.json").readText()).getJSONArray("banks")
        return (0 until banks.length()).map { banks.getJSONObject(it) }
            .filter { it.has("mesh") }
            .associate { it.getJSONArray("mesh").getString(0) to it.getString("materials").toInt(16) }
    }

    @Test fun europeanCourseMeshesUseEuropeanMaterialBanks() {
        val us = materials("NSME")
        assertEquals(22, us.size)
        // All ten compressed material banks moved together. The course meshes moved separately.
        assertEquals(us.mapValues { it.value - 0x1edc0 }, materials("NSMP"))
    }
}
