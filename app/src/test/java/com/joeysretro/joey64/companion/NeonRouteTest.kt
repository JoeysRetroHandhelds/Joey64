package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NeonRouteTest {
    @Test fun aMapCannotFollowThePlayerToADifferentCourse() {
        val spec = JSONObject(File("src/main/assets/companion/NRUE.json").readText())
        val names = PagePlan.of(spec).names
        val fields = spec.getJSONObject("fields")
        val raw = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec,names,names.map { raw.getValue(it) }.toIntArray(),emptySet())
        val courses = spec.getJSONObject("courseArt")
        for (key in courses.keys()) {
            val course = courses.getInt(key)
            raw["courseID"] = course
            for (i in 0..5) {
                raw["rank$i"] = i
                raw["x$i"] = 1800f.toBits()
                raw["z$i"] = (if (course==1183728011) -2779f else 1000f).toBits()
            }
            spec.put("decodedCourse", course)
            assertNotNull(page())
            raw["rank1"] = 0
            assertNull(page())
            raw["rank1"] = 1
            spec.put("decodedCourse", course+1)
            assertNull(page())
        }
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
