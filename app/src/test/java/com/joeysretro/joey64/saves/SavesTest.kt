package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.screens.quitAgo
import com.joeysretro.joey64.states.StateSlots
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class SavesTest {
    @Test fun defaultsAreHowJoey64WorkedBefore() {
        val d = SavesOptions()
        assertTrue(d.saveOnQuit)
        assertEquals(ContinueOnPlay.Ask, d.continueOnPlay)
        assertEquals(1, d.quitSaves)
        assertEquals(2, d.recoveryMinutes)
        assertEquals(BackupWhen.OnStart, d.backups)
    }

    @Test fun jsonRoundTripAndBadValuesFallBack() {
        val o = SavesOptions(false, ContinueOnPlay.Ask, 5, BackupWhen.Daily, 10, 0)
        assertEquals(o, SavesOptions.fromJson(JSONObject(o.toJson().toString())))
        val bad = SavesOptions.fromJson(JSONObject("""{"quitSaves":7,"recoveryMinutes":3,"continueOnPlay":"Maybe"}"""))
        assertEquals(SavesOptions(), bad)
    }

    private fun at(s: String) = SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).parse(s)!!.time

    @Test fun backupNamesBelongToOneGameOnly() {
        val names = listOf("Mario 2026-11-07 1530.srm", "Mario Kart 64 2026-11-07 1531.srm", "Mario 2026-11-06 0900.srm",
            "Mario 2026-11-07 1530-2.srm", "Mario notes.srm", "Mario 2026-11-07 1530.srm.part")
        assertEquals(listOf("Mario 2026-11-06 0900.srm", "Mario 2026-11-07 1530.srm", "Mario 2026-11-07 1530-2.srm"), BackupRules.backupsOf("Mario", names))
        assertEquals(listOf("Mario Kart 64 2026-11-07 1531.srm"), BackupRules.backupsOf("Mario Kart 64", names))
    }

    @Test fun freeNameAndKeeping() {
        val now = at("2026-11-07 1530")
        assertEquals("Zelda 2026-11-07 1530.srm", BackupRules.freeName("Zelda", now, emptySet()))
        val rotated = setOf("Zelda 2026-11-07 1530-2.srm", "Zelda 2026-11-07 1530-10.srm")
        assertEquals("Zelda 2026-11-07 1530-11.srm", BackupRules.freeName("Zelda", now, rotated))
        assertEquals("Zelda 2026-11-07 1530-3.srm", BackupRules.freeName("Zelda", now, setOf("Zelda 2026-11-07 1530.srm", "Zelda 2026-11-07 1530-2.srm")))
        assertEquals(listOf("a", "b"), BackupRules.toRemove(listOf("a", "b", "c", "d", "e", "f", "g"), 5))
        assertEquals(emptyList<String>(), BackupRules.toRemove(listOf("a"), 5))
        assertEquals(at("2026-11-07 1530"), BackupRules.stampOf("Zelda", "Zelda 2026-11-07 1530-2.srm"))
    }

    @Test fun dailyWaitsForANewDay() {
        assertFalse(BackupRules.due(BackupWhen.Daily, at("2026-11-07 0100"), at("2026-11-07 2300")))
        assertTrue(BackupRules.due(BackupWhen.Daily, at("2026-11-06 2300"), at("2026-11-07 0100")))
        assertTrue(BackupRules.due(BackupWhen.OnStart, at("2026-11-07 1530"), at("2026-11-07 1530")))
        assertFalse(BackupRules.due(BackupWhen.Off, 0, at("2026-11-07 1530")))
    }

    @Test fun quitSaveSlots() {
        assertEquals(StateSlots.AUTO, StateSlots.auto(1))
        assertEquals("Mario.state.auto", StateSlots.fileName("Mario", StateSlots.auto(1)))
        assertEquals("Mario.state.auto2", StateSlots.fileName("Mario", StateSlots.auto(2)))
        assertEquals("Mario.state.auto10", StateSlots.fileName("Mario", StateSlots.auto(10)))
        assertEquals("Mario.state9", StateSlots.fileName("Mario", 10))
        assertEquals("Auto save state 3", StateSlots.label(com.joeysretro.joey64.TestWords, StateSlots.auto(3)))
        assertEquals("Slot 4", StateSlots.label(com.joeysretro.joey64.TestWords, 4))
        assertTrue(StateSlots.isAuto(StateSlots.auto(10)))
        assertFalse(StateSlots.isAuto(StateSlots.auto(10) + 1))
        assertFalse(StateSlots.isAuto(5))
    }

    @Test fun quitAgoText() {
        val now = 10_000_000_000L
        val w = com.joeysretro.joey64.TestWords
        assertEquals("less than a minute ago", quitAgo(now - 30_000, now, w))
        assertEquals("5 minutes ago", quitAgo(now - 5 * 60_000, now, w))
        assertEquals("2 hours ago", quitAgo(now - 2 * 3_600_000, now, w))
        assertEquals("yesterday", quitAgo(now - 30 * 3_600_000L, now, w))
        assertEquals("3 days ago", quitAgo(now - 3 * 86_400_000L, now, w))
    }

    @Test fun prefsJsonKeepsTypes() {
        val j = AppBackup.prefsToJson(mapOf("a" to true, "b" to 3, "c" to 4L, "d" to "x", "e" to setOf("p")))
        assertEquals("b", j.getJSONObject("a").getString("t"))
        assertEquals("i", j.getJSONObject("b").getString("t"))
        assertEquals("l", j.getJSONObject("c").getString("t"))
        assertEquals("ss", j.getJSONObject("e").getString("t"))
    }

    @Test fun texturePacksArentSettings() {
        assertTrue(AppBackup.settingsFile("video/all.json"))
        assertTrue(AppBackup.settingsFile("video/games/Paper Mario (USA).json"))
        assertTrue(AppBackup.settingsFile("video/slang/crt/crt-geom.slangp"))
        assertTrue(AppBackup.settingsFile("controls/all.json"))
        assertFalse(AppBackup.settingsFile("video/texpacks"))
        assertFalse(AppBackup.settingsFile("video/texpacks/run/PAPER MARIO_HIRESTEXTURES.hts"))
        assertFalse(AppBackup.settingsFile("video/texpacks/folders.json"))
        assertFalse(AppBackup.settingsFile("video/texpacks/conv/x/GOLDENEYE_HIRESTEXTURES.hts"))
        assertTrue(AppBackup.settingsFile("video/texpacksnot.json"))
        assertFalse(AppBackup.settingsFile("video/all.json.part"))
        assertFalse(AppBackup.settingsFile("boxart/x.jpg"))
    }

    // Settings › Saves › Continue from (2026-12-08): Auto by default; Manual skips every auto save state.
    @Test fun continueFromPicksTheState() {
        fun f(slot: Int, at: Long?) = com.joeysretro.joey64.states.GameStates.SlotFile(slot, at, null)
        fun pick(l: List<com.joeysretro.joey64.states.GameStates.SlotFile>, c: ContinueFrom) = com.joeysretro.joey64.launcher.alwaysSlot(l, c)
        val states = listOf(f(StateSlots.AUTO, 900), f(StateSlots.auto(2), 800), f(1, 300), f(2, 500), f(3, null))
        assertEquals(StateSlots.AUTO, pick(states, ContinueFrom.Auto))
        assertEquals(2, pick(states, ContinueFrom.Manual))
        // Only auto save states: Manual starts fresh. No auto save state: Auto starts fresh.
        assertEquals(null, pick(states.take(2), ContinueFrom.Manual))
        assertEquals(null, pick(states.drop(2), ContinueFrom.Auto))
        assertEquals(ContinueFrom.Auto, SavesOptions().continueFrom)
        val o = SavesOptions(continueOnPlay = ContinueOnPlay.Always, continueFrom = ContinueFrom.Manual)
        assertEquals(o, SavesOptions.fromJson(JSONObject(o.toJson().toString())))
        assertEquals(ContinueFrom.Auto, SavesOptions.fromJson(JSONObject("""{"continueFrom":"Newest"}""")).continueFrom)
    }

    // Settings audit 2026-12-10: Always on Auto save state goes on from the auto save state, whatever Continue from was.
    @Test fun alwaysFromPlaySetsContinueFrom() {
        val kept = SavesOptions(continueOnPlay = ContinueOnPlay.Ask, continueFrom = ContinueFrom.Manual)
        val auto = kept.alwaysFromPlay(fresh = false)
        org.junit.Assert.assertEquals(ContinueOnPlay.Always, auto.continueOnPlay)
        org.junit.Assert.assertEquals(ContinueFrom.Auto, auto.continueFrom)
        val fresh = kept.alwaysFromPlay(fresh = true)
        org.junit.Assert.assertEquals(ContinueOnPlay.Never, fresh.continueOnPlay)
        org.junit.Assert.assertEquals(ContinueFrom.Manual, fresh.continueFrom)
    }

    /** Increment save state automatically (approved slotinc mockup 2026-12-14): slots past 10 and the two settings. */
    @Test fun incrementSlots() {
        assertEquals("Mario.state10", StateSlots.fileName("Mario", 11))
        assertEquals("Mario.state998", StateSlots.fileName("Mario", 999))
        assertEquals(1, StateSlots.slotOf("Mario", "Mario.state"))
        assertEquals(10, StateSlots.slotOf("Mario", "Mario.state9"))
        assertEquals(13, StateSlots.slotOf("Mario", "Mario.state12"))
        assertEquals(null, StateSlots.slotOf("Mario", "Mario.state.auto"))
        assertEquals(null, StateSlots.slotOf("Mario", "Mario.state.auto2"))
        assertEquals(null, StateSlots.slotOf("Mario", "Mario.state3.png"))
        assertEquals(null, StateSlots.slotOf("Mario", "Mario.state03"))
        // RetroArch never writes `.state0` (its slot 0 is `.state`): not a second Slot 1.
        assertEquals(null, StateSlots.slotOf("Mario", "Mario.state0"))
        for (slot in (1..120) + listOf(999, StateSlots.SLOT_MAX))
            assertEquals("slot $slot", slot, StateSlots.slotOf("Mario", StateSlots.fileName("Mario", slot)))
        for (n in 1..StateSlots.AUTO_MAX) assertEquals(null, StateSlots.slotOf("Mario", StateSlots.fileName("Mario", StateSlots.auto(n))))
        assertEquals(null, StateSlots.slotOf("Mario", "Mario Kart.state"))
        assertFalse(StateSlots.isAuto(11))
        assertFalse(StateSlots.isAuto(999))
        assertEquals("Slot 12", StateSlots.label(com.joeysretro.joey64.TestWords, 12))
        val d = SavesOptions()
        assertFalse(d.increment); assertEquals(0, d.incrementKeep)
        val o = SavesOptions.fromJson(SavesOptions(increment = true, incrementKeep = 20).toJson())
        assertTrue(o.increment); assertEquals(20, o.incrementKeep)
        assertEquals(999, SavesOptions.fromJson(org.json.JSONObject("""{"incrementKeep":5000}""")).incrementKeep)
    }
}
