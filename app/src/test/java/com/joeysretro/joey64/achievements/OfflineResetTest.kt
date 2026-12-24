package com.joeysretro.joey64.achievements

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** An achievement reset on the website goes from the offline record and the lists; an unlock made here never does. */
class OfflineResetTest {
    @get:Rule val folder = TemporaryFolder()
    private val hash = "a".repeat(32)
    private val shown = mutableListOf<Triple<Int, Set<Int>, Set<Int>>>()
    private fun history() = OfflineProgressStore(File(folder.root, "history"))
    private fun queue() = RaUnlockQueue(File(folder.root, "unsent.json")) {}
    private fun sets() = OfflineSets(File(folder.root, "sets")) { _, id -> id == 14 }
    private fun seed() = assertTrue(sets().keep(hash, 14, JSONObject("""{"Success":true,"GameId":14,"ConsoleId":2,"Title":"T","Sets":[{"Type":"core","GameId":14,"Achievements":[
        {"ID":42,"Flags":3,"Points":5},{"ID":43,"Flags":3,"Points":10},{"ID":44,"Flags":3,"Points":25}]}]}""")))
    private fun answer(vararg ids: Int) = JSONObject().put("Success", true).put("UserUnlocks", JSONArray(ids.toList()))
    private fun ask(user: String = "Test", current: () -> Boolean = { true }, request: (Int) -> JSONObject?) =
        RaLibraryFetch.keepAnswer(history(), user, 14, current, { g, e, h -> shown += Triple(g, e, h) }, request)
    private fun session(user: String = "Test") = OfflineCasualSession.start(sets(), queue(), user, hash, 14,
        history().read(user, 14), true, false, OfflineBy.Joey64, true)
    private fun award(id: Int, hard: Boolean = false) = RaUnlockQueue.Award("Test", id, hash, 0, hard)

    @After fun clear() { OfflineGame.clear(); for (u in listOf("Test", "Other")) history().clear(u) }

    @Test fun aResetAchievementCanBeEarnedOfflineAgain() {
        seed()
        assertTrue(ask { h -> if (h == 0) answer(42, 43) else answer(43) })
        assertEquals(setOf(44), session()!!.remaining())
        assertTrue(ask { h -> if (h == 0) answer(43) else answer() })
        assertEquals(setOf(43), history().read("Test", 14)!!.earned)
        assertTrue(history().read("Test", 14)!!.hardcore.isEmpty())
        assertEquals(setOf(42, 44), session()!!.remaining())
        assertTrue(session()!!.record(42, 5_000))
        assertEquals(Triple(14, setOf(43), emptySet<Int>()), shown.last())
    }

    @Test fun aQueuedUnlockSurvivesTheAnswerAndLeavesNothingBehindWhenRefused() {
        seed()
        assertTrue(ask { answer() })
        assertTrue(session()!!.record(42, 5_000))
        assertTrue(ask { answer() })
        val s = session()!!
        assertEquals(setOf(43, 44), s.remaining())
        assertEquals(1, s.pendingAtStart)
        assertTrue(queue().acknowledge(queue().all().single()))
        assertEquals(setOf(42, 43, 44), session()!!.remaining())
    }

    @Test fun anUnlockConfirmedDuringTheLookUpStays() {
        assertTrue(ask { answer() })
        assertTrue(ask { h ->
            if (h == 0) history().run { note("Test", 14, 42, true); merge("Test", 14, setOf(42), setOf(42)) }
            answer()
        })
        assertEquals(setOf(42), history().read("Test", 14)!!.earned)
        assertEquals(setOf(42), history().read("Test", 14)!!.hardcore)
        assertEquals(Triple(14, setOf(42), setOf(42)), shown.last())
        // A later look-up has the server's word on it.
        assertTrue(ask { answer() })
        assertTrue(history().read("Test", 14)!!.earned.isEmpty())
    }

