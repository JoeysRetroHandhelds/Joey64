package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BoxingTest {
    @Test fun theSharedFontIsPartOfEveryPortraitCheck() {
        val expected = ByteArray(12) { it.toByte() }
        val digest = MessageDigest.getInstance("SHA-256").digest(expected).joinToString("") { "%02x".format(it) }
        val spec = JSONObject().put("artCopies", 2).put("artSharedTail", 4).put("artSha256", digest)
        val data = ByteArray(8) + expected
        assertArrayEquals(expected, PageArtwork.verifiedBank(spec, data))
        data[data.lastIndex] = 0
        assertThrows(IllegalStateException::class.java) { PageArtwork.verifiedBank(spec, data) }
    }

    @Test fun everyBoxerCanStandInEitherCorner() {
        for (code in listOf("NRDE","NRDP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            assertFalse(spec.has("chunks"))
            val banks = spec.getJSONArray("banks")
            val pictures = (0 until banks.length()).flatMap { i ->
                val images = banks.getJSONObject(i).getJSONArray("images")
                (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            }.toSet()
            // Each name becomes a run of its boxer's own letter.
            val rom = java.nio.ByteBuffer.allocate(0x9f000)
            val captions = spec.getJSONArray("captions")
            for (c in 0..1) {
                val entries = captions.getJSONObject(c).getJSONObject("entries")
                assertEquals(17, entries.length())
                for (id in 0..16) {
                    val at = entries.getJSONArray(id.toString())
                    repeat(at.getInt(1)) { rom.put(at.getInt(0)+it, ('A'.code+id).toByte()) }
                }
            }
            PageCaptions.prepare(rom, spec)
            val fields = spec.getJSONObject("fields")
            val names = fields.keys().asSequence().toList()
            val start = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }
            fun page(left: Int, right: Int, health: Int = 100): Map<String,Int>? {
                val live = start + mapOf("leftBoxer" to left,"rightBoxer" to right,"riveraHealth" to health)
                return PageRules.values(spec, names, names.map { live.getValue(it) }.toIntArray(), emptySet())
            }
            for (left in 0..16) for (right in 0..16) {
                val values = requireNotNull(page(left,right)) { "$code $left against $right" }
                for ((corner,id) in listOf(left,right).withIndex()) {
                    assertTrue("boxer$id" in pictures)
                    val name = requireNotNull(PageCaptions.value(spec,corner,values))
                    assertTrue(name.isNotEmpty() && name.all { it == 'A'+id })
                }
            }
            // The announcer and the spare records after the boxers are never in a fight.
            for (key in listOf("leftBoxer","rightBoxer")) {
                assertEquals(0, fields.getJSONArray(key).getInt(2))
                assertEquals(16, fields.getJSONArray(key).getInt(3))
            }
            // A knockdown takes the health below zero; the bar is empty then.
            assertEquals(0, requireNotNull(page(0,1,-5))["riveraHP"])
            assertEquals(40, requireNotNull(page(0,1,40))["riveraHP"])
        }
    }

    @Test fun theSequelPairsAllSeventeenInBothCorners() {
        val spec = JSONObject(File("src/main/assets/companion/N22E.json").readText())
        assertFalse(spec.has("chunks"))
        val banks = spec.getJSONArray("banks")
        val pictures = (0 until banks.length()).flatMap { i ->
            val images = banks.getJSONObject(i).getJSONArray("images")
            (0 until images.length()).map { images.getJSONArray(it).getString(0) }
        }.toSet()
        val rom = java.nio.ByteBuffer.allocate(0xc2000)
        val entries = spec.getJSONArray("captions").getJSONObject(0).getJSONObject("entries")
        val ids = entries.keys().asSequence().map { it.toInt() }.sorted().toList()
        assertEquals(17, ids.size)
        for ((n,id) in ids.withIndex()) {
            val at = entries.getJSONArray(id.toString())
            repeat(at.getInt(1)) { rom.put(at.getInt(0)+it, ('A'.code+n).toByte()) }
        }
        PageCaptions.prepare(rom, spec)
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val start = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() } + ("scene" to 0xd738)
        fun page(vararg set: Pair<String,Int>): Map<String,Int>? {
            val live = start + set
            return PageRules.values(spec, names, names.map { live.getValue(it) }.toIntArray(), emptySet())
        }
        for (left in ids) for (right in ids) {
            val values = requireNotNull(page("leftWord" to left,"rightWord" to right))
            for ((corner,id) in listOf(left,right).withIndex()) {
                assertTrue("boxer$id" in pictures)
                val name = requireNotNull(PageCaptions.value(spec,corner,values))
                assertTrue(name.isNotEmpty() && name.all { it == 'A'+ids.indexOf(id) })
            }
        }
        val pair = arrayOf("leftWord" to ids[0],"rightWord" to ids[1])
        // Knockdown and getting up; then the menus, which leave clock and names behind.
        for (scene in listOf(0x4a14,0x4a6c)) assertNotNull(page(*pair,"scene" to scene))
        for (scene in listOf(0xe008,0xe850,0x4eec,0xb810)) assertNull(page(*pair,"scene" to scene))
        assertNull(page("leftWord" to ids[0]+1,"rightWord" to ids[1]))
        assertEquals(0, requireNotNull(page(*pair,"thunderHealth" to -14))["thunderHP"])
        assertNotNull(page(*pair,"thunderLetters" to 18,"samchayLetters" to 18))
    }
}
