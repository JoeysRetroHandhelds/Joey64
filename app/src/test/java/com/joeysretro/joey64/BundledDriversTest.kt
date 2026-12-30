package com.joeysretro.joey64

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** The stats overlay's bundled driver names come from devtools/drivers/bundled.json (code audit 3, p7 L2). */
class BundledDriversTest {
    private val json = listOf(File("../devtools/drivers/bundled.json"), File("devtools/drivers/bundled.json"))
        .first { it.exists() }.readText()

    @Test fun everyBundledDriverHasAName() {
        val drivers = JSONObject(json).getJSONArray("drivers")
        for (i in 0 until drivers.length()) {
            val file = drivers.getJSONObject(i).getString("file")
            assertNotNull(file, BundledDrivers.shownName(json, file))
        }
        assertEquals("Joey64 Turnip 015", BundledDrivers.shownName(json, GpuRules.Driver.JOEY64.asset!!))
        assertEquals(1, (0 until drivers.length()).count { drivers.getJSONObject(it).getString("file").startsWith("joey64") })
        assertNotNull(BundledDrivers.shownName(json, "libvulkan_freedreno.so"))
        assertEquals("Joey64 Turnip 013", BundledDrivers.shownName(json, "joey64/libvulkan_freedreno.so"))
        assertEquals("Joey64 Turnip 009", BundledDrivers.shownName(json, "joey64-009/libvulkan_freedreno.so"))
        assertEquals("malisx2 0.8.1 (Joey64 build 2)", BundledDrivers.shownName(json, GpuRules.Driver.MALISX2.asset!!))
        assertNull(BundledDrivers.shownName(json, "faux123/libvulkan_freedreno.so"))
    }

    @Test fun anUnknownFileOrABrokenListHasNone() {
        assertNull(BundledDrivers.shownName(json, "other.so"))
        assertNull(BundledDrivers.shownName("", "libvulkan_freedreno.so"))
        assertNull(BundledDrivers.shownName("{}", "libvulkan_freedreno.so"))
    }
}
