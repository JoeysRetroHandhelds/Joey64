package com.joeysretro.joey64.saves

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TimedSaveClockTest {
    @Test fun legacyAndMalformedOptionsNeverEnableWrites() {
        for (bad in listOf(null, -1, 3, 60, true, "1", 1.5, 4294967297L)) {
            val o=SavesOptions.fromJson(JSONObject().put("timedMinutes",bad))
            assertEquals(SavesOptions(),o)
            val c=TimedSaveClock(o)
            assertFalse(c.due(0,true,true,false))
            assertFalse(c.due(Long.MAX_VALUE,true,true,false))
        }
    }

    @Test fun exactIntervalsIndependentOfRecoveryAndQuit() {
        for (minutes in listOf(1,2,5,10)) for (recovery in SavesOptions.RECOVERY_MINUTES) {
            val o=SavesOptions(saveOnQuit=false,recoveryMinutes=recovery,timedMinutes=minutes)
            assertEquals(o,SavesOptions.fromJson(JSONObject(o.toJson().toString())))
            val c=TimedSaveClock(o)
            assertFalse(c.due(0,true,true,false))
            assertFalse(c.due(minutes*60000L-1,true,true,false))
            assertTrue(c.due(minutes*60000L,true,true,false))
            assertFalse(c.due(minutes*60000L,true,true,false))
        }
    }

    @Test fun pausesAndBusyWritesNeverCreateCatchUpBursts() {
        val c=TimedSaveClock(SavesOptions(timedMinutes=1))
        assertFalse(c.due(0,true,true,false))
        assertFalse(c.due(30000,false,true,false))
        assertFalse(c.due(500000,true,true,false))
        assertFalse(c.due(529999,true,true,false))
        assertFalse(c.due(530000,true,true,true))
        assertTrue(c.due(999999,true,true,false))
        assertFalse(c.due(1000000,true,true,false))
    }

    @Test fun forbiddenModeClearsPendingWorkAndClockRollbackResets() {
        val c=TimedSaveClock(SavesOptions(timedMinutes=1))
        assertFalse(c.due(0,true,true,false))
        assertFalse(c.due(60000,true,true,true))
        assertFalse(c.due(60001,true,false,false))
        assertFalse(c.due(90000,true,true,false))
        assertFalse(c.due(140000,true,true,false))
        assertFalse(c.due(0,true,true,false))
        assertFalse(c.due(59999,true,true,false))
        assertTrue(c.due(60000,true,true,false))
    }

    /** Both clocks from the start of the game, checked once a second as the game screen does. */
    private fun play(minutes: Int, recoveryMinutes: Int, forS: Int, offsetMs: Long = 0, recoveryTakesMs: Long = 0): Pair<List<Long>, List<Long>> {
        val c = TimedSaveClock(SavesOptions(timedMinutes = minutes)); val r = RecoverySpacing()
        val timed = ArrayList<Long>(); val recovery = ArrayList<Long>()
        var next = recoveryMinutes * 60_000L + offsetMs; r.next(next)
        var busyUntil = 0L
        for (now in 0L..forS * 1000L step 1000L) {
            if (now < busyUntil) continue
            if (now >= next) { recovery += now; busyUntil = now + recoveryTakesMs; r.done(busyUntil); next = busyUntil + recoveryMinutes * 60_000L; r.next(next); continue }
            if (c.due(now, true, true, false, r.near(now))) timed += now
        }
        return timed to recovery
    }

    @Test fun timedSavesStayClearOfRecoveryAndAreNeverStarved() {
        for (m in listOf(1, 2, 5, 10)) for (rm in listOf(1, 2, 5)) for (offset in listOf(0L, -3000L, 3000L, 20_000L)) for (takes in listOf(0L, 4000L)) {
            val (timed, recovery) = play(m, rm, 3600, offset, takes)
            val say = "timed $m, recovery $rm, offset $offset, takes $takes"
            for (t in timed) for (r in recovery) {
                assertFalse("$say: timed at $t, recovery $r", t in r until r + takes + RecoverySpacing.GAP_MS)
                assertFalse("$say: timed at $t, recovery $r", t in r - RecoverySpacing.GAP_MS until r)
            }
            // Never more than the interval and the longest wait apart.
            var last = 0L
            for (t in timed) { assertTrue("$say: $last to $t", t - last <= m * 60_000L + TimedSaveClock.MAX_WAIT_MS + takes + 1000); last = t }
            assertTrue("$say: ${timed.size}", timed.size >= 3600 / (m * 60 + 21 + (takes / 1000).toInt()))
        }
    }

    @Test fun aRecoveryThatNeverEndsBeingNearDoesNotStopTimedSaves() {
        val c = TimedSaveClock(SavesOptions(timedMinutes = 1))
        val saves = (0..600L).filter { c.due(it * 1000, true, true, false, true) }
        assertEquals(listOf(80L, 160L, 240L, 320L, 400L, 480L, 560L), saves)
    }
}
