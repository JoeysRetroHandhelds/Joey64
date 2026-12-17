package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.RetroArchImport
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * StateFormat against real RetroArch Mupen64Plus-Next states: every `.state`, `.stateN` and `.state.auto` in
 * `JOEY64_RA_STATES` (RetroArch's states/Mupen64Plus-Next folder) is found by the import, unwraps to the core's
 * `M64+SAVE` data of a 1.x version at the size our core checks for (libretro.c retro_unserialize), keeps its ACHV
 * block, and wrapped again by Joey64 reads back byte for byte (so a state copied in and saved over goes back to
 * RetroArch the same). Skipped unless `JOEY64_RA_STATES` is set: the files are real states, not in the repo.
 */
class RealRaStatesCheck {
    @Test fun realRetroArchStatesRoundTrip() {
        val dir = System.getenv("JOEY64_RA_STATES")?.let(::File)
        assumeTrue("set JOEY64_RA_STATES", dir?.isDirectory == true)
        val report = StringBuilder()
        var n = 0
        for (f in dir!!.listFiles()!!.filter { Regex(""".+\.state(\d+|\.auto)?$""").matches(it.name) }.sortedBy { it.name }) {
            val bytes = f.readBytes()
            assertTrue("${f.name}: the import finds it", RetroArchImport.isN64State(bytes.inputStream().buffered()))
            val parts = StateFormat.read(bytes)
            assertNotNull("${f.name}: unwraps", parts)
            val info = FzSaves.stateInfo(parts!!.mem)
            assertNotNull("${f.name}: M64+SAVE", info)
            assertEquals("${f.name}: major version", 1, info!!.version ushr 16)
            assertTrue("${f.name}: ${parts.mem.size} bytes, under what the core needs",
                parts.mem.size >= FzSaves.stateSizeNeeded(info.version))
            val again = StateFormat.read(StateFormat.wrap(parts.mem, parts.achv, vru = parts.vru))!!
            assertArrayEquals(f.name, parts.mem, again.mem)
            assertArrayEquals(f.name, parts.achv, again.achv)
            report.append("${f.name}: v${Integer.toHexString(info.version)} ${parts.mem.size} bytes, ACHV ${parts.achv?.size ?: 0}\n")
            n++
        }
        println(report)
        println("$n RetroArch states read")
        assertTrue("no states in $dir", n > 0)
    }
}
