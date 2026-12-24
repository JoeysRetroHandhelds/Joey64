package com.joeysretro.joey64.achievements

import kotlinx.coroutines.launch
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The look-up's answer lands in the progress cache's shapes (what RaLists reads). */
class RaLibraryFetchTest {
    private val answer = JSONObject("""
        {"Success":true,"GameId":10,"Title":"Mario Kart 64","ImageIconUrl":"https://x/icon.png","Sets":[
          {"AchievementSetId":1,"GameId":10,"Title":"Mario Kart 64","Type":"core","Achievements":[
            {"ID":100,"Title":"A","Description":"d","Flags":3,"Points":5,"BadgeName":"111","Type":"missable"},
            {"ID":101,"Title":"B","Description":"d","Flags":3,"Points":10,"BadgeName":"112","BadgeURL":"https://x/b.png"},
            {"ID":102,"Title":"U","Description":"d","Flags":5,"Points":1,"BadgeName":"113"}]},
          {"AchievementSetId":2,"GameId":20,"Title":"Time Trials","Type":"bonus","Achievements":[
            {"ID":200,"Title":"T","Description":"d","Flags":3,"Points":25,"BadgeName":"114"}]}]}
    """)

    @get:org.junit.Rule val temp = org.junit.rules.TemporaryFolder()
    private val hash = "e".repeat(32)
    private fun history() = OfflineProgressStore(java.io.File(temp.root, "progress"))
    private fun definitions() = OfflineSets(java.io.File(temp.root, "sets")) { _, id -> id == 10 }

    @Test fun offlineDisplayRetainsKnownModesWithoutMakingUpDates() {
        answer.put("ConsoleId", 2)
        fun fetch(user: String, hard: Boolean) = RaLibraryFetch.forProfile(hash, user, answer,
            definitions(), history(), { user }) { h -> unlocks(if (h == 0 || hard) "[100]" else "[]") }
        val file = java.io.File(temp.root, "pending")
        fun queue() = RaUnlockQueue(file) {}
        fun cold(user: String, mode: Int, local: Int) {
            OfflineGame.clear()
            assertTrue(OfflineGame.prepare(definitions(), history(), queue(), user, hash, 1L, 10, RaOptions(), true))
            val rows = RaAchievement.parseList(OfflineGame.display(OfflineGame.badge.value!!)!!.second)
            assertEquals(mode, rows.single { it.id == 100 }.unlocked)
            assertEquals(local, rows.single { it.id == 101 }.unlocked)
            // Only the time it was recorded at here is known (1234 ms).
            assertEquals(if (local != 0) mapOf(101 to 1L) else emptyMap<Int, Long>(), rows.filter { it.unlockTime != 0L }.associate { it.id to it.unlockTime })
            assertTrue(OfflineGame.forLaunch(user, RaOptions(), true) == null)
        }
        try {
            assertTrue(fetch("Test", false) != null)
            cold("Test", 1, 0)
            assertTrue(fetch("Test", true) != null)
            cold("Test", 3, 0)
            assertTrue(OfflineGame.forLaunch("Test", RaOptions(), false)!!.session.record(101, 1234L))
            assertTrue(fetch("Second", false) != null)
            cold("Second", 1, 0)
            assertTrue(history().merge("Test", 10, emptySet()))
            cold("Test", 3, 1)
            assertFalse(queue().all().single().hardcore)
        } finally { OfflineGame.clear() }
    }

    @Test fun ordinaryLookupPreparesColdStartWithoutManuallySeedingProgress() {
        answer.put("ConsoleId", 2)
        fun fetch(user: String, ids: String) = RaLibraryFetch.forProfile(hash, user, answer,
            definitions(), history(), { user }) { mode -> unlocks(if (mode == 0) ids else "[]") }
        fun cold(user: String) = OfflineCasualSession.start(definitions(),
            RaUnlockQueue(java.io.File(temp.root, "queue.json")) {}, user, hash, 10,
            history().read(user, 10), true, false, OfflineBy.Joey64, true)
        assertTrue(fetch("Fixture", "[101,200]") != null)
        assertEquals(setOf(100), cold("fixture")!!.remaining())
        assertTrue(cold("Another") == null)
        assertTrue(fetch("Another", "[]") != null)
        assertEquals(setOf(100,101), cold("Another")!!.remaining())
        // Reset on the website: it can be earned again.
        assertTrue(fetch("Fixture", "[]") != null)
        assertEquals(setOf(100,101), cold("Fixture")!!.remaining())
    }

