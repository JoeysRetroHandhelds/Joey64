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

    @Test fun oneSetToNoneBeforeTakesNoPlayerUnasked() {
        // 0.2.19: given player 2, then None. Only the shared id is left, in seen.txt.
        File(dir(), "all.json").writeText(set(setup(DeviceChoice.BuiltIn, 15)).toJson().toString())
        File(dir(), "seen.txt").writeText("$ayn\n")
        val s = ControlsStore(dir())
        assertFalse(s.padSeen(bitdo.descriptor)); assertTrue(s.padMaybeSeen(bitdo.descriptor))
        // One that goes by its own id was never under the shared one.
        assertFalse(s.padMaybeSeen("xbox"))
        s.markPadSeen(bitdo.descriptor, bitdo.name)
        assertTrue(ControlsStore(dir()).padSeen(bitdo.descriptor))
        // A list without the shared id: a new controller is new.
        File(dir(), "seen.txt").writeText("xbox\n")
        assertFalse(ControlsStore(dir()).padMaybeSeen(sony.descriptor))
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

    // One controller with two ids: passed on by the handheld, and itself.
    private val xname = "Xbox Wireless Controller"
    private val copy = DeviceChoice.Pad("name:$xname", xname)
    private val real = DeviceChoice.Pad("c28b46637e7bc84e64d863130c5955896a274400", xname)
    private fun ControlsStore.connect(p: DeviceChoice.Pad, vararg beside: DeviceChoice.Pad) =
        samePad(p.descriptor, xname, (listOf(p) + beside).map { it.descriptor to PadIds.plain(it.name) })
    private fun ControlsStore.players() = all().players.map { it.device }
    private fun ControlsStore.onlyOne(p: DeviceChoice.Pad) {
        assertEquals(listOf(p.descriptor to xname), knownPads().map { it.descriptor to it.name })
        assertEquals(listOf(p), players().filterIsInstance<DeviceChoice.Pad>()); assertTrue(padSeen(p.descriptor))
        assertEquals(1, File(dir(), "seen.txt").readLines().size)
    }

    @Test fun aControllerUnderItsOtherIdIsTheSameOne() {
        for ((a, b) in listOf(copy to real, real to copy)) {
            dir().deleteRecursively()
            val s = ControlsStore(dir())
            val mine = setup(a, 25).let { it.copy(buttons = it.buttons + (N64Button.A to PadInput.Key(KeyEvent.KEYCODE_BUTTON_Y)), rumbleStrength = 50, pak = Pak.Rumble) }
            s.saveAll(set(setup(DeviceChoice.BuiltIn, 15), mine))
            s.saveHotkeysFor(a.descriptor, s.hotkeysFor(a.descriptor).withButton(KeyEvent.KEYCODE_BUTTON_THUMBL), xname)
            s.saveGame("a", s.all().let { it.with(1, it.players[1].copy(deadZone = 5)) })
            assertTrue(s.connect(b))
            // Read by the same store and by another.
            for (t in listOf(s, ControlsStore(dir()))) {
                t.onlyOne(b)
                assertEquals(mine.copy(device = b), t.all().players[1]); assertEquals(mine.copy(device = b), t.ownSetup(b))
                assertEquals(DeviceChoice.BuiltIn, t.players()[0]); assertEquals(null, t.ownSetup(a))
                assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBL, t.hotkeysFor(b.descriptor).button)
                assertEquals(KeyEvent.KEYCODE_BUTTON_SELECT, t.hotkeys().button)
                assertEquals(5, t.forGame("a").players[1].deadZone); assertEquals(b, t.forGame("a").players[1].device)
            }
            assertFalse(s.connect(b)); assertTrue(s.connect(a)); s.onlyOne(a)
        }
    }

    @Test fun playerOnesSecondControllerStaysWithTheirs() {
        for ((a, b) in listOf(copy to real, real to copy)) {
            dir().deleteRecursively()
            val s = ControlsStore(dir())
            val two = SecondPad(on = true, firstOnRight = false, z2 = PadInput.Key(KeyEvent.KEYCODE_BUTTON_L1))
            s.saveAll(set(setup(a, 25).copy(second = two)))
            assertTrue(s.connect(b)); s.onlyOne(b)
            assertEquals(two, s.all().players[0].second)
            assertEquals(listOf(b, DeviceChoice.Second), s.all().playing().players.take(2).map { it.device })
        }
        // Saved twice, each with a player: whichever's buttons it keeps, Player 1's second controller is Player 1's.
        for ((a, b) in listOf(copy to real, real to copy)) for (first in listOf(a, b)) {
            dir().deleteRecursively()
            val s = ControlsStore(dir()); val two = SecondPad(on = true)
            s.saveAll(set(setup(if (first == a) a else b, 25).copy(second = two), setup(if (first == a) b else a, 40)))
            assertTrue(s.connect(b)); s.onlyOne(b)
            assertEquals(two, s.all().players[0].second)
            assertEquals(DeviceChoice.Second, s.all().playing().players[1].device)
        }
    }

    @Test fun oneThatHadNoPlayerHasItsButtonsAndStillNone() {
        val s = ControlsStore(dir())
        s.saveAll(set(setup(copy, 25))); s.saveAll(set(setup(DeviceChoice.BuiltIn, 15)))
        assertTrue(s.connect(real))
        assertEquals(emptyList<DeviceChoice>(), s.players().filterIsInstance<DeviceChoice.Pad>())
        assertEquals(25, s.ownSetup(real)!!.deadZone); assertTrue(s.padSeen(real.descriptor)); assertFalse(s.padSeen(copy.descriptor))
    }

    @Test fun savedTwiceBecomesOne() {
        val two = DeviceChoice.Pad(real.descriptor, "$xname (2)")
        // The one with a player was used last, whichever connects.
        for ((now, playing) in listOf(real to two, copy to two, real to copy, copy to copy)) {
            dir().deleteRecursively()
            val s = ControlsStore(dir())
            s.saveAll(set(setup(copy, 25))); s.saveAll(set(setup(two, 5))); assertEquals("$xname (2)", s.padName(real.descriptor, xname))
            s.saveAll(set(setup(playing, if (playing == copy) 25 else 5)))
            assertTrue(s.connect(now)); s.onlyOne(now)
            assertEquals(if (playing == copy) 25 else 5, s.all().players[0].deadZone)
        }
        // Both with a player: the one met last, as the first of the two players; the pak is the player's.
        dir().deleteRecursively()
        val s = ControlsStore(dir())
        s.saveAll(set(setup(copy, 25).copy(pak = Pak.Rumble))); s.saveAll(set(setup(copy, 25).copy(pak = Pak.Rumble), setup(two, 5).copy(pak = Pak.Controller)))
        assertTrue(s.connect(copy)); s.onlyOne(copy)
        assertEquals(copy, s.players()[0]); assertEquals(DeviceChoice.None, s.players()[1])
        assertEquals(5, s.all().players[0].deadZone); assertEquals(Pak.Rumble, s.all().players[0].pak); assertEquals(Pak.Controller, s.all().players[1].pak)
    }

    @Test fun twoStayTwo() {
        val s = ControlsStore(dir())
        s.saveAll(set(setup(copy, 25)))
        // Both connected.
        assertFalse(s.connect(real, copy)); assertFalse(s.connect(copy, real))
        assertFalse(s.connect(real, DeviceChoice.Pad(copy.descriptor, "Renamed")))
        // They played together: also when one connects alone, after a restart, and in a backup's list.
        s.saveAll(set(setup(copy, 25), setup(real, 5)))
        s.keepApart(listOf(copy.descriptor to xname, real.descriptor to xname, "other" to "Other"))
        for (t in listOf(s, ControlsStore(dir()))) { assertFalse(t.connect(real)); assertFalse(t.connect(copy)); assertEquals(2, t.knownPads().size) }
        s.saveAll(set(setup(copy, 30), setup(real, 5))); assertFalse(ControlsStore(dir()).connect(real))
        // Also after another device's copy that has both, unmarked.
        val pads = File(dir(), "pads.json"); val plain = JSONObject(pads.readText()).apply { getJSONArray("pads").let { a -> for (i in 0 until a.length()) a.getJSONObject(i).remove("apart") } }
        pads.writeText(ControlsCarry.mergePads(JSONObject(pads.readText()), plain).toString()); assertFalse(ControlsStore(dir()).connect(real))
        // One alone, or two that aren't of one name and two kinds, are not marked.
        dir().deleteRecursively()
        val t = ControlsStore(dir())
        t.saveAll(set(setup(copy, 25), setup(DeviceChoice.Pad("8bitdo", "8BitDo Pro 2"), 5)))
        t.keepApart(listOf(copy.descriptor to xname, "8bitdo" to "8BitDo Pro 2")); assertTrue(t.connect(real))
    }

    @Test fun aPadsFileThatCannotBeReadIsMadeAnew() {
        for (first in listOf<(ControlsStore) -> Unit>({ it.all() }, { it.knownPads() }, { it.padSeen("x") }, { it.connect(real) })) for (seen in listOf(true, false)) {
            dir().deleteRecursively(); ControlsStore(dir()).saveAll(set(setup(copy, 25)))
            File(dir(), "pads.json").writeText("{"); if (!seen) File(dir(), "seen.txt").delete()
            val s = ControlsStore(dir()); first(s)
            assertEquals(25, s.all().players[0].deadZone); assertEquals(1, s.knownPads().size)
        }
    }

    @Test fun twoNewOnesOfANameAreTwoOnceTheFirstIsAnswered() {
        val s = ControlsStore(dir())
        s.saveAll(set(setup(copy, 25))); s.keepApart(listOf(copy.descriptor to xname, real.descriptor to xname))
        assertFalse(s.connect(real)); assertFalse(ControlsStore(dir()).connect(real)); assertEquals("$xname (2)", s.padName(real.descriptor, xname))
    }

    @Test fun aButtonItDoesNotHaveIsAutoMaps() {
        fun key(c: Int) = PadInput.Key(c)
        fun has(vararg r: IntRange): (IntArray) -> BooleanArray = { a -> BooleanArray(a.size) { i -> r.any { a[i] in it } } }
        val gamepad = has(KeyEvent.KEYCODE_BUTTON_A..KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_THUMBL..KeyEvent.KEYCODE_BUTTON_MODE)
        // An adapter that numbers its buttons, passed on.
        val numbered = setup(real, 25).let { it.copy(buttons = it.buttons + mapOf(N64Button.A to key(KeyEvent.KEYCODE_BUTTON_2), N64Button.Start to key(KeyEvent.KEYCODE_BUTTON_10), N64Button.Z to key(KeyEvent.KEYCODE_BUTTON_L2))) }
        val auto = setup(copy, 10)
        val s = ControlsStore(dir()); s.saveAll(set(numbered))
        assertTrue(s.samePad(copy.descriptor, xname, listOf(copy.descriptor to xname)) { AutoMap.withKeysOf(it, gamepad) { auto } })
        val now = s.all().players[0]
        assertEquals(auto.buttons[N64Button.A], now.buttons[N64Button.A]); assertEquals(auto.buttons[N64Button.Start], now.buttons[N64Button.Start])
        assertEquals(numbered.buttons - N64Button.A - N64Button.Start, now.buttons - N64Button.A - N64Button.Start); assertEquals(25, now.deadZone)
        // Never two on one key.
        val taken = numbered.copy(buttons = numbered.buttons + (N64Button.B to auto.buttons[N64Button.A]))
        assertEquals(1, AutoMap.withKeysOf(taken, gamepad) { auto }.buttons.values.count { it == auto.buttons[N64Button.A] })
        // The same keys: nothing changes. Auto map's not there either: it stays.
        val mine = setup(copy, 25).let { it.copy(buttons = it.buttons + (N64Button.A to key(KeyEvent.KEYCODE_BUTTON_Y))) }
        assertEquals(mine, AutoMap.withKeysOf(mine, gamepad) { throw AssertionError() })
        assertEquals(mine, AutoMap.withKeysOf(mine, has(KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16)) { auto })
    }

    @Test fun moreThanOneOfTheNameIsNotGuessed() {
        fun fresh(vararg p: PlayerSetup) = ControlsStore(dir().apply { deleteRecursively() }).also { it.saveAll(set(*p)) }
        assertFalse(fresh(setup(real, 25), setup(DeviceChoice.Pad("another", xname), 5)).connect(copy))
        assertFalse(fresh(setup(copy, 25), setup(DeviceChoice.Pad(copy.descriptor + "#2", xname), 5)).connect(real))
        // Two of one kind are two, and another name is another controller.
        assertFalse(fresh(setup(DeviceChoice.Pad("another", xname), 5)).connect(real))
        assertFalse(fresh(setup(DeviceChoice.Pad(sony.descriptor, sony.name), 5)).connect(real))
        assertFalse(ControlsStore(dir().apply { deleteRecursively() }).connect(real))
    }

    @Test fun itIsOneWriteAndTheOtherFilesFollow() {
        val names = listOf("all.json", "pads.json", "seen.txt")
        fun files() = names.associateWith { File(dir(), it).readText() }
        fun block(n: String) = File(dir(), "$n.part").apply { mkdirs() }
        // Saved twice: the copy plays (or both do), with hotkeys of its own.
        fun before(both: Boolean): ControlsStore {
            dir().deleteRecursively()
            val s = ControlsStore(dir()); val itself = DeviceChoice.Pad(real.descriptor, xname)
            s.saveAll(set(setup(itself, 5))); s.saveAll(set(setup(copy, 25)))
            if (both) s.saveAll(set(setup(itself, 5).copy(pak = Pak.Rumble), setup(copy, 25)))
            s.saveHotkeysFor(copy.descriptor, s.hotkeysFor(copy.descriptor).withButton(KeyEvent.KEYCODE_BUTTON_THUMBL), xname)
            return s
        }
        fun ControlsStore.whole() {
            assertEquals(listOf(real.descriptor to xname), knownPads().map { it.descriptor to it.name })
            assertEquals(listOf(real), players().filterIsInstance<DeviceChoice.Pad>()); assertEquals(real, players()[0])
            assertEquals(25, all().players[0].deadZone); assertEquals(25, ownSetup(real)!!.deadZone)
            assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBL, hotkeysFor(real.descriptor).button)
            assertTrue(padSeen(real.descriptor)); assertFalse(padSeen(copy.descriptor))
        }
        for (both in listOf(false, true)) {
            // pads.json can't be written: nothing changed, and it's one the next time.
            var s = before(both); val was = files(); var b = block("pads.json")
            assertFalse(s.connect(real)); assertEquals(was, files())
            b.delete(); assertTrue(s.connect(real)); s.whole(); val done = files()
            assertFalse(done["pads.json"]!!.contains("\"was\""))
            // Ended before the others were written, or they couldn't be, at every start since: read as one all the same.
            s = before(both); block("all.json"); assertTrue(s.connect(real)); s.whole()
            val half = files()["pads.json"]!!
            for (cut in listOf(emptySet(), setOf("all.json"), setOf("seen.txt"), setOf("all.json", "seen.txt"))) for (blocked in listOf(null) + names) {
                dir().deleteRecursively(); dir()
                for (n in names) File(dir(), n).writeText((if (n in cut) done else was)[n]!!)
                File(dir(), "pads.json").writeText(half); File(dir(), "byname.done").writeText("")
                b = block(blocked ?: "none"); ControlsStore(dir()).whole(); assertFalse(ControlsStore(dir()).connect(real))
                b.delete(); ControlsStore(dir()).whole()
                assertEquals(done, files())
            }
            // Changed since, while all.json is still the old one: the change stays, and the copy can come back.
            s = before(both); b = block("seen.txt"); assertTrue(s.connect(real)); s.saveAll(s.all().let { it.with(0, it.players[0].copy(deadZone = 30)) })
            assertEquals(30, ControlsStore(dir()).all().players[0].deadZone)
            assertFalse(ControlsStore(dir()).connect(DeviceChoice.Pad("name:$xname#2", xname)))  // not a third id before that
            assertTrue(ControlsStore(dir()).connect(copy)); b.delete()
            ControlsStore(dir()).let { it.onlyOne(copy); assertEquals(30, it.all().players[0].deadZone); assertFalse(it.padSeen(real.descriptor)) }
        }
    }

    @Test fun thePageOnScreenFollows() {
        val s = ControlsStore(dir())
        s.saveAll(set(setup(copy, 25)))
        s.saveHotkeysFor(copy.descriptor, s.hotkeysFor(copy.descriptor).withButton(KeyEvent.KEYCODE_BUTTON_THUMBL), xname)
        val e = ControlsEditor(s, null) { it }
        e.showHotkeysOf(copy)
        assertTrue(s.connect(real)); e.reload()
        assertEquals(real.descriptor, e.hotkeysOf); assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBL, e.hotkeys.button)
        e.set(0, e.shown.players[0].copy(deadZone = 30)); s.onlyOne(real); assertEquals(30, s.all().players[0].deadZone)
    }

    @Test fun anotherControllersIdStays() {
        assertEquals("65427981", PadIds.current("65427981", "Xbox Wireless Controller"))
        assertEquals("65427981#2", PadIds.current("65427981#2", "Xbox Wireless Controller (2)"))
        // Known by its shared descriptor only.
        assertEquals(ayn, PadIds.current(ayn, ""))
        // This handheld's own pad, saved before it counted as built in.
        assertEquals(sha(":2022:3001:"), PadIds.current(sha(":2022:3001:"), "Retroid Pocket Controller"))
    }

    @Test fun aPassedOnPadsBackKeyCountsOncePressed() {
        fun has(v: Int, p: Int, n: String, listed: Boolean, pressed: Boolean = false) = AutoMap.hasBackButton(v, p, n, listed, pressed)
        // Copies list the handheld's Back, whatever the pad has.
        assertFalse(has(0x2020, 0x0111, "Xbox Wireless Controller", listed = true))
        assertTrue(has(0x2020, 0x0111, "Xbox Wireless Controller", listed = true, pressed = true))
        assertFalse(has(0x2022, 0x3001, "8BitDo 64 BT", listed = true))
        assertTrue(has(0x2022, 0x3001, "8BitDo 64 BT", listed = false, pressed = true))
        // The handhelds' own pads and a pad Android sees itself: as listed.
        assertTrue(has(0x2020, 0x0111, "Odin Controller", listed = true)); assertTrue(has(0x2020, 0x0112, "Xbox Wireless Controller", listed = true))
        assertTrue(has(0x2022, 0x3001, "Retroid Pocket Controller", listed = true))
        assertTrue(has(0x045e, 0x0b13, "Xbox Wireless Controller", listed = true)); assertFalse(has(0x045e, 0x0b13, "Xbox Wireless Controller", listed = false))
    }
}
