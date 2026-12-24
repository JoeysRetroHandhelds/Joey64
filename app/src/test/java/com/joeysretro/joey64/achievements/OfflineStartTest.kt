package com.joeysretro.joey64.achievements

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files

/** Starting a game without a connection, as the app does it. */
class OfflineStartTest {
    @Test fun `no network, or one that never answered, starts from the kept set`() {
        assertTrue(OfflineGame.disconnected(internet = false, checked = false, signedIn = false))
        assertTrue(OfflineGame.disconnected(internet = false, checked = false, signedIn = true))
        assertTrue(OfflineGame.disconnected(internet = true, checked = false, signedIn = false))
        // A network Android's check can't pass, where RetroAchievements answered all the same.
        assertFalse(OfflineGame.disconnected(internet = true, checked = false, signedIn = true))
        assertFalse(OfflineGame.disconnected(internet = true, checked = true, signedIn = false))
    }

    @Test fun `only no answer counts as RetroAchievements being out of reach, a refusal doesn't`() {
        fun none(status: Int, s: String?) = OfflineGame.noAnswer(status, s?.toByteArray())
        assertTrue(none(-2, null)); assertTrue(none(503, "<html>")); assertTrue(none(429, "{}")); assertTrue(none(521, null))
        assertTrue(none(500, "{\"Success\":false}"))
        // A Wi-Fi's own sign-in page, or an empty answer.
        assertTrue(none(200, "<!DOCTYPE html>")); assertTrue(none(200, "")); assertTrue(none(200, null))
        assertFalse(none(200, "{\"Success\":true}")); assertFalse(none(200, "\r\n {\"Success\":true}"))
        assertFalse(none(401, "{\"Success\":false,\"Code\":\"expired_token\"}"))
    }

    @Test fun `an unlock shows in the library's kept set once, its counts with it`() {
        val sets = JSONObject("""{"GameId":10,"Title":"Game","Sets":[
            {"GameId":10,"Achievements":[{"ID":1,"Points":5,"Flags":3,"Title":"A"},{"ID":2,"Points":10,"Flags":3,"Title":"B"}]},
            {"GameId":11,"Achievements":[{"ID":3,"Points":25,"Flags":3,"Title":"C"}]}]}""")
        val (game, list) = RaLibraryFetch.build("0".repeat(32), sets, setOf(1))!!
        val (g, l) = RaCache.earned(game.toString(), list, 2, 1_800_000_123_456)!!
        assertEquals(2, g.getInt("unlocked")); assertEquals(15, g.getInt("pointsUnlocked"))
        assertEquals(2, g.getJSONArray("sets").getJSONObject(0).getInt("unlocked"))
        assertEquals(0, g.getJSONArray("sets").getJSONObject(1).getInt("unlocked"))
        val b = JSONArray(l).getJSONObject(1)
        assertEquals(1_800_000_123, b.getLong("unlockTime")); assertEquals(RaAchievement.UNLOCKED, b.getInt("bucket"))
        assertTrue(RaAchievement.parseList(l).single { it.id == 2 }.isUnlocked)
        assertNull(RaCache.earned(g.toString(), l, 2, 1_900_000_000_000))
        assertNull(RaCache.earned(g.toString(), l, 99, 1_900_000_000_000))
    }

    @Test fun `only an answer that says the account has it counts as earned`() {
        fun earned(s: String) = RaUnlockQueue.earned(s.toByteArray())
        assertTrue(earned("""{"Success":true,"AchievementID":5}"""))
        assertTrue(earned("""{"Success":false,"Error":"User already has this achievement unlocked."}"""))
        assertFalse(earned("""{"Success":false,"Error":"Achievement not found."}"""))
        assertFalse(earned("<html>")); assertFalse(RaUnlockQueue.earned(null))
    }

    @Test fun `signing out forgets that player's progress only`() {
        val dir = Files.createTempDirectory("ra").toFile()
        try {
            val store = OfflineProgressStore(dir)
            assertTrue(store.merge("One", 10, setOf(1))); assertTrue(store.merge("Two", 10, setOf(2)))
            store.clear("one"); store.clear("")
            assertNull(store.read("One", 10)); assertEquals(setOf(2), store.read("Two", 10)!!.earned)
        } finally { dir.deleteRecursively() }
    }
}
