package com.joeysretro.joey64.patch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Two games must never go by one name: the save and the states are named after it. */
class PatchNamesTest {
    private fun patch(file: String, base: String = "Base.z64", md5: String = "hack", was: String? = null, dir: String = "n64") =
        PatchNames.Patch("uri/$dir/$file", file, base, md5, was)
    private fun other(name: String, md5: String = name) = PatchNames.Other(name, md5)
    private fun names(patches: List<PatchNames.Patch>, vararg others: PatchNames.Other) =
        PatchNames.of(patches, others.toList()).let { by -> patches.map { by.getValue(it.uri) } }
    private fun save(name: String) = name.substringBeforeLast('.').lowercase()

    @Test fun aPatchBesideAnotherGameOfItsName() {
        val name = names(listOf(patch("Hack.bps")), other("Base.z64"), other("Hack.z64")).single()
        assertNotEquals("one save for two games", save("Hack.z64"), save(name))
        assertEquals("Hack (patched).bps", name)
        assertEquals("an archive is saved under its own name too", "Hack (patched).bps", names(listOf(patch("Hack.bps")), other("Base.z64"), other("hack.ZIP")).single())
    }

    @Test fun aloneItKeepsItsName() {
        assertEquals("Star Road.bps", names(listOf(patch("Star Road.bps")), other("Base.z64")).single())
        assertEquals("named like its ROM", "Base (patched).ips", names(listOf(patch("Base.ips")), other("Base.z64")).single())
        assertEquals("its ROM isn't among the files", "Base (patched).ips", names(listOf(patch("Base.ips", base = "base.zip"))).single())
        assertEquals("the patched ROM itself is the same game", "Hack.bps", names(listOf(patch("Hack.bps", md5 = "ABC")), other("Base.z64"), other("Hack.z64", "abc")).single())
    }

    /** In the library as "Hack" from before: the ROM keeps the name, and with it the save that is there. */
    @Test fun oneThatSharedGetsAnotherName() {
        assertEquals("Hack (patched).bps", names(listOf(patch("Hack.bps", was = "Hack.bps")), other("Base.z64"), other("Hack.z64")).single())
    }

    @Test fun theNameStays() {
        val p = patch("Hack.bps", was = "Hack (patched).bps")
        assertEquals("Hack (patched).bps", names(listOf(p), other("Base.z64"), other("Hack.z64")).single())
        assertEquals("the other game is gone, the save is still under this name", "Hack (patched).bps", names(listOf(p), other("Base.z64")).single())
        assertEquals("the file was renamed", "Better hack.bps", names(listOf(patch("Better hack.bps", was = "Hack (patched).bps")), other("Base.z64")).single())
        assertEquals("another title that starts alike", "Hack.bps", names(listOf(patch("Hack.bps", was = "Hack 2.bps")), other("Base.z64")).single())
        val made = names(listOf(patch("Hack.bps")), other("Base.z64"), other("Hack.z64")).single()
        assertEquals("the same at every scan", made, names(listOf(patch("Hack.bps", was = made)), other("Base.z64"), other("Hack.z64")).single())
    }

    @Test fun theMarkedNameIsTakenToo() {
        assertEquals("Hack (patched 2).bps", names(listOf(patch("Hack.bps")), other("Hack.z64"), other("Hack (patched).z64")).single())
        assertEquals("Hack (patched 3).bps", names(listOf(patch("Hack.bps")), other("Hack.z64"), other("Hack (patched).z64"), other("HACK (Patched 2).v64")).single())
        assertEquals("a number stays", "Hack (patched 2).bps", names(listOf(patch("Hack.bps", was = "Hack (patched 2).bps")), other("Hack.z64")).single())
    }

