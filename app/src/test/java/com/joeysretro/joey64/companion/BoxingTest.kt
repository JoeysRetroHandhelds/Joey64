package com.joeysretro.joey64.companion

import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BoxingTest {
    @Test fun theLiveNameCanBeShorterThanThePriorOpponent() {
        val spec = JSONObject(File("src/main/assets/companion/N22E.json").readText())
        val source = java.nio.ByteBuffer.allocate(58392)
        source.put(58368, 65.toByte())
        source.put(58370, 66.toByte())
        source.put(58380, 67.toByte())
        PageCaptions.prepare(source, spec)
        for (key in spec.getJSONArray("captions").getJSONObject(0).getJSONObject("entries").keys()) {
            val row = mapOf("leftWord" to key.toInt())
            assertEquals("A", PageCaptions.value(spec, 0, row))
            assertEquals("C", PageCaptions.value(spec, 1, row))
        }
    }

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

    @Test fun theSequelStaysWithinHostLimitsAndRejectsStaleNames() {
        for (code in listOf("N22E")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val chunks = spec.getJSONArray("chunks")
            assertTrue(chunks.length() <= 48)
            assertTrue((0 until chunks.length()).sumOf { chunks.getJSONArray(it).getInt(1) } <= 96*1024)
            val fields = spec.getJSONObject("fields")
            val names = fields.keys().asSequence().toList()
            val values = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
            val keys = spec.getJSONArray("matchFields")
            val pairs = spec.getJSONObject("matchArt")
            fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
            for (key in pairs.keys()) {
                val pair = pairs.getJSONArray(key)
                spec.put("decodedTeams", pair)
                repeat(2) { values[keys.getString(it)] = pair.getInt(it) }
                assertNotNull(page())
                values[keys.getString(0)] = pair.getInt(0) xor 1
                assertNull(page())
            }
        }
    }
}
