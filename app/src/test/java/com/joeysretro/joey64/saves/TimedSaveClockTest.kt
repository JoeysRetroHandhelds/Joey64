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
}