    @Test fun changedAccountOrIncompleteAnswersDoNotSeedColdProgress() {
        var active = "Fixture"
        fun lookup(request: (Int) -> JSONObject?) = RaLibraryFetch.forProfile(hash, "Fixture", answer,
            definitions(), history(), { active }, request)
        assertTrue(lookup { mode -> if (mode == 0) unlocks("[101]") else null } == null)
        assertTrue(lookup { active = "Other"; unlocks("[]") } == null)
        assertTrue(lookup { error("stale request") } == null)
        assertTrue(history().read("Fixture", 10) == null)
        assertTrue(history().read("Other", 10) == null)
        assertTrue(definitions().read(hash, 10) == null)
    }

    @Test fun rejectedDefinitionsDoNotClaimReadinessOrBlockOnlineDisplay() {
        val invalid = OfflineSets(java.io.File(temp.root, "sets")) { _, _ -> false }
        assertTrue(RaLibraryFetch.forProfile(hash, "Fixture", answer, invalid, history(),
            { "Fixture" }) { unlocks("[]") } != null)
        assertTrue(history().read("Fixture", 10) == null)
    }

    @Test fun playedGameWithFreshDefinitionsStillNeedsTheNewProfilesProgress() {
        val games = mapOf(hash to 10)
        fun due(user: String, ordinary: Set<String> = emptySet()): List<String> {
            val saved = history().savedGames(user)
            return definitions().due(games.keys, games.keys, ordinary, 0L) { games.getValue(it) !in saved }
        }
        fun fetch(user: String) = RaLibraryFetch.forProfile(hash, user, answer,
            definitions(), history(), { user }) { unlocks("[]") }
        assertTrue(fetch("First") != null)
        assertTrue(due("FIRST").isEmpty())
        assertEquals(listOf(hash), due("Second"))
        assertTrue(due("Second", setOf(hash)).isEmpty())
        assertTrue(fetch("Second") != null)
        assertTrue(due("Second").isEmpty())
        assertTrue(due("First").isEmpty())
    }

    private fun age(file: java.io.File) = assertTrue(file.setLastModified(1000L))

    @Test fun rejectedRulesKeepPriorCopyAndAllowLaterGames() = kotlinx.coroutines.runBlocking {
        val second = "d".repeat(32)
        val games = linkedMapOf(hash to 10, second to 12)
        val cache = OfflineSets(java.io.File(temp.root, "sets")) { bytes, id ->
            val body = JSONObject(String(bytes))
            body.getInt("GameId") == id && body.optString("Title") != "Unsupported"
        }
        assertTrue(cache.keep(hash, 10, answer))
        age(java.io.File(temp.root, "sets/$hash.json"))
        val original = cache.read(hash, 10)!!
        val calls = mutableListOf<Int>()
        var paced = 0
        RaLibraryFetch.backfill(games, games.keys, emptySet(), 2000L, "Fixture", cache, history(),
            { true }, { key -> JSONObject(answer.toString()).put("GameId", games.getValue(key))
                .put("Title", if (key == hash) "Unsupported" else "Playable") },
            { game, _ -> calls.add(game); unlocks("[]") }, { paced++ })
        assertTrue(original.contentEquals(cache.read(hash, 10)))
        assertTrue(cache.stale(hash, 2000L))
        assertTrue(history().read("Fixture", 10) == null)
        assertTrue(cache.read(second, 12) != null)
        assertTrue(history().read("Fixture", 12) != null)
        assertEquals(listOf(12), calls)
        assertEquals(2, paced)
    }

