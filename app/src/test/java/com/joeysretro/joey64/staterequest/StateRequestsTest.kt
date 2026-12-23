package com.joeysretro.joey64.staterequest

import com.joeysretro.joey64.staterequest.StateRequests.Kind
import com.joeysretro.joey64.staterequest.StateRequests.Prefs
import com.joeysretro.joey64.staterequest.StateRequests.Ring
import com.joeysretro.joey64.staterequest.StateRequests.RingEntry
import com.joeysretro.joey64.staterequest.StateUpload.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateRequestsTest {
    @Test fun delayedAnswerRequiresTheSameEndedPlayAndEntry() {
        val state = e(0, quit - 600_000, true)
        val ring = Ring(900, quit, listOf(state))
        val ask = StateRequests.decide(md5a, StateRequests.parseWanted(wantedJson),
            Prefs(false, emptySet(), emptySet()), ring)!!
        assertTrue(StateRequests.currentRequest(ask, ring.copy()))
        assertFalse(StateRequests.currentRequest(ask, null))
        assertFalse(StateRequests.currentRequest(ask, ring.copy(quitAt = 0)))
        assertFalse(StateRequests.currentRequest(ask, ring.copy(quitAt = quit + 1)))
        assertFalse(StateRequests.currentRequest(ask, ring.copy(entries = listOf(state.copy(takenAt = state.takenAt + 1)))))
        assertFalse(StateRequests.currentRequest(ask.copy(state = state.copy(path = "other.raw")), ring))
        assertFalse(StateRequests.currentRequest(ask.copy(source = null), ring))
    }

    @Test fun missingOrRunningRingDoesNotAuthorizeCleanup() {
        val running = Ring(5, 0, emptyList())
        val ended = running.copy(quitAt = quit)
        assertFalse(StateRequests.sameEndedPlay(null, null))
        assertFalse(StateRequests.sameEndedPlay(running, running))
        assertFalse(StateRequests.sameEndedPlay(ended, running))
        assertFalse(StateRequests.sameEndedPlay(ended, ended.copy(quitAt = quit + 1)))
        assertTrue(StateRequests.sameEndedPlay(ended, ended.copy()))
    }

    private val md5a = "0123456789abcdef0123456789abcdef"
    private val md5b = "fedcba9876543210fedcba9876543210"
    private val wantedJson = """{"version":1,"games":[
        {"md5":"${md5a.uppercase()}","title":"Game A","kind":"gameplay","need":"Any level","why":"x","enough":3},
        {"md5":"$md5b","title":"Game B","kind":"problem","need":"The broken boss","why":"y","enough":1},
        {"md5":"nothex","kind":"gameplay"},
        {"md5":"$md5b","kind":"other"}]}"""

    @Test fun wantedListIsRead() {
        val w = StateRequests.parseWanted(wantedJson)
        assertEquals(setOf(md5a, md5b), w.keys)
        assertEquals(Kind.Gameplay, w[md5a]!!.kind)
        assertEquals("Any level", w[md5a]!!.need)
        assertEquals("Game A", w[md5a]!!.title)
        assertEquals(Kind.Problem, w[md5b]!!.kind)
    }

    @Test fun aBadWantedListIsEmpty() {
        assertTrue(StateRequests.parseWanted("").isEmpty())
        assertTrue(StateRequests.parseWanted("not json").isEmpty())
        assertTrue(StateRequests.parseWanted("""{"version":1}""").isEmpty())
    }

    @Test fun ringIsRead() {
        val r = StateRequests.parseRing("""{"version":1,"playSeconds":900,"quitAt":1000000,"entries":[
            {"path":"/data/user/0/p/files/states/ring/$md5a/0.raw","takenAt":500000,"playAt":400,"drew3d":true},
            {"path":"/x/../etc/passwd","takenAt":600000,"playAt":500,"drew3d":true},
            {"path":"/data/user/0/p/files/states/ring/$md5a/1.raw","takenAt":700000,"drew3d":false}]}""")!!
        assertEquals(900L, r.playSeconds)
        assertEquals(1000000L, r.quitAt)
        assertEquals(2, r.entries.size)
        assertEquals(400L, r.entries[0].playAt)
        assertEquals(0L, r.entries[1].playAt)
        assertNull(StateRequests.parseRing("nope"))
    }

    private fun e(n: Int, takenAt: Long, drew3d: Boolean, playAt: Long = 600) = RingEntry("/f/$n.raw", takenAt, drew3d, playAt)
    private val quit = 10_000_000L

    @Test fun gameplayTakesTheNewest3dStateWellBeforeTheQuit() {
        val ring = Ring(900, quit, listOf(
            e(0, quit - 600_000, true), e(1, quit - 300_000, true), e(2, quit - 200_000, false), e(3, quit - 30_000, true)))
        assertEquals("/f/1.raw", StateRequests.pick(ring, Kind.Gameplay)!!.path)
    }

    @Test fun unknownTimingCannotQualifyA3dTitleForGameplay() {
        val ring = StateRequests.parseRing("""{"playSeconds":300,"quitAt":500000,"entries":[
            {"path":"/f/0.raw","takenAt":300000,"drew3d":true},
            {"path":"/f/1.raw","takenAt":200000,"drew3d":true,"playAt":"bad"}]}""")!!
        assertNull(StateRequests.pick(ring, Kind.Gameplay))
        assertEquals("/f/0.raw", StateRequests.pick(ring, Kind.Problem)!!.path)
    }

    @Test fun skipImpossibleTimingButKeepEarlierValidGameplay() {
        val valid = e(0, quit - 120_000, true, 120)
        val bad = listOf(e(1, quit - 60_000, true, 301), e(2, 0, true, 120))
        assertNull(StateRequests.pick(Ring(300, quit, bad), Kind.Gameplay))
        assertEquals(valid, StateRequests.pick(Ring(300, quit, bad + valid), Kind.Gameplay))
    }

    @Test fun gameplayNeedsTwoMinutesOfPlayAtTheState() {
        val ring = Ring(900, quit, listOf(e(0, quit - 600_000, true, playAt = 600), e(1, quit - 300_000, true, playAt = 90)))
        assertEquals("/f/0.raw", StateRequests.pick(ring, Kind.Gameplay)!!.path)
        assertNull(StateRequests.pick(Ring(900, quit, listOf(e(1, quit - 300_000, true, playAt = 90))), Kind.Gameplay))
    }

    @Test fun aThreeMinutePlayPassesWithTheMinuteRing() {
        // The host's ring takes a state every 60 s: a 180 s play has one at 120 s, taken 60 s before the quit.
        val ring = Ring(180, quit, listOf(e(0, quit - 120_000, true, playAt = 60), e(1, quit - 60_000, true, playAt = 120)))
        assertEquals("/f/1.raw", StateRequests.pick(ring, Kind.Gameplay)!!.path)
    }

    @Test fun problemTakesAnyEarlyStateElseTheNewest() {
        val ring = Ring(900, quit, listOf(e(0, quit - 600_000, false), e(1, quit - 30_000, false)))
        assertEquals("/f/0.raw", StateRequests.pick(ring, Kind.Problem)!!.path)
        assertEquals("/f/1.raw", StateRequests.pick(Ring(900, quit, listOf(e(1, quit - 30_000, false))), Kind.Problem)!!.path)
    }

    @Test fun noQuitTimeNoPick() {
        val ring = Ring(900, 0, listOf(e(0, 1000, true)))
        assertNull(StateRequests.pick(ring, Kind.Gameplay))
        assertNull(StateRequests.pick(ring, Kind.Problem))
    }

    @Test fun decideFollowsTheAnswersAndPlayTime() {
        val wanted = StateRequests.parseWanted(wantedJson)
        val ring = Ring(900, quit, listOf(e(0, quit - 60_000, true, playAt = 120)))
        val none = Prefs(false, emptySet(), emptySet())
        assertNotNull(StateRequests.decide(md5a.uppercase(), wanted, none, ring))
        assertNull(StateRequests.decide("00000000000000000000000000000000", wanted, none, ring))
        assertNull(StateRequests.decide(md5a, wanted, none.copy(never = true), ring))
        assertNull(StateRequests.decide(md5a, wanted, none.copy(skipped = setOf(md5a)), ring))
        assertNull(StateRequests.decide(md5a, wanted, none.copy(sent = setOf(md5a)), ring))
        assertNull(StateRequests.decide(md5a, wanted, none, ring.copy(playSeconds = StateRequests.MIN_PLAY_SECONDS - 1)))
        assertNotNull(StateRequests.decide(md5a, wanted, none, ring.copy(playSeconds = StateRequests.MIN_PLAY_SECONDS)))
        assertNull(StateRequests.decide(md5a, wanted, none, null))
    }

    @Test fun serverAnswers() {
        val now = 1_000_000L
        assertEquals(Result.Sent, StateUpload.resultOf(204, null, 0, now))
        assertEquals(Result.Drop(done = true), StateUpload.resultOf(404, null, 0, now, "not wanted"))
        // The live server before its deploy: 404 "not found" (no route) waits, it doesn't stop the asks.
        assertEquals(Result.Later(now + 60_000), StateUpload.resultOf(404, null, 0, now, "not found"))
        assertEquals(Result.Drop(), StateUpload.resultOf(404, null, 12, now, "not found"))
        assertEquals(Result.Drop(done = true), StateUpload.resultOf(410, null, 11, now))
        assertEquals(Result.Drop(), StateUpload.resultOf(400, null, 0, now))
        assertEquals(Result.Drop(), StateUpload.resultOf(413, null, 0, now))
        assertEquals(Result.Later(now + 600_000), StateUpload.resultOf(429, 600, 0, now))
        assertEquals(Result.Later(now + 60_000), StateUpload.resultOf(429, 5, 0, now))
        assertEquals(Result.Later(now + 86_400_000), StateUpload.resultOf(429, 999_999, 0, now))
        assertEquals(Result.Later(now + 600_000), StateUpload.resultOf(503, 600, 0, now))
        assertEquals(Result.Later(now + 60_000), StateUpload.resultOf(-1, null, 0, now))
        assertEquals(Result.Later(now + 240_000), StateUpload.resultOf(-1, null, 2, now))
        assertEquals(Result.Later(now + 61_440_000), StateUpload.resultOf(500, null, 11, now))
        assertEquals(Result.Drop(), StateUpload.resultOf(503, null, 12, now))
    }

    /** Code audit 4, C-M2: "have enough" holds only while the wanted list has the same entry for the game. */
    @Test fun enoughFollowsTheWantedEntry() {
        val w = StateRequests.parseWanted(wantedJson)
        val a = w.getValue(md5a)
        val kept = setOf("$md5a|${StateRequests.entryOf(a)}")
        assertEquals(setOf(md5a), StateRequests.enoughFor(kept, w))
        // A new need for the same game: asked again.
        val changed = w + (md5a to a.copy(need = "The second level"))
        assertEquals(emptySet<String>(), StateRequests.enoughFor(kept, changed))
        // Off the list: nothing held.
        assertEquals(emptySet<String>(), StateRequests.enoughFor(kept, w - md5a))
    }

    /** Code audit 4, C-M3: past the cap the oldest go, never the Yes just queued. */
    @Test fun outboxCapDropsTheOldest() {
        val newestFirst = listOf("f", "e", "d", "c", "b", "a")
        assertEquals(listOf("a"), StateUpload.pastCap(newestFirst))
        assertEquals(emptyList<String>(), StateUpload.pastCap(newestFirst.take(5)))
    }
}
