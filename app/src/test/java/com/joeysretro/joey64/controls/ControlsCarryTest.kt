package com.joeysretro.joey64.controls

import com.joeysretro.joey64.saves.AppBackup
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Settings audit 2026-12-10, C4: built-in controls' setups stay with their device. */
class ControlsCarryTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun player(kind: String, tag: Int, descriptor: String = "") = JSONObject()
        .put("device", JSONObject().put("kind", kind).apply { if (kind == "pad") put("descriptor", descriptor).put("name", descriptor) })
        .put("deadZone", tag)
    private fun set(vararg p: JSONObject) = JSONObject().put("version", 1).put("players", JSONArray(p.toList()))
    private fun deadZones(o: JSONObject) = (0 until 4).map { o.getJSONArray("players").getJSONObject(it).optInt("deadZone") }

    @Test fun sameModelOrOlderCopyTakesEverything() {
        assertFalse(ControlsCarry.otherModel("AYN Odin2 Portal", "AYN Odin2 Portal"))
        assertFalse(ControlsCarry.otherModel(null, "AYN Odin2 Portal")) // a copy from before models were recorded
        assertTrue(ControlsCarry.otherModel("Retroid Pocket 5", "AYN Odin2 Portal"))
    }

    @Test fun otherModelKeepsBuiltInSlots() {
        // Here: P1 on the built-in pad (dead zone 11), P2 an 8BitDo (12). The copy: P1 built in (21), P2 an Xbox pad (22), P3 built in? no: P3 none (23).
        val local = set(player("builtin", 11), player("pad", 12, "8bitdo"), player("none", 13), player("none", 14))
        val incoming = set(player("builtin", 21), player("pad", 22, "xbox"), player("none", 23), player("none", 24))
        val kept = ControlsCarry.keptSlots(local, incoming)
        assertEquals(setOf(0), kept)
        assertEquals(listOf(11, 22, 23, 24), deadZones(ControlsCarry.mergeAll(local, incoming, kept)))
        // The copy's built-in player on another slot doesn't come either; this device's player there stays.
        val incoming2 = set(player("pad", 31, "xbox"), player("builtin", 32), player("none", 33), player("none", 34))
        val kept2 = ControlsCarry.keptSlots(local, incoming2)
        assertEquals(setOf(0, 1), kept2)
        assertEquals(listOf(11, 12, 33, 34), deadZones(ControlsCarry.mergeAll(local, incoming2, kept2)))
    }

    @Test fun gameFilesFollowTheKeptSlots() {
        val mergedAll = set(player("builtin", 11), player("pad", 22, "xbox"), player("none", 23), player("none", 24))
        val inGame = set(player("builtin", 41), player("pad", 42), player("none", 43), player("none", 44))
            .put("own", JSONArray(listOf(JSONArray(listOf("DeadZone")), JSONArray(listOf("DeadZone")), JSONArray(), JSONArray())))
        // No game file here: the kept slot follows Global, with no own rows.
        val noLocal = ControlsCarry.mergeGame(null, inGame, mergedAll, setOf(0))
        assertEquals(listOf(11, 42, 43, 44), deadZones(noLocal))
        assertEquals(0, noLocal.getJSONArray("own").getJSONArray(0).length())
        assertEquals("DeadZone", noLocal.getJSONArray("own").getJSONArray(1).getString(0))
        // This device's own game file: its kept slot's rows stay.
        val localGame = set(player("builtin", 51), player("pad", 52), player("none", 53), player("none", 54))
            .put("own", JSONArray(listOf(JSONArray(listOf("Stick")), JSONArray(), JSONArray(), JSONArray())))
        val merged = ControlsCarry.mergeGame(localGame, inGame, mergedAll, setOf(0))
        assertEquals(listOf(51, 42, 43, 44), deadZones(merged))
        assertEquals("Stick", merged.getJSONArray("own").getJSONArray(0).getString(0))
    }

    private fun carryGame(localOwn: Boolean): List<Int> {
        val all = set(player("builtin", 25), player("pad", 22, "pad"), player("none", 13), player("none", 14))
        val local = set(player("builtin", if (localOwn) 10 else 31), player("none", 19))
        val incoming = set(player("builtin", 42), player("pad", if (localOwn) 35 else 10, "pad"))
        val explicit = if (localOwn) local else incoming
        explicit.put("own", JSONArray().put(JSONArray().put("DeadZone")).put(JSONArray().put("DeadZone")))
        val files = tmp.newFolder()
        val dir = File(files, "controls")
        File(dir, "games").mkdirs()
        File(dir, "all.json").writeText(all.toString())
        File(dir, "games/Test.json").writeText(local.toString())
        val held = mapOf(
            "controls/all.json" to all.toString().toByteArray(),
            "controls/games/Test.json" to incoming.toString().toByteArray(),
        )
        assertEquals(2, AppBackup.carryControls(files, held))
        return ControlsStore(dir).forGame("Test").players.map { it.deadZone }
    }

    @Test fun legacyLocalGameKeepsItsBuiltInOverridesAgainstModernBackup() {
        assertEquals(listOf(31, 10), carryGame(false).take(2))
    }

    @Test fun modernLocalGameCanExplicitlyResetToDefaultAgainstLegacyBackup() {
        assertEquals(listOf(10, 35), carryGame(true).take(2))
    }

    @Test fun seenFromAnotherModelIsJoined() {
        assertEquals(listOf("a", "b", "c"), ControlsCarry.mergeSeen(listOf("a", "b"), listOf("b", "c", "")))
    }

    @Test fun restoreFromAnotherModelMergesFiles() {
        val files = tmp.newFolder("files")
        File(files, "controls/games").mkdirs()
        File(files, "controls/all.json").writeText(set(player("builtin", 11), player("pad", 12, "8bitdo"), player("none", 13), player("none", 14)).toString())
        File(files, "controls/seen.txt").writeText("8bitdo\n")
        File(files, "controls/toggleface.done").writeText("1")
        val held = mapOf(
            "controls/all.json" to set(player("builtin", 21), player("pad", 22, "xbox"), player("none", 23), player("none", 24)).toString().toByteArray(),
            "controls/seen.txt" to "xbox\n".toByteArray(),
            "controls/games/Mario.json" to set(player("builtin", 41), player("pad", 42), player("none", 43), player("none", 44)).toString().toByteArray(),
        )
        assertEquals(3, AppBackup.carryControls(files, held))
        assertEquals(listOf(11, 22, 23, 24), deadZones(JSONObject(File(files, "controls/all.json").readText())))
        assertEquals(listOf(11, 42, 43, 44), deadZones(JSONObject(File(files, "controls/games/Mario.json").readText())))
        assertEquals(listOf("8bitdo", "xbox"), File(files, "controls/seen.txt").readLines())
        assertEquals("1", File(files, "controls/toggleface.done").readText())
    }

    @Test fun missingGlobalFileStillProtectsDefaultBuiltInOnNewHandheld() {
        val files = tmp.newFolder()
        val dir = File(files, "controls")
        val incoming = set(player("builtin", 42), player("pad", 35, "pad"))
        val expected = ControlsSet.defaults().players.first().deadZone
        assertEquals(1, AppBackup.carryControls(files, mapOf("controls/games/Test.json" to incoming.toString().toByteArray())))
        assertEquals(listOf(expected, 35), ControlsStore(dir).forGame("Test").players.take(2).map { it.deadZone })
        assertFalse(File(dir, "all.json").exists())
    }

    @Test fun missingGlobalFilesStillKeepLocalGameSpecificBuiltInOverride() {
        val files = tmp.newFolder()
        val dir = File(files, "controls")
        File(dir, "games").mkdirs()
        File(dir, "games/Test.json").writeText(set(player("builtin", 31), player("none", 19)).toString())
        val incoming = set(player("builtin", 42), player("pad", 35, "pad"))
        AppBackup.carryControls(files, mapOf("controls/games/Test.json" to incoming.toString().toByteArray()))
        assertEquals(listOf(31, 35), ControlsStore(dir).forGame("Test").players.take(2).map { it.deadZone })
    }

    @Test fun defaultIncomingBuiltInDoesNotOverwriteLocalExternalPlayerOne() {
        val files = tmp.newFolder()
        val dir = File(files, "controls").apply { mkdirs() }
        File(dir, "all.json").writeText(set(player("pad", 23, "local"), player("pad", 12, "other")).toString())
        val incoming = set(player("builtin", 42), player("pad", 35, "pad"))
        AppBackup.carryControls(files, mapOf("controls/games/Test.json" to incoming.toString().toByteArray()))
        val after = ControlsStore(dir).forGame("Test").players
        assertEquals(listOf(23, 35), after.take(2).map { it.deadZone })
        assertEquals("local", (after.first().device as DeviceChoice.Pad).descriptor)
    }
}