    @Test fun aFailedOrPartialAnswerChangesNothing() {
        assertTrue(ask { h -> if (h == 0) answer(42, 43) else answer(43) })
        val before = history().read("Test", 14)
        history().askAgain("Test", 14)
        val time = history().answeredAt("Test", 14)
        shown.clear()
        val bad = listOf<(Int) -> JSONObject?>({ null }, { h -> if (h == 0) answer(42) else null }, { JSONObject("""{"Success":false}""") },
            { JSONObject("""{"Success":true}""") }, { JSONObject("""{"Success":true,"UserUnlocks":[42,"x"]}""") })
        for (b in bad) assertFalse(ask(request = b))
        assertEquals(before, history().read("Test", 14))
        assertEquals(time, history().answeredAt("Test", 14))
        assertTrue(shown.isEmpty())
    }

    @Test fun signingOutDuringTheLookUpKeepsNothing() {
        assertTrue(ask { answer(42) })
        var user: String? = "Test"
        assertFalse(ask(current = { user == "Test" }) { user = null; history().clear("Test"); answer(42) })
        assertNull(history().read("Test", 14))
        assertFalse(history().replace("Test", 14, setOf(42), emptySet(), 0) { false })
        assertNull(history().read("Test", 14))
    }

    @Test fun accountsAndModesAreKeptApart() {
        assertTrue(ask("Other") { h -> if (h == 0) answer(44) else answer(44) })
        assertTrue(ask { h -> if (h == 0) answer(42, 43) else answer(43) })
        assertEquals(setOf(42, 43) to setOf(43), history().read("Test", 14)!!.let { it.earned to it.hardcore })
        // Hardcore reset, Casual kept.
        assertTrue(ask { h -> if (h == 0) answer(42, 43) else answer() })
        assertEquals(setOf(42, 43) to emptySet<Int>(), history().read("Test", 14)!!.let { it.earned to it.hardcore })
        assertEquals(setOf(44), history().read("Other", 14)!!.hardcore)
    }

    private val game = """{"id":14,"title":"T","achievements":3,"unlocked":2,"points":40,"pointsUnlocked":15,"beaten":100,"completed":200}"""
    private val list = """[{"id":42,"points":5,"unlocked":1,"unlockTime":1000,"state":2,"type":2,"sectionType":2},
        {"id":43,"points":10,"unlocked":3,"unlockTime":2000,"state":2,"sectionType":2},{"id":44,"points":25,"unlocked":0,"unlockTime":0,"state":1,"sectionType":1}]"""
    private fun rows(json: String) = RaAchievement.parseList(json).associateBy { it.id }

    @Test fun theShownListFollowsTheAnswer() {
        assertNull(RaCache.answered(game, list, setOf(42, 43), setOf(43)))
        val (g, l) = RaCache.answered(game, list, setOf(43, 44), emptySet())!!
        assertEquals(listOf(2, 35, 0, 0), listOf("unlocked", "pointsUnlocked", "beaten", "completed").map { g.getInt(it) })
        val r = rows(l)
        assertEquals(listOf(0, 1, 1), (42..44).map { r[it]!!.unlocked })
        assertEquals(listOf(0L, 2000L, 0L), (42..44).map { r[it]!!.unlockTime })
        assertEquals(RaAchievement.LOCKED, r[42]!!.section)
    }

    @Test fun aSubsetsUnlocksOnlyGrow() {
        val sets = JSONObject(game).put("sets", JSONArray("""[{"id":14,"achievements":3,"unlocked":2,"pointsUnlocked":15},{"id":20,"achievements":1,"unlocked":1,"pointsUnlocked":7}]""")).toString()
        val rows = JSONArray(list)
        for (i in 0 until rows.length()) rows.getJSONObject(i).put("set", 14)
        rows.put(JSONObject("""{"id":90,"points":7,"unlocked":1,"set":20,"sectionType":2}"""))
        val (g, l) = RaCache.answered(sets, rows.toString(), setOf(43), setOf(43))!!
        assertEquals(1, rows(l)[90]!!.unlocked)
        assertEquals(1, g.getInt("unlocked"))
        assertEquals(listOf(1, 1), (0..1).map { g.getJSONArray("sets").getJSONObject(it).getInt("unlocked") })
    }

