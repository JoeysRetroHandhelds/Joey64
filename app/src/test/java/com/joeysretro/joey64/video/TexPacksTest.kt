package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.library.RomReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TexPacksTest {
    @get:org.junit.Rule val temp = org.junit.rules.TemporaryFolder()

    @Test fun restoreFromFolderThenSelectAfterIndexReload() {
        val folder = temp.newFolder("textures")
        val name = "Mixed Case_HiResTextures (2).HTS"
        File(folder, name).writeBytes(byteArrayOf(1, 2, 3))
        val files = com.joeysretro.joey64.launcher.storage.DirSpace(temp.root).list(listOf("textures"))
        val recovered = TexPacks.newKept(files, emptySet(), null).single()
        val index = temp.newFile("index.json")
        index.writeText(recovered.toJson().toString())
        val pack = TexPack.of(org.json.JSONObject(index.readText()))
        assertEquals(name, pack.kept)
        assertEquals(3L, pack.size)
        assertEquals(pack, TexPacks.pick(listOf(pack), "MIXED CASE", "on"))
        assertEquals(pack, TexPacks.pick(listOf(pack), "Mixed Case", TexPacks.PICK + pack.id))
        assertNull(TexPacks.pick(listOf(pack), "Other", "on"))
        assertTrue(TexPacks.newKept(files, setOf(name), null).isEmpty())
    }

    @Test fun restoreHonoursOriginalMetadataAndIgnoresMissingValues() {
        val name = "Renamed_HIRESTEXTURES.hts"
        val files = listOf(com.joeysretro.joey64.launcher.storage.SpaceEntry(name, false, 100L, 55L))
        val meta = org.json.JSONObject().put("packName", "Original").put("shown", "Custom")
        val side = org.json.JSONObject().put(name, meta)
        fun restore() = TexPacks.newKept(files, emptySet(), side).single()
        assertEquals("Original", restore().packName)
        assertEquals("Custom", restore().shown)
        meta.put("packName", "  ")
        assertEquals("Renamed", restore().packName)
        meta.put("packName", org.json.JSONObject.NULL)
        assertEquals("Renamed", restore().packName)
    }

    private fun seen(path: String, size: Long = 100) = TexPacks.Seen(path.split('/'), "doc:$path", size)
    private fun find(vararg s: TexPacks.Seen) = TexPacks.find(s.toList(), "tree", { "uri:$it" }, { p -> "dir:" + p.joinToString("/") })

    @Test fun pickNumberedCopyFromFile() {
        for (n in listOf("2", "9", "10", "101")) {
            val file = "Mixed Case_HiResTextures ($n).HTS"
            val pack = requireNotNull(TexPacks.pickedFile("content:doc", file, 100))
            assertEquals(TexPacks.keptGame(file, null), pack.packName)
            assertEquals("Mixed Case", pack.shown)
            assertEquals(file, pack.file)
            assertEquals("content:doc", pack.id)
            assertEquals(pack, TexPacks.pick(listOf(pack), "Mixed Case", "on"))
            assertTrue(TexPacks.pickOrder(listOf(pack), listOf(pack)).first.isEmpty())
        }
    }

    @Test fun pickNumberedCopyFromFolderAndArchive() {
        val file = "Game (EU)_HIRESTEXTURES (12).hts"
        val folder = find(seen("Edition/$file")).single()
        assertEquals("Game (EU)", folder.packName)
        assertEquals("Edition", folder.shown)
        val entry = TexArchives.Entry("Edition/$file", listOf("Edition", file), 100)
        val zip = TexPacks.findInArchive(listOf(entry), "folder", "content:zip", "packs.zip").single()
        assertEquals("Edition/$file", zip.entry)
        assertEquals(folder.packName, zip.packName)
    }

    @Test fun rejectLookalikesAndPreserveOrdinaryFiles() {
        for (file in listOf("Game.hts", "_HIRESTEXTURES (2).hts", "Game_HIRESTEXTURES (1).hts",
            "Game_HIRESTEXTURES (02).hts", "Game_HIRESTEXTURES (2).htc", "Game_HIRESTEXTURES (x).hts",
            "Game_HIRESTEXTURES (2).hts.bak", "Game_HIRESTEXTURES backup.hts")) {
            assertNull(file, TexPacks.pickedFile("uri", file, 1))
            assertTrue(file, find(seen(file)).isEmpty())
        }
        assertTrue(TexPacks.pickedFile("uri", "Game_HIRESTEXTURES.HTC", 99)!!.htc)
        assertEquals("Game", TexPacks.pickedFile("uri", "Game_HIRESTEXTURES.hts", 99)!!.packName)
    }

    @Test fun folderRestoreMatchesMixedCaseLikeAnExplicitPick() {
        for (suffix in listOf("_HiResTextures.HTS", "_HIRESTEXTURES.hts", "_hirestextures.hts")) {
            val file = "Mixed Case$suffix"
            val direct = find(seen(file)).single()
            assertEquals(direct.packName, TexPacks.keptGame(file, null))
            assertEquals(listOf(direct), TexPacks.forGame(listOf(direct), TexPacks.keptGame(file, null)))
        }
    }

    @Test fun folderRestoreKeepsOriginalNamesBeforeNumberedCopies() {
        val file = "Mixed Case_HiResTextures (2).hts"
        assertEquals("Mixed Case", TexPacks.keptGame(file, null))
        val metadata = org.json.JSONObject().put("packName", "Original Game")
        assertEquals("Original Game", TexPacks.keptGame(file, metadata))
        metadata.put("packName", org.json.JSONObject.NULL)
        assertEquals("Mixed Case", TexPacks.keptGame(file, metadata))
        assertNull(TexPacks.keptGame("_HiResTextures.hts", null))
    }

    @Test fun htsAtTheTopAndInAFolder() {
        val packs = find(seen("GOLDENEYE_HIRESTEXTURES.hts", 593), seen("MK64 Reloaded/MARIOKART64_HIRESTEXTURES.hts", 3600), seen("readme.txt"))
        assertEquals(2, packs.size)
        val ge = packs.first { it.packName == "GOLDENEYE" }
        assertEquals("GOLDENEYE", ge.shown)
        assertEquals("uri:doc:GOLDENEYE_HIRESTEXTURES.hts", ge.id)
        assertFalse(ge.png)
        val mk = packs.first { it.packName == "MARIOKART64" }
        assertEquals("MK64 Reloaded", mk.shown)
        assertEquals(3600, mk.size)
    }

    @Test fun pngFolderNamedAsItsPngs() {
        val packs = find(
            seen("SM64 Reloaded/SUPER MARIO 64/ui/SUPER MARIO 64#1234ABCD#0#2_all.png", 10),
            seen("SM64 Reloaded/SUPER MARIO 64/level/SUPER MARIO 64#89ABCDEF#3#1_all.png", 20),
            seen("loose/picture.png", 5),
            seen("Misc/OTHER#1#0#2_all.png", 7)) // a PNG whose folder isn't its NAME: not a pack
        assertEquals(1, packs.size)
        val p = packs.single()
        assertTrue(p.png)
        assertEquals("SUPER MARIO 64", p.packName)
        assertEquals("SM64 Reloaded", p.shown)
        assertEquals(30, p.size)
        assertEquals("dir:SM64 Reloaded/SUPER MARIO 64", p.id)
    }

    @Test fun htcPacksConvert() {
        val packs = find(seen("Paper Mario/PAPER MARIO_HIRESTEXTURES.htc", 60), seen("PAPER MARIO_HIRESTEXTURES.hts", 61))
        assertEquals(2, packs.size)
        val htc = packs.first { it.htc }
        assertEquals("PAPER MARIO", htc.packName)
        assertEquals("Paper Mario", htc.shown)
        assertFalse(htc.png)
        assertTrue(htc.converts)
        assertFalse(packs.first { !it.htc }.converts)
        assertEquals(htc, TexPack.of(htc.toJson())) // kept in index.json
        // Auto plays a .hts as it is before one to convert.
        assertEquals(packs.first { !it.htc }, TexPacks.pick(packs, "PAPER MARIO", "on"))
    }

    @Test fun htsAndHtcOfOneGameFoldIntoOne() {
        // One pick with both (2026-11-29): the .hts is added, the .htc left out, whichever comes first.
        val packs = find(seen("Paper Mario/PAPER MARIO_HIRESTEXTURES.htc", 60), seen("PAPER MARIO_HIRESTEXTURES.hts", 61))
        val (add, out) = TexPacks.pickOrder(packs.sortedByDescending { it.htc }, emptyList())
        assertEquals(listOf(false), add.map { it.htc })
        assertEquals(listOf(true), out.map { it.htc })
        // Added before: a .htc later (or a .hts after a .htc) stays out; another game's pack and a PNG folder don't.
        val hts = add.single()
        val htc = out.single()
        assertEquals(emptyList<TexPack>(), TexPacks.pickOrder(listOf(htc), listOf(hts)).first)
        assertEquals(emptyList<TexPack>(), TexPacks.pickOrder(listOf(hts), listOf(htc)).first)
        val other = htc.copy(id = "x", packName = "GOLDENEYE")
        assertEquals(listOf(other), TexPacks.pickOrder(listOf(other), listOf(hts)).first)
        val png = TexPack("p", "t", "PAPER MARIO", "PM PNGs", "PAPER MARIO", 5, true)
        assertEquals(listOf(png), TexPacks.pickOrder(listOf(png), listOf(hts)).first)
    }

    @Test fun pickAutoPrefersHtsAndFallsBack() {
        val hts = TexPack("a", "t", "GOLDENEYE", "GoldenEye HD", "GOLDENEYE_HIRESTEXTURES.hts", 1, false)
        val png = TexPack("b", "t", "GOLDENEYE", "GoldenEye 4K", "GOLDENEYE", 2, true)
        val other = TexPack("c", "t", "MARIOKART64", "MK", "x", 3, false)
        val index = listOf(png, hts, other)
        assertEquals(hts, TexPacks.pick(index, "GOLDENEYE", "on"))
        assertEquals(hts, TexPacks.pick(index, "goldeneye", "on"))
        assertEquals(png, TexPacks.pick(index, "GOLDENEYE", "pack:b"))
        assertEquals(hts, TexPacks.pick(index, "GOLDENEYE", "pack:gone"))
        assertNull(TexPacks.pick(index, "GOLDENEYE", "off"))
        assertNull(TexPacks.pick(index, "ZELDA", "on"))
        assertNull(TexPacks.pick(index, null, "on"))
    }

    @Test fun pickAutoTakesAPackThatPlaysNow() {
        // Audit 0.2.9: a .hts still in its .zip won over a converted PNG pack, so the game played with none.
        val zipped = TexPack("z!GOLDENEYE_HIRESTEXTURES.hts", "t", "GOLDENEYE", "GoldenEye HD", "GOLDENEYE_HIRESTEXTURES.hts", 1, false,
            archiveUri = "z", archive = "ge.zip", entry = "GOLDENEYE_HIRESTEXTURES.hts")
        val png = TexPack("b", "t", "GOLDENEYE", "GoldenEye 4K", "GOLDENEYE", 2, true)
        val index = listOf(zipped, png)
        assertEquals(png, TexPacks.pick(index, "GOLDENEYE", "on") { it == png })
        assertEquals(zipped, TexPacks.pick(index, "GOLDENEYE", "on") { true })
        // Nothing ready: as before, the .hts first (the game start then says it isn't ready).
        assertEquals(zipped, TexPacks.pick(index, "GOLDENEYE", "on") { false })
        // A pick of the user's own stays theirs.
        assertEquals(zipped, TexPacks.pick(index, "GOLDENEYE", "pack:" + zipped.id) { it == png })
    }

    @Test fun htsWholeReadsTheIndexPlace() {
        fun file(pos: Long): File = File.createTempFile("pack", ".hts").apply {
            deleteOnExit()
            writeBytes(ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).putInt(0x08000000).putInt(0x123).putLong(pos).array())
        }
        assertTrue(TexPacks.htsWhole(file(123456)))
        assertFalse(TexPacks.htsWhole(file(-1)))
        assertFalse(TexPacks.htsWhole(File("no such file")))
        // The layout before the version (a .hts made from an old .htc): the options, then the index's place.
        fun old(pos: Long): File = File.createTempFile("pack", ".hts").apply {
            deleteOnExit()
            writeBytes(ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).putInt(0x40820000).putLong(pos).putInt(640).array())
        }
        assertTrue(TexPacks.htsWhole(old(61_838_079)))
        assertFalse(TexPacks.htsWhole(old(-1)))
    }

    @Test fun htsLoadableAsTheCoreLoadsIt() {
        fun file(version: Int, config: Int, pos: Long, entries: Int, oldFormat: Boolean = false): File = File.createTempFile("pack", ".hts").apply {
            deleteOnExit()
            val b = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
            if (oldFormat) b.putInt(config).putLong(pos) else b.putInt(version).putInt(config).putLong(pos)
            b.position(pos.toInt().coerceIn(0, 60)); b.putInt(entries)
            writeBytes(b.array())
        }
        assertTrue(TexPacks.htsLoadable(file(0x08000000, 0x123, 40, 3)))
        assertTrue(TexPacks.htsLoadable(file(0, 0x123, 40, 3, oldFormat = true))) // GLideN64's older header (no version)
        assertFalse(TexPacks.htsLoadable(file(0x08000000, -1, 16, 3)))  // still being written
        assertFalse(TexPacks.htsLoadable(file(0x08000000, 0x123, 40, 0))) // no entries
        assertFalse(TexPacks.htsLoadable(file(0x08000000, 0x123, 4000, 3))) // index past the end
        assertFalse(TexPacks.htsLoadable(file(0x08000000, 0x123, 8, 3)))  // index inside the header
    }

    @Test fun packNameAsGlideN64FilesIt() {
        fun name(s: String) = RomReader.packNameOf(s.toByteArray(Charsets.ISO_8859_1).copyOf(20))
        assertEquals("GOLDENEYE", name("GOLDENEYE           "))
        assertEquals("SUPER MARIO 64", name("SUPER MARIO 64      "))
        assertEquals("ZELDA MAJORA'S MASK", name("ZELDA MAJORA'S MASK "))
        assertEquals("A-B-C", name("A:B/C"))
        assertEquals("CUT", name("CUT\u0000AFTER NUL"))
    }

    @Test fun sizes() {
        assertEquals("593 MB", TexPacks.sizeLabel(593L shl 20))
        assertEquals("3.6 GB", TexPacks.sizeLabel((36L shl 30) / 10))
    }

    @Test fun replacementImageByRam() {
        assertEquals(1024, TexPacks.bufferMb(11_200)) // Odin 3 Portal, 12 GB
        assertEquals(1024, TexPacks.bufferMb(15_000)) // 16 GB
        assertEquals(512, TexPacks.bufferMb(7_350)) // an 8 GB device
        assertEquals(256, TexPacks.bufferMb(5_600)) // 6 GB
        assertEquals(256, TexPacks.bufferMb(3_700)) // 4 GB
    }

    @Test fun addedPacksQueue5ad() {
        val hts = TexPack("a", "t", "PAPER MARIO", "PAPER MARIO", "PAPER MARIO_HIRESTEXTURES.hts", 58L shl 20, false, copy = true)
        assertTrue(hts.converts && hts.copies)
        assertEquals("PAPER MARIO_HIRESTEXTURES.hts", hts.source)
        val inZip = TexPack("z!x.hts", "t", "MARIOKART64", "MARIOKART64", "MARIOKART64_HIRESTEXTURES.hts", 1, false, archiveUri = "z", archive = "MK64 4K.7z", entry = "x.hts", copy = false)
        assertFalse(inZip.copies)
        assertEquals("MK64 4K.7z", inZip.source)
        val old = hts.copy(copy = false)
        assertFalse(old.converts)
        // Already added: the same name (any case) and size.
        assertTrue(TexPacks.same(hts, hts.copy(id = "b", packName = "paper mario")))
        assertFalse(TexPacks.same(hts, hts.copy(size = 1)))
        assertEquals("the .zip is damaged", TexArchives.damaged("broken.zip").short(com.joeysretro.joey64.TestWords))
    }

    @Test fun cardFourAddsTheOnesThatFit() {
        val gb = 1L shl 30
        assertEquals(setOf(1, 2), TexPacks.fits(listOf(11 * gb, 58L shl 20, 1L shl 20), 6 * gb))
        assertEquals(setOf(0, 1, 2), TexPacks.fits(listOf(1, 2, 3), 6))
        assertEquals(emptySet<Int>(), TexPacks.fits(listOf(10, 20), 5))
        assertEquals(setOf(0, 2), TexPacks.fits(listOf(3, 5, 2), 6)) // smallest first: 2, then 3
    }

    @Test fun warmFileIsOnePerGameAndPack() {
        val dir = java.nio.file.Files.createTempDirectory("warm").toFile()
        val a = TexPack("a", "t", "GOLDENEYE", "GoldenEye HD", "GOLDENEYE_HIRESTEXTURES.hts", 1, false)
        val f = TexPacks.warmFile(dir, a, "GOLDENEYE")
        assertEquals(f, TexPacks.warmFile(dir, a, "GOLDENEYE"))
        assertTrue(f.parentFile!!.isDirectory)
        assertFalse(f == TexPacks.warmFile(dir, a.copy(size = 2), "GOLDENEYE")) // the pack changed
        assertFalse(f == TexPacks.warmFile(dir, a.copy(id = "b"), "GOLDENEYE"))
        assertFalse(f == TexPacks.warmFile(dir, a, "GOLDENEYE X"))
        dir.deleteRecursively()
    }
}