    @Test fun patchesAmongThemselves() {
        val two = listOf(patch("Hack.bps", md5 = "a"), patch("Hack.ips", md5 = "b"))
        assertEquals(listOf("Hack.bps", "Hack (patched).ips"), names(two))
        assertEquals("the same game twice", listOf("Hack.bps", "Hack.bps"), names(listOf(patch("Hack.bps", dir = "a"), patch("Hack.bps", dir = "b"))))
        assertEquals("a new one never takes the name of one that has it", listOf("Hack (patched).bps", "Hack.ips"),
            names(listOf(patch("Hack.bps", md5 = "a"), patch("Hack.ips", md5 = "b", was = "Hack.ips"))))
        assertEquals("nor its marked name", listOf("Hack (patched 2).bps", "Hack (patched).ips"),
            names(listOf(patch("Hack.bps", md5 = "a"), patch("Hack.ips", md5 = "b", was = "Hack (patched).ips")), other("Hack.z64")))
        val all = names(List(5) { patch("Hack.bps", md5 = "$it", dir = "$it") }, other("Hack.z64"))
        assertEquals("five folders, five games", 5, all.map(::save).toSet().size)
    }

    /** A ROM that takes one patch's name moves that patch alone: each of the others keeps its save. */
    @Test fun oneThatMovesTakesNoOthersName() {
        for ((a, b) in listOf("a" to "b", "b" to "a")) {
            fun two(wasA: String?, wasB: String?) = listOf(patch("Hack.bps", md5 = "1", was = wasA, dir = a), patch("Hack.ips", md5 = "2", was = wasB, dir = b))
            val first = names(two("Hack (patched).bps", "Hack (patched 2).ips"), other("Hack.z64"), other("HACK (Patched).ZIP"))
            assertEquals("$a before $b", listOf("Hack (patched 3).bps", "Hack (patched 2).ips"), first)
            assertEquals("the scan after", first, names(two(first[0], first[1]), other("Hack.z64"), other("HACK (Patched).ZIP")))
        }
        assertEquals("one with a plain name keeps it too", listOf("Hack (patched).bps", "Hack.ips"),
            names(listOf(patch("Hack.bps", md5 = "1", was = null, dir = "a"), patch("Hack.ips", md5 = "2", was = "Hack.ips", dir = "b"))))
    }

    /** Some providers keep a document's address when its name changes: the save's name stays, the kind of patch is the file's. */
    @Test fun theKindOfPatchIsTheFiles() {
        val p = patch("Hack.bps", was = "Hack (patched).ips")
        assertEquals("Hack (patched).bps", names(listOf(p), other("Base.z64"), other("Hack.z64")).single())
        assertEquals("Hack.bps", names(listOf(patch("Hack.bps", was = "Hack.ips")), other("Base.z64")).single())
        assertEquals("the scan after", "Hack (patched).bps", names(listOf(p.copy(was = "Hack (patched).bps")), other("Base.z64"), other("Hack.z64")).single())
    }

    @Test fun capitalsOfTheFileChange() {
        assertEquals("Hack (patched).bps", names(listOf(patch("HACK.bps", was = "Hack (patched).bps")), other("Base.z64")).single())
    }

    @Test fun aMatchHoldsOnlyWhileItsRomIsTheSame() {
        val k = RomPatches.Known(1, 2, 3, "uri/Base.z64", "0A0B0C0D", "Hack (patched).bps")
        fun rom(crc: String?) = PatchBases.Rom("uri/Base.z64", "n64", "Base.z64", crc)
        assertEquals(true, k.holds(rom("0a0b0c0d")))
        assertEquals("another game at its place", false, k.holds(rom("11111111")))
        assertEquals("gone", false, k.holds(null))
        assertEquals("not known", false, k.holds(rom(null)))
        assertEquals("from a version that kept no checksum", false, k.copy(crc = null).holds(rom("0a0b0c0d")))
        assertEquals("no ROM was found for it", false, k.copy(base = null).holds(rom("0a0b0c0d")))
    }

    @Test fun kept() {
        for (k in listOf(RomPatches.Known(1, 2, -3, "content://a/x%7Cz|q", "0A0B0C0D", "A | b (patched).bps"), RomPatches.Known(1, 2, 3, null, null, "Hack (patched).bps"),
            RomPatches.Known(1, 2, 3, "content://a", "0A0B0C0D", null))) assertEquals(k, RomPatches.Known.of(k.kept()))
        assertEquals("one from before", RomPatches.Known(1, 2, 3, "content://a"), RomPatches.Known.of("1|2|3|content://a"))
    }
}
