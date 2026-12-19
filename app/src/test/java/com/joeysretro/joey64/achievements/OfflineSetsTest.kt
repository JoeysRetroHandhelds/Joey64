package com.joeysretro.joey64.achievements

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OfflineSetsTest {
    @get:Rule val folder = TemporaryFolder()
    private val hash = "abcd".repeat(8)
    private fun body(title: String) = JSONObject().put("Title", title).put("GameId", 14)
        .put("Success", true).put("Sets", org.json.JSONArray().put("test-only rule"))
        .put("Token", "excluded").put("UserUnlocks", "excluded").put("RichPresencePatch", "Display")
    private fun cache() = OfflineSets(File(folder.root,"sets")) { bytes, id ->
        val obj = JSONObject(String(bytes))
        obj.getInt("GameId") == id && obj.getJSONArray("Sets").length() > 0
    }

    @Test fun backfillIncludesPlayedGamesWithoutRepeatingOrdinaryLookups() {
        val ordinary = "b".repeat(32)
        val unsupported = "c".repeat(32)
        val invalid = "../bad"
        val games = listOf(hash, hash.uppercase(), ordinary, unsupported, invalid)
        val supported = setOf(hash, ordinary, invalid, "9".repeat(32))
        fun due() = cache().due(games, supported, setOf(ordinary), 2000000)
        assertEquals(listOf(hash),due())
        assertTrue(cache().keep(hash,14,body("set")))
        assertTrue(due().isEmpty())
        assertTrue(File(folder.root,"sets/$hash.json").setLastModified(1000000))
        assertEquals(listOf(hash),due())
        assertNotNull(cache().read(hash,14))
    }

    @Test fun restartAndAgeDoNotExpireDefinitions() {
        assertTrue(cache().keep(hash, 14, body("first")))
        val file = File(folder.root, "sets/$hash.json")
        assertTrue(file.setLastModified(1000000L))
        val saved = String(cache().read(hash.uppercase(), 14)!!)
        assertFalse(saved.contains("excluded"))
        assertEquals("Display", JSONObject(saved).getString("RichPresencePatch"))
        assertEquals("test-only rule", JSONObject(saved).getJSONArray("Sets").getString(0))
        assertNull(cache().read(hash, 15))
        assertNull(cache().read("f".repeat(32),14))
    }

    @Test fun rejectedRefreshKeepsGoodCopyUntilSuccess() {
        assertTrue(cache().keep(hash,14,body("first")))
        val before = cache().read(hash,14)!!
        for (bad in listOf(body("bad").put("Success", false), body("bad").put("GameId",23),
                body("bad").put("Sets",org.json.JSONArray()), body("bad").put("Sets", "broken"))) {
            assertFalse(cache().keep(hash,14,bad))
            assertArrayEquals(before,cache().read(hash,14))
        }
        assertTrue(cache().keep(hash,14,body("updated")))
        assertEquals("updated",JSONObject(String(cache().read(hash,14)!!)).getString("Title"))
    }

    @Test fun unfinishedWriteAndInvalidPaths() {
        assertFalse(cache().keep("../outside",14,body("bad")))
        assertTrue(cache().keep(hash,14,body("good")))
        File(folder.root, "sets/set-orphan.part").writeText("{")
        assertNotNull(cache().read(hash,14))
        File(folder.root, "sets/$hash.json").writeText("{")
        assertNull(cache().read(hash,14))
        assertTrue(cache().keep(hash,14,body("recovered")))
        assertNotNull(cache().read(hash,14))
    }

    @Test fun unavailableDestinationDoesNotClaimSuccess() {
        File(folder.root, "sets").writeText("unavailable")
        assertFalse(cache().keep(hash,14,body("new")))
        assertNull(cache().read(hash,14))
    }
}
