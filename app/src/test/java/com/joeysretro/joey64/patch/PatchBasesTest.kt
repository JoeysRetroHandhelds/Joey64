package com.joeysretro.joey64.patch

import com.joeysretro.joey64.patch.RomPatch.About
import com.joeysretro.joey64.patch.RomPatch.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PatchBasesTest {
    private fun rom(name: String, folder: String = "n64", crc: String? = null) = PatchBases.Rom("uri/$folder/$name", folder, name, crc)
    private val roms = listOf(
        rom("Super Mario 64 (USA).z64", crc = "3CE60709"), rom("Super Mario 64 (Japan).zip", crc = "0000ABCD"),
        rom("Wave Race 64 - Kawasaki Jet Ski (Japan) (Rev 2) (Shindou Edition).z64"), rom("Banjo-Kazooie (USA).z64"),
        rom("Banjo-Kazooie (USA) (Rev 1).z64"), rom("Super Mario 64 (USA).z64", "backup", "3CE60709"),
    )
    private fun names(about: About, patch: String, folder: String = "n64", of: List<PatchBases.Rom> = roms) = PatchBases.of(about, patch, folder, of).map { it.folder + "/" + it.name }

    @Test fun bpsGoesByChecksum() {
        assertEquals(listOf("n64/Super Mario 64 (USA).z64", "backup/Super Mario 64 (USA).z64"), names(About(Kind.BPS, 0x3CE60709L), "Star Road.bps"))
        assertEquals("from any folder", "backup/Super Mario 64 (USA).z64", names(About(Kind.BPS, 0x3CE60709L), "Star Road.bps", "backup").first())
        assertEquals("leading zeros", listOf("n64/Super Mario 64 (Japan).zip"), names(About(Kind.BPS, 0xABCDL), "x.bps"))
        assertEquals(emptyList<String>(), names(About(Kind.BPS, 1), "Super Mario 64 (USA).bps"))
    }

    @Test fun xdeltaTriesTheLikeliestFirst() {
        val a = About(Kind.XDELTA, source = "J2.n64", checked = true)
        assertEquals("n64/Wave Race 64 - Kawasaki Jet Ski (Japan) (Rev 2) (Shindou Edition).z64", names(a, "[2025.04.28] Wave Race 64 (USA) (Rev B) (Shindou Edition).xdelta").first())
        assertEquals("all of its folder are tried, none of another", 5, names(a, "Star Road.xdelta").size)
        assertEquals("the name in the patch", "n64/Banjo-Kazooie (USA) (Rev 1).z64", names(About(Kind.XDELTA, source = "Banjo-Kazooie (USA) (Rev 1).z64", checked = true), "Hack.xdelta").first())
        assertEquals(PatchBases.MAX_TRIES, names(a, "x.xdelta", of = List(40) { rom("Game $it.z64") }).size)
    }

    @Test fun ipsNeedsAName() {
        val a = About(Kind.IPS)
        assertEquals(listOf("n64/Super Mario 64 (USA).z64"), names(a, "super mario 64 (usa).ips"))
        assertEquals("the longest", listOf("n64/Banjo-Kazooie (USA) (Rev 1).z64"), names(a, "Banjo-Kazooie (USA) (Rev 1) 60fps.ips"))
        assertEquals(emptyList<String>(), names(a, "Star Road.ips"))
        assertEquals("not even the only ROM there", emptyList<String>(), names(a, "Star Road.ips", "backup"))
    }

    @Test fun xdeltaWithoutChecksumsNeedsAName() {
        assertEquals(emptyList<String>(), names(About(Kind.XDELTA, source = "J2.n64"), "Star Road.xdelta"))
        assertEquals(emptyList<String>(), names(About(Kind.XDELTA), "Star Road.xdelta", "backup"))
        assertEquals(listOf("n64/Super Mario 64 (USA).z64"), names(About(Kind.XDELTA), "Super Mario 64 (USA) - Star Road.xdelta"))
        assertEquals("the name in the patch", listOf("n64/Banjo-Kazooie (USA) (Rev 1).z64"), names(About(Kind.XDELTA, source = "Banjo-Kazooie (USA) (Rev 1).z64"), "Hack.xdelta"))
    }

    @Test fun noRoom() {
        assertEquals(true, RomPatches.noRoom(java.io.IOException("write failed", RuntimeException("write failed: ENOSPC (No space left on device)"))))
        assertEquals(false, RomPatches.noRoom(java.io.IOException("the ROM can't be read")))
    }

    @Test fun ownNameAndSave() {
        assertEquals("Star Road.bps", RomPatches.nameFor("Star Road.bps", "Super Mario 64 (USA).z64"))
        assertEquals("Super Mario 64 (USA) (patched).bps", RomPatches.nameFor("Super Mario 64 (USA).bps", "Super Mario 64 (USA).zip"))
    }

    @Test fun known() {
        for (k in listOf(RomPatches.Known(1, 2, -3, "content://a/tree/x%3Ay/document/x%7Cz|q"), RomPatches.Known(1, 0, 3, null))) assertEquals(k, RomPatches.Known.of(k.kept()))
        for (s in listOf(null, "", "1|2", "a|2|3|", "1|2|3")) assertNull(RomPatches.Known.of(s))
    }
}
