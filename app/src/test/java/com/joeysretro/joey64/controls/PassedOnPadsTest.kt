package com.joeysretro.joey64.controls

import android.view.KeyEvent
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

/** Bluetooth controllers an AYN or Retroid handheld passes on, all with one descriptor: each goes by its name. */
class PassedOnPadsTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private val ayn = sha(":2020:0111:nonce:0002")
    private val retroid = sha(":2022:3001:nonce:0001")
    private val bitdo = DeviceChoice.Pad("name:8BitDo 64 BT", "8BitDo 64 BT")
    private val sony = DeviceChoice.Pad("name:Nintendo Switch Pro Controller", "Nintendo Switch Pro Controller")
    private fun dir() = File(tmp.root, "controls").apply { mkdirs() }
    private fun setup(d: DeviceChoice, dead: Int) = AutoMap.byPosition(d, AutoMap.FaceCodes.POSITION).copy(deadZone = dead)
    private fun set(vararg p: PlayerSetup) = ControlsSet(List(4) { p.getOrNull(it) ?: setup(DeviceChoice.None, 10) })
    /** [set] as an older version saved it: [ids] by the pad's name. */
    private fun old(set: ControlsSet, ids: Map<String, String>) = set.toJson().apply {
        val a = getJSONArray("players")
        for (i in 0 until a.length()) a.getJSONObject(i).getJSONObject("device").let { d -> ids[d.optString("name")]?.let { d.put("descriptor", it) } }
    }

    @Test fun theDescriptorIsTheOneInPlayersLogs() {
        // An 8BitDo 64 and a DualSense on AYN handhelds, an Xbox pad on a Retroid.
        assertEquals("45336d6f", ayn.take(8)); assertEquals("c575e892", retroid.take(8))
        assertTrue(PadIds.shared(ayn)); assertTrue(PadIds.shared("$retroid#2")); assertFalse(PadIds.shared("8bitdo"))
    }

    @Test fun eachGoesByItsName() {
        assertEquals("name:8BitDo 64 BT", PadIds.key(0x2020, 0x0111, "8BitDo 64 BT", ayn))
        // The same in the handheld's other position, and on a Retroid.
        assertEquals("name:8BitDo 64 BT", PadIds.key(0x2020, 0x0112, "8BitDo 64 BT", "x"))
        assertEquals("name:8BitDo 64 BT", PadIds.key(0x2022, 0x3001, "8BitDo 64 BT", retroid))
        assertEquals("name:Pad %231%0ax", PadIds.key(0x2022, 0x3001, "Pad #1\nx ", retroid))
        assertFalse(PadIds.key(0x2022, 0x3001, "A#B", "") == PadIds.key(0x2022, 0x3001, "A%23B", ""))
        // The handheld's own, a controller nobody passes on, one without a name.
        assertEquals("own", PadIds.key(0x2020, 0x0111, "Odin Controller", "own"))
        assertEquals("own", PadIds.key(0x057e, 0x2009, "Nintendo Switch Pro Controller", "own"))
        assertEquals(ayn, PadIds.key(0x2020, 0x0111, " ", ayn))
    }

    @Test fun twoOfOneNameAreNumbered() {
        val here = listOf(4 to "name:8BitDo 64 BT", 5 to "name:8BitDo 64 BT", 6 to "name:Nintendo Switch Pro Controller")
        val n = PadNumbers()
        assertEquals(listOf(1, 2, 1), here.map { (id, k) -> n.number(id, k) { here } })
        assertEquals("8BitDo 64 BT (2)", PadIds.name("name:8BitDo 64 BT#2", "8BitDo 64 BT", mapOf("name:8BitDo 64 BT" to "8BitDo 64 BT")))
    }

    @Test fun aSavedOneKeepsWhatItHadAndAnotherIsNew() {
        // 0.2.19: all.json, hotkeys.json and seen.txt, no pads.json.
        val was = set(setup(sony, 25), setup(DeviceChoice.BuiltIn, 15))
        File(dir(), "all.json").writeText(old(was, mapOf(sony.name to ayn)).toString())
        File(dir(), "seen.txt").writeText("$ayn\n")
        val s = ControlsStore(dir())
        assertEquals(sony, s.all().players[0].device); assertEquals(25, s.all().players[0].deadZone)
        assertEquals(listOf(sony), s.knownPads())
        assertTrue(s.padSeen(sony.descriptor))
        // The same pad in another mode, or another one: not the first one's player, name or hotkeys.
        assertFalse(s.padSeen(bitdo.descriptor)); assertEquals(null, s.ownSetup(bitdo))
        assertEquals("8BitDo 64 BT", s.padName(bitdo.descriptor, "8BitDo 64 BT"))
        s.saveHotkeysFor(bitdo.descriptor, s.hotkeysFor(bitdo.descriptor).withButton(KeyEvent.KEYCODE_BUTTON_THUMBL), bitdo.name)
        assertEquals(KeyEvent.KEYCODE_BUTTON_SELECT, s.hotkeysFor(sony.descriptor).button)
        // Written, and read again by another store.
        s.saveAll(s.all().with(2, setup(bitdo, 5)))
        val t = ControlsStore(dir())
        assertEquals(listOf(25, 15, 5), t.all().players.take(3).map { it.deadZone })
        assertEquals(listOf(sony, DeviceChoice.BuiltIn, bitdo), t.all().players.take(3).map { it.device })
        assertFalse(File(dir(), "all.json").readText().contains(ayn))
    }

    @Test fun padsFileFromATestBuildIsReadByName() {
        val e = JSONArray().put(JSONObject().put("id", ayn).put("name", bitdo.name).put("setup", setup(bitdo, 33).toJson()))
            .put(JSONObject().put("id", sha(":2020:0111:nonce:0003")).put("name", "8BitDo 64 BT (2)"))
            .put(JSONObject().put("id", "8bitdo").put("name", "8BitDo Pro 2"))
        File(dir(), "pads.json").writeText(JSONObject().put("version", 1).put("pads", e).toString())
        val s = ControlsStore(dir())
        assertEquals(listOf("name:8BitDo 64 BT", "name:8BitDo 64 BT#2", "8bitdo"), s.knownPads().map { it.descriptor })
        assertEquals(33, s.ownSetup(bitdo)!!.deadZone)
        assertTrue(s.padSeen(bitdo.descriptor)); assertFalse(s.padSeen("8BitDo 64 BT"))
    }

    @Test fun twoOfAKindFromBeforeStayTwo() {
        // 0.2.19 knew two 8BitDos by the descriptor of the first and the second connected, both under the plain name.
        val second = sha(":2020:0111:nonce:0003")
        val o = old(set(setup(bitdo, 25), setup(bitdo, 5)), mapOf(bitdo.name to ayn))
        o.getJSONArray("players").getJSONObject(1).getJSONObject("device").put("descriptor", second)
        val p = ControlsSet.fromJson(o).players
        assertEquals(listOf("name:8BitDo 64 BT", "name:8BitDo 64 BT#2"), p.take(2).map { (it.device as DeviceChoice.Pad).descriptor })
        assertEquals(listOf(25, 5), p.take(2).map { it.deadZone })
    }

    @Test fun twoOfAKindAreTheSameTwoInEveryFile() {
        val second = sha(":2020:0111:nonce:0003")
        fun file(name: String, vararg p: Pair<String, Int>) = File(dir(), name).apply { parentFile!!.mkdirs() }.writeText(
            old(set(*p.map { setup(bitdo, it.second) }.toTypedArray()), emptyMap()).apply {
                p.forEachIndexed { i, (id, _) -> getJSONArray("players").getJSONObject(i).getJSONObject("device").put("descriptor", id) } }.toString())
        // Player 1 had the one connected second; one game has only that one.
        file("all.json", second to 25, ayn to 5)
        file("games/a.json", second to 40)
        val s = ControlsStore(dir())
        fun ids(c: ControlsSet) = c.players.mapNotNull { (it.device as? DeviceChoice.Pad)?.descriptor }
        assertEquals(listOf("name:8BitDo 64 BT#2"), ids(s.game("a")!!))
        assertEquals(listOf("name:8BitDo 64 BT#2", "name:8BitDo 64 BT"), ids(s.all()))
        assertEquals(listOf(5, 25), listOf(1, 2).map { s.ownSetup(DeviceChoice.Pad(PadIds.id(bitdo.descriptor, it), ""))!!.deadZone })
        assertFalse(File(dir(), "games/a.json").readText().contains(second))
        // Once: a second look changes nothing.
        assertEquals(listOf("name:8BitDo 64 BT#2", "name:8BitDo 64 BT"), ids(ControlsStore(dir()).all()))
    }

    @Test fun aCopyFromBeforeIsLookedAtToo() {
        val second = sha(":2020:0111:nonce:0003")
        fun game(vararg id: String) = old(set(*id.map { setup(bitdo, 10) }.toTypedArray()), emptyMap()).apply {
            id.forEachIndexed { i, d -> getJSONArray("players").getJSONObject(i).getJSONObject("device").put("descriptor", d) } }.toString()
        fun ids(c: ControlsSet) = c.players.mapNotNull { (it.device as? DeviceChoice.Pad)?.descriptor }
        val s = ControlsStore(dir())
        s.saveAll(set(setup(bitdo, 25))); s.all()
        assertTrue(File(dir(), "byname.done").isFile || ControlsStore(dir()).let { it.all(); File(dir(), "byname.done").isFile })
        assertFalse(com.joeysretro.joey64.saves.AppBackup.settingsFile("controls/byname.done"))
        // The same model's copy, over this install's files.
        File(dir(), "all.json").writeText(game(second, ayn)); File(dir(), "games").mkdirs(); File(dir(), "games/a.json").writeText(game(second))
        ControlsStore.restored(dir())
        assertEquals(listOf("name:8BitDo 64 BT#2", "name:8BitDo 64 BT"), ids(s.all())); assertEquals(listOf("name:8BitDo 64 BT#2"), ids(s.game("a")!!))
        // Another model's: its files are looked at together before they're joined.
        val files = tmp.newFolder("other")
        com.joeysretro.joey64.saves.AppBackup.carryControls(files, mapOf("controls/all.json" to game(second, ayn).toByteArray(), "controls/games/a.json" to game(second).toByteArray()))
        val t = ControlsStore(File(files, "controls"))
        assertTrue(ids(t.game("a")!!).none { PadIds.shared(it) || it == bitdo.descriptor })
    }

    @Test fun oneThatWasConnectedSecondOnceStaysOne() {
        val second = sha(":2020:0111:nonce:0003")
        assertEquals(setOf(bitdo.descriptor), PadIds.moves(listOf(listOf(ayn to bitdo.name, "8bitdo" to "8BitDo Pro 2"), listOf(second to bitdo.name))).values.toSet())
        // One descriptor under two names: two controllers.
        assertEquals(setOf(bitdo.descriptor, sony.descriptor), PadIds.moves(listOf(listOf(ayn to bitdo.name), listOf(ayn to sony.name))).values.toSet())
        assertEquals(emptyMap<Pair<String, String>, String>(), PadIds.moves(listOf(listOf("8bitdo" to "8BitDo Pro 2"))))
    }

    @Test fun theOnlyPassedOnOneIsTheFirst() {
        // Listed as "(2)" because the same controller is known by itself too (a copy from a phone).
        val e = JSONArray().put(JSONObject().put("id", "8bitdo").put("name", bitdo.name))
            .put(JSONObject().put("id", ayn).put("name", bitdo.name + " (2)").put("setup", setup(bitdo, 12).toJson()))
        File(dir(), "pads.json").writeText(JSONObject().put("version", 1).put("pads", e).toString())
        val s = ControlsStore(dir())
        assertEquals(listOf("8bitdo", bitdo.descriptor), s.knownPads().map { it.descriptor })
        assertEquals(12, s.ownSetup(bitdo)!!.deadZone)
        assertEquals(bitdo.descriptor, PadIds.current(ayn, bitdo.name + " (2)"))
    }

    @Test fun aCopyFromAnotherModelMeetsTheSamePad() {
        fun book(id: String, dead: Int) = JSONObject().put("pads", JSONArray().put(JSONObject().put("id", id).put("name", bitdo.name).put("setup", setup(bitdo, dead).toJson())))
        val m = ControlsCarry.mergePads(book(bitdo.descriptor, 5), book(retroid, 40))
        val a = m.getJSONArray("pads")
        assertEquals(1, a.length())
        assertEquals(bitdo.descriptor, a.getJSONObject(0).getString("id")); assertEquals(bitdo.name, a.getJSONObject(0).getString("name"))
        assertEquals(40, a.getJSONObject(0).getJSONObject("setup").getInt("deadZone"))
    }

    @Test fun anotherControllersIdStays() {
        assertEquals("65427981", PadIds.current("65427981", "Xbox Wireless Controller"))
        assertEquals("65427981#2", PadIds.current("65427981#2", "Xbox Wireless Controller (2)"))
        // Known by its shared descriptor only.
        assertEquals(ayn, PadIds.current(ayn, ""))
        // This handheld's own pad, saved before it counted as built in.
        assertEquals(sha(":2022:3001:"), PadIds.current(sha(":2022:3001:"), "Retroid Pocket Controller"))
    }
}
