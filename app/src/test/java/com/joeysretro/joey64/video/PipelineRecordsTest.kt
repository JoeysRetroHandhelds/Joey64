package com.joeysretro.joey64.video

import com.joeysretro.joey64.GpuRules.Family
import com.joeysretro.joey64.GpuRules.Vendor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The per-game pipeline records' feed: class names, the index, the wanted games and the warm-up key's stamp. */
class PipelineRecordsTest {
    private val a740 = Family(Vendor.ADRENO, 740, "Adreno 740")
    private val g615 = Family(Vendor.MALI, 615, "Mali-G615")
    private val md5a = "0123456789abcdef0123456789abcdef"
    private val md5b = "fedcba9876543210fedcba9876543210"

    @Test fun classHasNoCoreBuild() {
        // The core writes programs by name tag, so lists outlive core builds: the class is scheme, driver, GPU and scale.
        assertEquals("s1-joey64-adreno740-1x", PipelineRecords.gpuClass("joey64", a740, ResStep.NATIVE))
        assertEquals("s1-malisx2-mali615-4x", PipelineRecords.gpuClass("malisx2", g615, ResStep.of("4")!!))
        assertEquals("s1-system-adreno740-1x2", PipelineRecords.gpuClass("system", a740, ResStep.of("1.5")!!))
    }

    @Test fun gameKeyIsTheCoresListName() {
        assertEquals("03571182892fd06d", PipelineRecords.gameKey("03571182-892FD06D-45"))
        assertNull(PipelineRecords.gameKey("0357118-892fd06d-45"))
        assertNull(PipelineRecords.gameKey("zz571182-892fd06d-45"))
        assertNull(PipelineRecords.gameKey(null))
    }

    @Test fun indexKeepsOnlyWellFormedEntriesOfThisScheme() {
        val text = """{"scheme":1,"games":{
            "03571182892fd06d":{"s1-joey64-adreno740-1x":"$md5a","s1-malisx2-mali615-1x":"${md5b.uppercase()}","../x":"$md5a","s1-joey64-adreno740-1x-bad":"$md5a"},
            "05f2807d615555aa":{"s1-joey64-adreno740-1x":"not an md5"},
            "../../etc":{"s1-joey64-adreno740-1x":"$md5a"}}}"""
        val idx = PipelineRecords.parseIndex(text)
        assertEquals(setOf("03571182892fd06d"), idx.keys)
        assertEquals(mapOf("s1-joey64-adreno740-1x" to md5a, "s1-malisx2-mali615-1x" to md5b), idx["03571182892fd06d"])
        // Another scheme (records this app can't read right), or a damaged file: no lists.
        assertTrue(PipelineRecords.parseIndex(text.replace("\"scheme\":1", "\"scheme\":2")).isEmpty())
        assertTrue(PipelineRecords.parseIndex("{\"games\":{}}").isEmpty())
        assertTrue(PipelineRecords.parseIndex("{\"scheme\":1,\"games\":{\"03571182892f").isEmpty())
    }

    @Test fun wantedIsTheLibrarysGamesWithLists() {
        val idx = mapOf("03571182892fd06d" to mapOf("s1-joey64-adreno740-1x" to md5a),
            "05f2807d615555aa" to mapOf("s1-joey64-adreno740-1x" to md5b))
        val keys = listOf("05F2807D-615555AA-45", "03571182-892FD06D-50", "03571182-892FD06D-45", "11111111-22222222-45", null)
        assertEquals(listOf("03571182892fd06d", "05f2807d615555aa"), PipelineRecords.wanted(idx, keys))
        assertEquals(emptyList<String>(), PipelineRecords.wanted(emptyMap(), keys))
    }

    @Test fun stampMovesWithTheListsNotWithOtherGames() {
        val idx = mapOf("03571182892fd06d" to mapOf("s1-joey64-adreno740-1x" to md5a))
        val one = PipelineRecords.stampOf(idx, listOf("03571182892fd06d"))
        assertEquals("0", PipelineRecords.stampOf(idx, emptyList()))
        assertEquals(one, PipelineRecords.stampOf(idx, listOf("03571182892fd06d")))
        // A list recorded again (new md5) warms again.
        assertNotEquals(one, PipelineRecords.stampOf(mapOf("03571182892fd06d" to mapOf("s1-joey64-adreno740-1x" to md5b)), listOf("03571182892fd06d")))
        // A class added for another GPU changes it too (cheap: one rerun of the warm-up).
        assertNotEquals(one, PipelineRecords.stampOf(mapOf("03571182892fd06d" to mapOf("s1-joey64-adreno740-1x" to md5a, "s1-system-adreno830-1x" to md5b)), listOf("03571182892fd06d")))
        // Order of the classes in the file doesn't matter.
        val two = mapOf("03571182892fd06d" to linkedMapOf("s1-b-adreno1-1x" to md5a, "s1-a-adreno1-1x" to md5b))
        val twoR = mapOf("03571182892fd06d" to linkedMapOf("s1-a-adreno1-1x" to md5b, "s1-b-adreno1-1x" to md5a))
        assertEquals(PipelineRecords.stampOf(two, listOf("03571182892fd06d")), PipelineRecords.stampOf(twoR, listOf("03571182892fd06d")))
    }

    @Test fun md5IsLowerHex() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", PipelineRecords.md5(ByteArray(0)))
    }
}
