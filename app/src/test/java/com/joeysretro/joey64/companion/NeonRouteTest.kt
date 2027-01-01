package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NeonRouteTest {
    @Test fun aMapCannotFollowThePlayerToADifferentCourse() {
        for (code in listOf("NRUE","NRUP")) checkCourses(code)
    }

    private fun checkCourses(code: String) {
        val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
        val names = PagePlan.of(spec).names
        val fields = spec.getJSONObject("fields")
        val raw = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec,names,names.map { raw.getValue(it) }.toIntArray(),emptySet())
        val courses = spec.getJSONObject("courseArt")
        assertEquals(22,courses.length())
        raw.putAll(mapOf("minX" to -2000,"maxX" to 8000,"minZ" to -7600,"maxZ" to 2500))
        for (key in courses.keys()) {
            val course = courses.getJSONArray(key).getInt(0)
            val mirror = courses.getJSONArray(key).getInt(1)
            raw["mirror"] = mirror
            spec.put("decodedMirror",mirror)
            raw["courseID"] = course
            for (i in 0..5) {
                raw["rank$i"] = i
                raw["x$i"] = 1800f.toBits()
                raw["z$i"] = (if (course==1183728011) -2779f else 1000f).toBits()
            }
            spec.put("decodedCourse", course)
            assertNotNull(page())
            raw["mirror"] = 1-mirror
            assertNull(page())
            raw["mirror"] = mirror
            raw["x0"] = 20000f.toBits()
            assertNull(page())
            raw["x0"] = 1800f.toBits()
            raw["rank1"] = 0
            assertNull(page())
            raw["rank1"] = 1
            spec.put("decodedCourse", course+1)
            assertNull(page())
        }
    }

    @Test fun fitTheLongerAxisAndReverseOnlyColumns() {
        val bounds = mutableMapOf("minX" to -100,"maxX" to 300,"minZ" to 100,"maxZ" to 300,"mirror" to 0)
        val normal = NeonRoute.Track(bounds)
        assertEquals(59f,normal.column(-100f),0f)
        assertEquals(3f,normal.column(300f),0f)
        assertEquals(18f,normal.line(100f),0f)
        bounds["mirror"] = 1
        val reverse = NeonRoute.Track(bounds)
        assertEquals(4f,reverse.column(-100f),0f)
        assertEquals(60f,reverse.column(300f),0f)
        assertEquals(18f,reverse.line(100f),0f)
        bounds["maxX"] = -100
        assertThrows(IllegalArgumentException::class.java) { NeonRoute.Track(bounds) }
    }

    @Test fun selectOnlyTheCopyWithTheMatchingMapAndCourseDigest() {
        val data = ByteArray(16) { it.toByte() }
        val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
        val spec = JSONObject().put("artSha256",hash).put("artCopies",2)
            .put("courseArt",JSONObject().put(hash,73))
        val other = data.clone().apply { this[15] = 0 }
        assertArrayEquals(data,PageArtwork.verifiedBank(spec,other+data))
        assertEquals(73,spec.getInt("decodedCourse"))
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec,other+other) }
    }
}
