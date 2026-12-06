package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Queue 5k: the checks a picked driver zip goes through, with the approved words (mockup drivers5k screens 4-5). */
class UserDriversTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, s) in files) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun check(name: String, bytes: ByteArray, sdk: Int = 34): Any =
        UserDrivers.check(com.joeysretro.joey64.TestWords, name, bytes.size.toLong(), ByteArrayInputStream(bytes), tmp.newFolder(), sdk)

    private fun why(r: Any) = (r as UserDrivers.Result.Bad).why

    private val meta = """{"name":"Turnip v26.0.0","driverVersion":"Mesa 26.0.0","author":"K11MCH1","minApi":30,"libraryName":"libvulkan_freedreno.so"}"""

    @Test fun aGoodZipPasses() {
        val r = check("turnip_v26.0.0_R8.zip", zip("meta.json" to meta, "libvulkan_freedreno.so" to "ELF"))
        assertTrue(r !is UserDrivers.Result)
    }

    @Test fun aSystemDriverNameIsKeptUnderAnother() {
        val dir = tmp.newFolder()
        val qc = meta.replace("libvulkan_freedreno.so", "vulkan.adreno.so")
        val r = UserDrivers.check(com.joeysretro.joey64.TestWords, "k819.zip", 0, ByteArrayInputStream(zip("meta.json" to qc, "vulkan.adreno.so" to "ELF", "notadreno_utils.so" to "x")), dir, 34)
        assertTrue(r !is UserDrivers.Result)
        assertTrue(java.io.File(dir, UserDrivers.RENAMED).isFile)
        assertTrue(!java.io.File(dir, "vulkan.adreno.so").exists())
        assertTrue(java.io.File(dir, "notadreno_utils.so").isFile)
        val m = org.json.JSONObject(java.io.File(dir, "meta.json").readText())
        assertEquals(UserDrivers.RENAMED, m.getString("libraryName"))
        assertEquals("vulkan.adreno.so", m.getString("originalLibraryName"))
        assertTrue(UserDrivers.clashes("libvulkan.so") && UserDrivers.clashes("vulkan.adreno.so"))
        assertTrue(!UserDrivers.clashes("libvulkan_freedreno.so") && !UserDrivers.clashes(UserDrivers.RENAMED))
    }

    @Test fun eachReasonHasItsWords() {
        assertEquals("<b>turnip_v26.7z</b> isn't a .zip file.", why(check("turnip_v26.7z", zip("meta.json" to meta))))
        assertTrue(why(check("turnip_v26.zip", zip("libvulkan_freedreno.so" to "ELF"))).startsWith("<b>turnip_v26.zip</b> has no meta.json."))
        assertEquals("Its meta.json can't be read.", why(check("a.zip", zip("meta.json" to "{not json", "x.so" to "ELF"))))
        assertEquals("Its meta.json names <b>libvulkan_freedreno.so</b>, which isn't in the zip.", why(check("a.zip", zip("meta.json" to meta))))
        assertEquals("It has a file that would unpack outside its folder, so Joey64 won't open it.",
            why(check("a.zip", zip("../evil.so" to "x", "meta.json" to meta))))
        assertEquals("It needs Android 13 (meta.json minApi 33). This device has Android 12.",
            why(check("a.zip", zip("meta.json" to meta.replace("\"minApi\":30", "\"minApi\":33"), "libvulkan_freedreno.so" to "ELF"), sdk = 31)))
        assertEquals("It's over 64 MB, too big for a GPU driver.",
            why(UserDrivers.check(com.joeysretro.joey64.TestWords, "a.zip", UserDrivers.MAX_ZIP + 1, ByteArrayInputStream(ByteArray(0)), tmp.newFolder(), 34)))
    }
}