    @Test fun sharedFailuresStopBackfillWithoutSavingProgress() = kotlinx.coroutines.runBlocking {
        val games = linkedMapOf(hash to 10, "d".repeat(32) to 12)
        for (missingParser in listOf(true, false)) {
            val path = temp.newFile() // Cannot create the definitions directory here.
            val cache = OfflineSets(path) { _, _ ->
                if (missingParser) throw UnsatisfiedLinkError()
                true
            }
            val calls = mutableListOf<String>()
            RaLibraryFetch.backfill(games, games.keys, emptySet(), 2000L, "Fixture", cache, history(),
                { true }, { key -> calls.add(key); answer },
                { _, _ -> calls.add("progress"); unlocks("[]") }, { error("unexpected continuation") })
            assertEquals(if (missingParser) listOf(hash) else listOf(hash, "progress"), calls)
            assertTrue(history().read("Fixture", 10) == null)
        }
    }

    @Test fun mismatchedRefreshKeepsPlayedGameAndDoesNotStarveLaterEntries() = kotlinx.coroutines.runBlocking {
        val second = "d".repeat(32)
        val games = linkedMapOf(hash to 10, second to 0)
        val cache = OfflineSets(java.io.File(temp.root, "sets")) { bytes, id ->
            JSONObject(String(bytes)).getInt("GameId") == id
        }
        assertTrue(cache.keep(hash, 10, answer))
        age(java.io.File(temp.root, "sets/$hash.json"))
        val original = cache.read(hash, 10)!!
        val calls = mutableListOf<Int>()
        var paced = 0
        RaLibraryFetch.backfill(games, games.keys, emptySet(), 2000L, "Fixture", cache, history(),
            { true }, { key -> JSONObject(answer.toString()).put("GameId", if (key == hash) 11 else 12) },
            { game, _ -> calls.add(game); unlocks("[]") }, { paced++ })
        assertTrue(original.contentEquals(cache.read(hash, 10)))
        assertTrue(cache.stale(hash, 2000L))
        assertTrue(history().read("Fixture", 11) == null)
        assertTrue(cache.read(second, 12) != null)
        assertEquals(listOf(12), calls)
        assertEquals(2, paced)
    }

    @Test fun localReceiptDoesNotPostponeOverdueProfileRefresh() = kotlinx.coroutines.runBlocking {
        val games = mapOf(hash to 10)
        val calls = mutableListOf<String>()
        suspend fun scan(remote: String) {
            calls.clear()
            RaLibraryFetch.backfill(games, games.keys, emptySet(), 2000L, "Fixture", definitions(), history(),
                { true }, { calls.add("set"); answer }, { _, mode ->
                    calls.add("h$mode")
                    unlocks(remote)
                }, {})
        }
        scan("[]")
        val file = java.io.File(temp.root, "progress").walk().single { it.name == "10.json" }
        age(file)
        val queue = RaUnlockQueue(java.io.File(temp.root, "synthetic.json")) {}
        assertTrue(queue.add(RaUnlockQueue.Award("Fixture",100,hash,0,false), 1000L))
        assertEquals(1, OfflineCasualReplay(queue).replay("Fixture", 9000L, { true },
            { history().merge(it.user, 10, setOf(it.id)) }) { _, _ -> OfflineCasualReplay.Result.Accepted })
        assertEquals(setOf(100), history().read("Fixture",10)!!.earned)
        scan("[100,101]")
        assertEquals(listOf("h0","h1"), calls)
        assertEquals(setOf(100,101), history().read("Fixture",10)!!.earned)
        assertEquals(setOf(100,101), history().read("Fixture",10)!!.hardcore)
        scan("[100,101]")
        assertTrue(calls.isEmpty())
    }

