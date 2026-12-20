package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.*
import java.io.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackAdoptionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val name = "Other_HIRESTEXTURES (2).hts"
    private val meta = "joey64-packs.json"
    private val entry = SpaceEntry(name, false, 128, 100)
    private val bytes = JSONObject().put(name, JSONObject().put("packName", "Target").put("shown", "My pack")).toString().toByteArray()
    private val listed = SpaceEntry(meta, false, bytes.size.toLong(), 123)
    private fun read(files: List<SpaceEntry> = listOf(entry, listed), have: Set<String> = emptySet(), open: () -> InputStream?): List<TexPack>? {
        val space = object : FileSpace by DirSpace(tmp.root) {
            override fun openRead(path: List<String>) = open()
        }
        return adoptNewKept(space, files, listOf(entry), have, meta)
    }
    @Test fun listedButUnavailableIsRetriedWithoutAdoptingWrongGame() {
        for (problem in listOf<() -> InputStream?>({ null }, { throw IOException() }, { throw SecurityException() },
            { "bad".byteInputStream() }, { "{}".byteInputStream() },
            { object : ByteArrayInputStream(bytes) { override fun close() { throw IOException() } } })) {
            assertNull(read(open = problem))
            val retry = read { bytes.inputStream() }!!
            assertEquals("My pack", retry.single().shown)
            assertEquals(1, TexPacks.forGame(retry, "Target").size)
            assertTrue(TexPacks.forGame(retry, "Other").isEmpty())
        }
    }
    @Test fun absentMetadataStillAllowsHandCopiedPacks() {
        assertEquals("Other", read(listOf(entry)) { null }!!.single().packName)
    }
    @Test fun noNewPackDoesNotOpenMetadata() {
        assertTrue(read(have = setOf(name)) { throw AssertionError() }!!.isEmpty())
    }
    @Test fun directoryOrAmbiguousMetadataCannotBeTreatedAsEmpty() {
        assertNull(read(listOf(entry, listed, listed)) { bytes.inputStream() })
        assertNull(read(listOf(entry, listed.copy(isDir = true))) { null })
    }
    @Test fun unknownLengthCanStillSupplyValidMetadata() {
        assertEquals("Target", read(listOf(entry, listed.copy(size = 0))) { bytes.inputStream() }!!.single().packName)
    }

    @Test fun unknownLengthMalformedUtf8CannotReplaceTheLabel() {
        val bad = bytes.copyOf().apply { this[indexOf('M'.code.toByte())] = 0xff.toByte() }
        assertNull(read(listOf(entry, listed.copy(size = 0))) { bad.inputStream() })
    }

    @Test fun alreadyIndexedPackIsNotRenamedOrDuplicatedWhenAddingAnother() {
        val other = SpaceEntry("Plain_HIRESTEXTURES.hts", false, 110, 99)
        val packs = adoptNewKept(DirSpace(tmp.root), listOf(entry, other), listOf(entry, other), setOf(name), meta)
        assertEquals("Plain", packs!!.single().packName)
    }
}
