package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PackMetadataTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file = "joey64-packs.json"

    @Test fun firstWriteMergeAndRemovalKeepOtherNames() {
        val space = DirSpace(tmp.root)
        assertTrue(updatePackMetadata(space, file) { it.put("a.hts", "First") })
        assertTrue(updatePackMetadata(space, file) { it.put("b.hts", "Second") })
        val pack = File(tmp.root, "textures/a.hts").apply { writeText("fixture") }
        val metadata = File(tmp.root, "textures/$file")
        val before = metadata.readText()
        for (reported in listOf(false, true)) {
            val refused = object : FileSpace by space {
                override fun delete(path: List<String>) = reported
            }
            assertFalse(removeKeptPack(refused, "a.hts", file))
            assertEquals(before, metadata.readText())
        }
        assertTrue(removeKeptPack(space, "a.hts", file))
        assertFalse(pack.exists())
        val left = JSONObject(metadata.readText())
        assertFalse(left.has("a.hts"))
        assertEquals("Second", left.getString("b.hts"))
    }

    @Test fun corruptUnavailableAndChangedSidecarsAreNotOverwritten() {
        val space = DirSpace(tmp.root)
        val metadata = File(tmp.newFolder("textures"), file).apply { writeText("{") }
        assertFalse(updatePackMetadata(space, file) { it.put("a", "value") })
        assertEquals("{", metadata.readText())
        metadata.writeText("{}")
        val denied = object : FileSpace by space {
            override fun openRead(path: List<String>): java.io.InputStream? = null
        }
        assertFalse(updatePackMetadata(denied, file) { it.put("a", "value") })
        assertEquals("{}", metadata.readText())
        val newer = JSONObject().put("another", 1).toString()
        assertFalse(updatePackMetadata(space, file) {
            it.put("a", "value")
            metadata.writeText(newer)
        })
        assertEquals(newer, metadata.readText())
        assertEquals(listOf(file), metadata.parentFile!!.list()!!.toList())
    }

    @Test fun unavailableListingMustNotBeTreatedAsVerifiedRemoval() {
        val space = DirSpace(tmp.root)
        assertTrue(updatePackMetadata(space, file) { it.put("a.hts", "Name") })
        val pack = File(tmp.root, "textures/a.hts").apply { writeText("fixture") }
        val metadata = File(tmp.root, "textures/$file")
        val before = metadata.readBytes()
        val unavailable = object : FileSpace by space {
            override fun delete(path: List<String>) = true
            override fun exists(path: List<String>) = false
            override fun list(dir: List<String>) = throw java.io.IOException("unavailable")
        }
        assertFalse(removeKeptPack(unavailable, "a.hts", file))
        assertArrayEquals(before, metadata.readBytes())
        assertTrue(pack.exists())
    }

    @Test fun failedDeleteCanBeRetriedWithoutDroppingCustomNames() {
        val space = DirSpace(tmp.root)
        val name = "Game_HiResTextures (2).HTS"
        val other = "Game_HIRESTEXTURES.hts"
        assertTrue(updatePackMetadata(space, file) { it.put(name, "Custom").put(other, "Keep") })
        val pack = File(tmp.root, "textures/$name").apply { writeText("copy") }
        val original = tmp.newFile("original.hts").apply { writeText("source") }
        val denied = object : FileSpace by space {
            override fun delete(path: List<String>): Boolean = throw java.io.IOException("refused")
        }
        assertFalse(removeKeptPack(denied, name, file))
        val metadata = File(tmp.root, "textures/$file")
        assertEquals("Custom", JSONObject(metadata.readText()).getString(name))
        assertTrue(removeKeptPack(space, name, file))
        assertFalse(pack.exists())
        assertEquals("source", original.readText())
        assertEquals("Keep", JSONObject(metadata.readText()).getString(other))
        assertFalse(JSONObject(metadata.readText()).has(name))
    }
}