    @Test fun profileScanRequestBudget() = kotlinx.coroutines.runBlocking {
        val second = "d".repeat(32)
        val games = linkedMapOf(hash to 10, second to 10)
        val modes = mutableListOf<String>()
        suspend fun scan(user: String, empty: Boolean = false, skip: Set<String> = emptySet()): String {
            modes.clear()
            RaLibraryFetch.backfill(games, games.keys, skip, 2000L, user, definitions(), history(),
                { true }, { modes.add("set"); answer }, { id, mode ->
                    assertEquals(10, id)
                    modes.add("h$mode")
                    unlocks(if (empty) "[]" else "[101]")
                }, {})
            return modes.joinToString()
        }
        assertEquals("", scan("First", skip = games.keys))
        assertEquals("set, h0, h1, set", scan("First"))
        assertEquals(setOf(101), history().read("First",10)!!.hardcore)
        assertEquals("", scan("first"))
        assertEquals("h0", scan("Second", empty = true))
        assertEquals("", scan("First"))
        assertEquals("h0, h1", scan("Third"))
        assertEquals("", scan("Third"))
        age(java.io.File(temp.root,"sets/$hash.json"))
        assertEquals("set", scan("First"))
        java.io.File(temp.root,"progress").walk().filter { it.isFile }.forEach { age(it) }
        assertEquals("h0, h1", scan("First"))
        assertEquals("", scan("First"))
        age(java.io.File(temp.root,"sets/$hash.json"))
        assertEquals("set, h0", scan("Second", empty = true))
        assertEquals("", scan("Second"))
        assertEquals(setOf(101), history().read("First",10)!!.earned)
    }

    @Test fun stopScanAtEachCancellationBoundary() = kotlinx.coroutines.runBlocking {
        for (stop in 0..3) {
            val calls = mutableListOf<String>()
            val job = kotlinx.coroutines.Job()
            val work = kotlinx.coroutines.CoroutineScope(job)
            if (stop == 0) job.cancel()
            val task = work.launch {
                RaLibraryFetch.backfill(mapOf(hash to 10), setOf(hash), emptySet(), 2000L, "Fixture",
                    definitions(), history(), { true }, {
                        calls.add("set")
                        if (stop == 1) job.cancel()
                        answer
                    }, { _, mode ->
                        calls.add("h$mode")
                        if (calls.size == stop) job.cancel()
                        unlocks("[101]")
                    }, { error("unexpected continuation") })
            }
            task.join()
            assertEquals(listOf("set","h0","h1").take(stop), calls)
            assertTrue(history().read("Fixture",10) == null)
            assertTrue(definitions().read(hash,10) == null)
        }
    }

    @Test fun switchOrFailureStopsBeforeNextGame() = kotlinx.coroutines.runBlocking {
        val games = linkedMapOf(hash to 10, "f".repeat(32) to 20)
        for (switch in listOf(true,false)) {
            var active = true
            val calls = mutableListOf<String>()
            RaLibraryFetch.backfill(games, games.keys, emptySet(), 2000L, "Fixture",
                definitions(), history(), { active }, { calls.add("set"); answer }, { _, mode ->
                    calls.add("h$mode")
                    if (switch) { active = false; unlocks("[101]") } else null
                }, { error("unexpected continuation") })
            assertEquals(listOf("set","h0"), calls)
            assertTrue(history().read("Fixture",10) == null)
        }
    }

    @Test fun countsAndSets() {
        val (game, listJson) = RaLibraryFetch.build("ABC", answer, setOf(101, 200))!!
        assertEquals(10, game.getInt("id"))
        assertEquals("abc", game.getString("hash"))
        assertEquals(3, game.getInt("achievements"))
        assertEquals(2, game.getInt("unlocked"))
        assertEquals(40, game.getInt("points"))
        assertEquals(35, game.getInt("pointsUnlocked"))
        assertTrue(game.getBoolean("fetched"))
        val g = RaGame.parse(1, game, 0)
        assertEquals(2, g.sets.size)
        assertEquals("Time Trials", g.sets[1].title)
        assertEquals(1, g.sets[1].unlocked)

        val list = RaAchievement.parseList(listJson)
        assertEquals(4, list.size)
        val a = list.first { it.id == 100 }
        assertFalse(a.isUnlocked); assertTrue(a.missable)
        assertEquals("https://media.retroachievements.org/Badge/111_lock.png", a.badgeLocked)
        val b = list.first { it.id == 101 }
        assertTrue(b.isUnlocked); assertEquals("https://x/b.png", b.badge); assertEquals(RaAchievement.UNLOCKED, b.section)
        assertEquals(RaAchievement.UNOFFICIAL, list.first { it.id == 102 }.section)
        assertEquals(20, list.first { it.id == 200 }.set)
    }