    @Test fun waitingUnlocksAreMarkedUntilSentAndGoWhenRefused() {
        val u = RaUnlockQueue.Unlock("Test", 44, hash, 9_000_000)
        val (g, l) = RaCache.withWaiting(game, list, listOf(u))
        assertEquals(3, JSONObject(g).getInt("unlocked"))
        val r = rows(l)
        assertEquals(listOf(44), r.values.filter { it.waiting }.map { it.id })
        assertEquals(9_000L, r[44]!!.unlockTime)
        assertEquals(game to list, RaCache.withWaiting(game, list, emptyList()))
        // Taken: earned, at its time. Refused: as it was before.
        val (tg, tl) = RaCache.taken(game, list, 44, true, u.atMs)!!
        assertEquals(3 to 9_000L, rows(tl)[44]!!.let { it.unlocked to it.unlockTime })
        // A look-up put it in while it waited: it still gets its date when it's sent.
        val (ag, al) = RaCache.answered(game, list, setOf(42, 43, 44), setOf(43))!!
        assertEquals(0L, rows(al)[44]!!.unlockTime)
        val (dg, dl) = RaCache.taken(ag.toString(), al, 44, false, u.atMs)!!
        assertEquals(3 to 9_000L, dg.getInt("unlocked") to rows(dl)[44]!!.unlockTime)
        assertNull(RaCache.taken(dg.toString(), dl, 44, false, 1L))
        val (rg, rl) = RaCache.put(tg.toString(), tl, 44, 0)!!
        assertEquals(2, rg.getInt("unlocked"))
        assertFalse(rows(rl)[44]!!.isUnlocked)
    }

    @Test fun aRunningPlayFollowsWhatWasSentAndWhatWasRefused() {
        seed()
        assertTrue(ask { answer() })
        assertTrue(OfflineGame.prepare(sets(), history(), queue(), "Test", hash, 1, 14, RaOptions(), true))
        val play = OfflineGame.forLaunch("Test", RaOptions(), false)!!
        assertTrue(OfflineGame.activated(play))
        for (id in listOf(42, 43)) {
            val done = CountDownLatch(1)
            OfflineGame.earned(play.generation, id, "Test") { _, _, _ -> done.countDown() }
            assertTrue(done.await(5, TimeUnit.SECONDS))
        }
        fun now() = OfflineGame.active.value!!.badge.let { it.earned to it.pending }
        assertEquals(2 to 2, now())
        OfflineGame.delivered("Test", 999)
        assertEquals(2 to 2, now())
        OfflineGame.delivered("Test", 42)
        assertEquals(2 to 1, now())
        // Sent: its own date in the pause menu, as in the library.
        val shown = rows(OfflineGame.pauseDisplay(OfflineGame.active.value!!, "Test")!!.second)
        assertTrue(shown[42]!!.unlockTime > 1_700_000_000L)
        assertEquals(0L, shown[44]!!.unlockTime)
        OfflineGame.delivered("Test", 43, refused = true)
        assertEquals(1 to 0, now())
        assertTrue(43 in play.session.remaining())
    }

    @Test fun theQueueSaysWhenItChanges() {
        val was = RaUnlockQueue.changes.value
        assertTrue(queue().add(award(42), 1_000))
        assertEquals(was + 1, RaUnlockQueue.changes.value)
        assertTrue(queue().acknowledge(queue().all().single()))
        assertEquals(was + 2, RaUnlockQueue.changes.value)
    }

    @Test fun anEarlierSendTakesTheLaterOnesPlace() {
        val on = Executors.newSingleThreadScheduledExecutor()
        try {
            val sent = java.util.concurrent.LinkedBlockingQueue<Long>()
            val timer = SendTimer(on) { sent += System.nanoTime() }
            timer.within(60_000)
            timer.within(20)
            timer.within(5_000) // doesn't push it back
            assertTrue(sent.poll(3, TimeUnit.SECONDS) != null)
            assertNull(sent.poll(200, TimeUnit.MILLISECONDS))
            timer.within(0)
            assertTrue(sent.poll(3, TimeUnit.SECONDS) != null)
        } finally { on.shutdownNow() }
    }
}
