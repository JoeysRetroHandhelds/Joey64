package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

class PageCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun anotherBuildsPicturesGo() {
        val old = File(folder.root, "pages/1/game/16-level.png").apply { parentFile!!.mkdirs(); writeText("old") }
        val now = File(folder.root, "pages/2/game/16-level.png").apply { parentFile!!.mkdirs(); writeText("now") }
        PageCache(folder.root, "2", "game")
        assertFalse(old.exists())
        assertTrue(now.exists())
    }

    @Test fun aPictureIsKeptWholeOrNotAtAll() {
        val file = File(folder.root, "a/b.png")
        PageCache.keep(file) { it.write(7); throw IOException("full") }
        PageCache.keep(file) { it.write(7); false }
        assertFalse(file.exists())
        assertEquals(0, file.parentFile!!.list()!!.size)
        PageCache.keep(file) { it.write(7); true }
        assertArrayEquals(byteArrayOf(7), file.readBytes())
    }

    @Test fun aPackedBankUnpacksOnItsOwn() {
        // Four plain bytes, a repeat of five, one more plain byte; the bank starts 8 bytes in.
        val bank = byteArrayOf(0x4d, 0x49, 0x4f, 0x30, 0, 0, 0, 10, 0, 0, 0, 20, 0, 0, 0, 22,
            0xf4.toByte(), 0, 0, 0, 0x20, 3, 1, 2, 3, 4, 9)
        val rom = ByteBuffer.wrap(ByteArray(8) + bank + ByteArray(50) { 0x55 })
        val alone = PageBanks.packed(rom, 8)
        assertArrayEquals(bank, alone.array())
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 1, 2, 3, 4, 1, 9), PageBanks.mio(alone, 0).array())
    }

    /** A map left for later must be one a level asks for, or it would never be drawn. */
    @Test fun everyLevelMapHasItsLevel() {
        var pages = 0
        for (file in File("src/main/assets").walk().filter { it.extension == "json" && it.path.contains("companion") }) {
            val spec = try { JSONObject(file.readText()) } catch (_: org.json.JSONException) { continue }
            val banks = spec.optJSONArray("banks") ?: continue
            val drawn = (0 until banks.length()).mapNotNull { banks.getJSONObject(it).optJSONArray("mesh")?.getString(0) }
            val maps = LevelPictures.maps(spec) ?: continue
            pages++
            if (spec.has("campaign")) {
                assertEquals(file.name, (0 until 41).toSet(), maps.keys)
                assertEquals(file.name, 41, maps.values.toSet().size)
                assertEquals("terrain", maps[34])
            } else assertEquals(file.name, drawn.toSet(), maps.values.toSet())
        }
        assertTrue("$pages", pages >= 3)
    }
}