    @Test fun oneSetHasNoSetsList() {
        val one = JSONObject(answer.toString()).apply { put("Sets", getJSONArray("Sets").apply { remove(1) }) }
        val (game, _) = RaLibraryFetch.build("abc", one, emptySet())!!
        assertFalse(game.has("sets"))
        assertEquals(0, game.getInt("unlocked"))
    }

    /** The server's Unknown Emulator warning is listed but never counted, earned or not (2026-12-14: it showed as earned). */
    @Test fun warningNotCounted() {
        val withWarn = JSONObject(answer.toString())
        withWarn.getJSONArray("Sets").getJSONObject(0).getJSONArray("Achievements").put(JSONObject(
            """{"ID":${RaAchievement.WARNING_ID},"Title":"Warning: Unknown Emulator","Description":"d","Flags":3,"Points":0,"BadgeName":"0"}"""))
        val (game, listJson) = RaLibraryFetch.build("abc", withWarn, setOf(101, 200, RaAchievement.WARNING_ID))!!
        assertEquals(3, game.getInt("achievements"))
        assertEquals(2, game.getInt("unlocked"))
        assertEquals(RaLibraryFetch.FETCH_VERSION, game.getInt("fetchedV"))
        val g = RaGame.parse(1, game, 0)
        assertEquals(2, g.sets[0].achievements)
        assertEquals(1, g.sets[0].unlocked)
        assertTrue(RaAchievement.parseList(listJson).any { it.isWarning })
    }

    private fun unlocks(ids: String) = JSONObject("""{"Success":true,"UserUnlocks":$ids}""")

    @Test fun failedHardcoreLookupCannotBeCachedAsCasual() {
        for (failure in listOf(null, JSONObject(), JSONObject("""{"Success":false}"""), unlocks("[null]"))) {
            val calls = mutableListOf<Int>()
            val result = RaLibraryFetch.fetched("abc",answer) { mode ->
                calls += mode
                if (mode == 0) unlocks("[101]") else failure
            }
            assertEquals(listOf(0,1),calls)
            org.junit.Assert.assertNull(result)
        }
    }

    @Test fun malformedUnlocksDoNotProduceAFreshProgressRecord() {
        for (bad in listOf("[null]","[0]","[-2]","[101,{}]","[1.5]")) {
            org.junit.Assert.assertNull(RaLibraryFetch.fetched("abc",answer) { unlocks(bad) })
        }
    }

    @Test fun validEmptyAndHardcoreAnswersRemainDistinct() {
        val empty = RaLibraryFetch.fetched("abc",answer) { mode ->
            assertEquals(0,mode)
            unlocks("[]")
        }!!
        assertEquals(0,empty.first.getInt("unlocked"))
        for (hard in listOf(false,true)) {
            val result = RaLibraryFetch.fetched("abc",answer) { mode ->
                unlocks(if (mode == 0 || hard) "[101]" else "[]")
            }!!
            val row = RaAchievement.parseList(result.second).first { it.id == 101 }
            assertEquals(if (hard) 3 else 1,row.unlocked)
            assertEquals(0L,row.unlockTime)
        }
    }

    /** Hardcore unlocks are marked Hardcore (h=0 alone showed them Casual), and look-ups carry no unlock time. */
    @Test fun hardcoreMarkedNoTime() {
        val (_, listJson) = RaLibraryFetch.build("abc", answer, setOf(101, 200), setOf(200))!!
        val list = RaAchievement.parseList(listJson)
        assertEquals(1, list.first { it.id == 101 }.unlocked)
        assertEquals(3, list.first { it.id == 200 }.unlocked)
        assertEquals(0L, list.first { it.id == 200 }.unlockTime)
    }
}
