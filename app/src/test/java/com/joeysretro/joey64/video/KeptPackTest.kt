package com.joeysretro.joey64.video

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class KeptPackTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun concurrentPackAtReservedNameMustNotBeReplacedOrAdopted() {
        val local = tmp.newFile("local.hts").apply { writeText("ours") }
        val space = DirSpace(tmp.newFolder("picked"))
        val target = File(space.root, "textures/game.hts")
        val path = listOf("textures", target.name)
        assertFalse(space.exists(path))
        target.parentFile!!.mkdirs()
        target.writeText("else")
        assertFalse(local.inputStream().use { FileCopy.createChecked(it, space, path) })
        assertFalse(keptPackMatches(local, 4, space, target.name))
        assertEquals("ours", local.readText())
        assertEquals("else", target.readText())
    }

    @Test fun onlyAnExactReadableFinalCopyCounts() {
        val local = tmp.newFile("local.hts").apply { writeBytes(ByteArray(131073) { it.toByte() }) }
        val space = DirSpace(tmp.newFolder("picked"))
        val name = "game.hts"
        val total = local.length()
        assertFalse(keptPackMatches(local, total, space, name))
        assertTrue(local.inputStream().use { FileCopy.createChecked(it, space, listOf("textures", name)) })
        assertTrue(keptPackMatches(local, total, space, name))
        assertFalse(keptPackMatches(local, total + 1, space, name))
        val denied = object : FileSpace by space {
            override fun openRead(path: List<String>): java.io.InputStream = throw IOException("denied")
        }
        assertFalse(keptPackMatches(local, total, denied, name))
        File(space.root, "textures/game.hts").writeBytes(local.readBytes().copyOf(131072))
        assertFalse(keptPackMatches(local, total, space, name))
    }

    @Test fun retryRequiresPublishedMetadataAndIndexAndPreservesOtherEntries() {
        val p = TexPack("p", "", "game", "custom", "src", 1, true)
        val other = p.copy(id = "other")
        val space = DirSpace(tmp.newFolder())
        val meta = File(space.root, "textures/side.json")
        meta.parentFile!!.mkdirs()
        meta.writeText("broken")
        var list = listOf(other, p)
        fun commit(write: (List<TexPack>) -> Unit) =
            recordKeptPack(p, "out.hts", 5, space, "side.json", { list }, write)
        assertFalse(commit { error("unreadable metadata") })
        assertTrue(meta.readText() == "broken")
        meta.writeText("""{"old":{}}""")
        assertFalse(commit { })
        assertTrue(list == listOf(other, p))
        assertTrue(commit { list = it })
        assertTrue(list == listOf(other, p.copy(kept = "out.hts", size = 5)))
        assertTrue(org.json.JSONObject(meta.readText()).has("old"))
        assertFalse(commit { error("stale pack") })
    }

    @Test fun changedIndexWhilePublishingRetainsPrivateCopy() {
        val p = TexPack("p", "", "game", "custom", "src", 1, true)
        var reads = 0
        assertFalse(recordKeptPack(p, "out.hts", 5, DirSpace(tmp.newFolder()), "side.json",
            { if (++reads == 1) listOf(p) else emptyList() }, { error("removed") }))
        assertTrue(reads == 2)
    }
}
