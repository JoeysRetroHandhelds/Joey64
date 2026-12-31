package com.joeysretro.joey64

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OldDriversTest {
    @get:Rule val tmp = TemporaryFolder()
    private val install = 1_800_000_000_000L
    private val listed = setOf("joey64-015/libvulkan_freedreno.so", "malisx2/libvulkan_malisx2.so")

    private fun put(path: String, text: String = "x", at: Long = install - 86_400_000) =
        File(tmp.root, path).apply { parentFile!!.mkdirs(); writeText(text); setLastModified(at) }
    private fun driver(path: String, stamp: Long = install - 86_400_000, at: Long = install - 86_400_000) {
        put(path, at = at); put("$path.stamp", stamp.toString(), at)
    }
    private fun left() = tmp.root.walk().filter { it.isFile }.map { it.relativeTo(tmp.root).invariantSeparatorsPath }.toSortedSet().toList()

    @Test fun onlyWhatIsNoLongerBundledGoes() {
        driver("armsx2/libvulkan_freedreno.so")
        driver("libvulkan_freedreno.so")
        driver("joey64-015/libvulkan_freedreno.so")
        put("joey64/libvulkan_freedreno.so.part.4711")
        put("user/0123456789/vulkan.so"); put("user/0123456789/info.json"); put("dev/libvulkan_freedreno.so")
        val gone = OldDrivers.tidy(tmp.root, listed, install)
        assertEquals(listOf("armsx2/libvulkan_freedreno.so", "libvulkan_freedreno.so"), gone.sorted())
        assertEquals(listOf("dev/libvulkan_freedreno.so", "joey64-015/libvulkan_freedreno.so", "joey64-015/libvulkan_freedreno.so.stamp",
            "user/0123456789/info.json", "user/0123456789/vulkan.so"), left())
        assertEquals(setOf("dev", "joey64-015", "user"), tmp.root.list()!!.toSet())
        assertTrue(OldDrivers.tidy(tmp.root, listed, install).isEmpty())
    }

    /** A game or the warm-up may be loading or copying it right now. */
    @Test fun whatThisVersionMadeStays() {
        driver("extra/libvulkan_x.so", stamp = install, at = install - 86_400_000)
        driver("other/libvulkan_y.so", at = install + 5_000)
        put("malisx2/libvulkan_malisx2.so.part.99", at = install + 5_000)
        val before = left()
        assertTrue(OldDrivers.tidy(tmp.root, listed, install).isEmpty())
        assertEquals(before, left())
    }

    @Test fun aListThatCannotBeReadDeletesNothing() {
        driver("armsx2/libvulkan_freedreno.so")
        assertTrue(OldDrivers.tidy(tmp.root, BundledDrivers.files("{}"), install).isEmpty())
        assertTrue(OldDrivers.tidy(tmp.root, BundledDrivers.files("not json"), install).isEmpty())
        assertEquals(2, left().size)
    }

    @Test fun everyDriverOfThisVersionIsListed() {
        val json = listOf(File("../devtools/drivers/bundled.json"), File("devtools/drivers/bundled.json")).first { it.exists() }.readText()
        val files = BundledDrivers.files(json)
        for (d in GpuRules.Driver.values()) d.asset?.let { assertTrue("$it is not in bundled.json: it would be deleted after every update", it in files) }
    }
}
