package com.joeysretro.joey64.controls

import android.view.KeyEvent
import com.joeysretro.joey64.saves.AppBackup
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Buttons and hotkeys per controller (mockup 2026-12-25). */
class PadsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val bitdo = DeviceChoice.Pad("8bitdo", "8BitDo Pro 2")
    private val xbox = DeviceChoice.Pad("xbox", "Xbox Wireless Controller")
    private val l3 = KeyEvent.KEYCODE_BUTTON_THUMBL
    private val select = KeyEvent.KEYCODE_BUTTON_SELECT
    private fun key(c: Int) = PadInput.Key(c)
    private fun setup(d: DeviceChoice, dead: Int, pak: Pak = Pak.Auto) =
        AutoMap.byPosition(d, AutoMap.FaceCodes.POSITION).copy(deadZone = dead, pak = pak)
    private fun set(vararg p: PlayerSetup) = ControlsSet(List(4) { p.getOrNull(it) ?: setup(DeviceChoice.None, 10) })
    private fun dir() = File(tmp.root, "controls").apply { mkdirs() }
    private fun editor(s: ControlsStore, game: String? = null) = ControlsEditor(s, game) { setup(it.device, 10) }
    /** An install from before: no pads.json. */
    private fun before(set: ControlsSet, hotkeys: Hotkeys? = null, seen: String = "8bitdo\nold\n"): ControlsStore {
        File(dir(), "all.json").writeText(set.toJson().toString(1))
        hotkeys?.let { File(dir(), "hotkeys.json").writeText(it.toJson().toString(1)) }
        File(dir(), "seen.txt").writeText(seen)
        return ControlsStore(dir())
    }

    // ---- the first start after the update ----

    @Test fun theUpdateChangesNothingInPlay() {
        val was = set(setup(bitdo, 25), setup(DeviceChoice.BuiltIn, 15, Pak.Rumble))
        val hk = Hotkeys().withButton(l3).withKey(HotkeyAction.Reset, KeyEvent.KEYCODE_BUTTON_Y).copy(ffSpeed = 200)
        val s = before(was, hk)
        val files = listOf("all.json", "hotkeys.json", "seen.txt").associateWith { File(dir(), it).readText() }
        assertEquals(was, s.all())
        assertEquals(was, s.forGame("Mario"))
        for (id in listOf(ControlsStore.BUILT_IN, "8bitdo", "old", "never seen")) assertEquals(id, hk, s.hotkeysFor(id))
        // The files are as they were, and copied.
        for ((f, text) in files) { assertEquals(text, File(dir(), f).readText()); assertEquals(text, File(dir(), "before-pads/$f").readText()) }
        assertEquals(listOf(bitdo), s.knownPads())
        // A second start reads it the same.
        assertEquals(hk, ControlsStore(dir()).hotkeysFor("8bitdo"))
        assertEquals(was, ControlsStore(dir()).all())
    }

    @Test fun aCopyOfTheOldControlsThatWasCutOffIsFinished() {
        val names = listOf("all.json", "hotkeys.json", "seen.txt")
        val was = set(setup(bitdo, 25), setup(DeviceChoice.BuiltIn, 15, Pak.Rumble))
        // Stopped after each number of files, the next one there in part (or under the name it's written as).
        for (whole in 0..2) for (cut in listOf("", "part", "half")) {
            dir().deleteRecursively()
            val s = before(was, Hotkeys().withButton(l3))
            val keep = File(dir(), "before-pads").apply { mkdirs() }
            for (f in names.take(whole)) File(dir(), f).copyTo(File(keep, f))
            val bytes = File(dir(), names[whole]).readBytes()
            if (cut == "half") File(keep, names[whole]).writeBytes(bytes.copyOf(bytes.size / 2))
            if (cut == "part") File(keep, names[whole] + ".part").writeBytes(bytes.copyOf(bytes.size / 2))
            assertEquals(was, s.all()); s.knownPads()
            assertEquals("$whole whole, $cut", names, keep.list()!!.sorted())
            for (f in names) assertEquals("$whole whole, $cut: $f", File(dir(), f).readText(), File(keep, f).readText())
        }
    }

    @Test fun aCopyThatFailedIsTriedAgainBeforeAnythingChanges() {
        val was = set(setup(bitdo, 25), setup(DeviceChoice.BuiltIn, 15, Pak.Rumble))
        for (change in listOf("start", "controls", "hotkeys")) {
            dir().deleteRecursively()
            val s = before(was, Hotkeys().withButton(l3))
            val old = listOf("all.json", "hotkeys.json", "seen.txt").associateWith { File(dir(), it).readText() }
            // Something is in the way of the last file, for one start.
            val block = File(dir(), "before-pads/seen.txt.part").apply { mkdirs() }
            File(block, "x").writeText("x")
            assertEquals(was, s.all()); assertTrue(s.knownPads().isNotEmpty())
            assertFalse(change, File(dir(), "before-pads/seen.txt").exists())
            block.deleteRecursively()
            val t = ControlsStore(dir())
            when (change) {
                "start" -> t.knownPads()
                "controls" -> t.saveAll(set(setup(bitdo, 40)))
                else -> t.saveHotkeys(Hotkeys())
            }
            assertEquals(change, old, File(dir(), "before-pads").listFiles()!!.associate { it.name to it.readText() })
            assertTrue(change, File(dir(), "pads.json").isFile)
        }
    }

    @Test fun controlsCanBeChangedWhileTheCopyFails() {
        val s = before(set(setup(bitdo, 25)))
        File(dir(), "before-pads").writeText("in the way")
        val new = set(setup(bitdo, 40))
        s.saveAll(new)
        assertEquals(new, ControlsStore(dir()).all())
        assertTrue(File(dir(), "pads.json").isFile)
    }

    @Test fun theCopyOfTheOldControlsStaysAsItWasTaken() {
        val s = before(set(setup(bitdo, 25)))
        s.knownPads()
        val keep = File(dir(), "before-pads")
        val had = keep.listFiles()!!.associate { it.name to it.readText() }
        assertEquals(setOf("all.json", "seen.txt"), had.keys)
        // The controls change later, and pads.json can't be read one day.
        File(dir(), "all.json").appendText(" "); File(dir(), "hotkeys.json").writeText(Hotkeys().toJson().toString())
        File(dir(), "pads.json").writeText("{")
        ControlsStore(dir()).knownPads()
        assertEquals(had, keep.listFiles()!!.associate { it.name to it.readText() })
    }

    @Test fun aGamesOwnRowsAreTheSameAfterTheUpdate() {
        val was = set(setup(bitdo, 25), setup(DeviceChoice.BuiltIn, 15))
        File(dir(), "games").mkdirs()
        val own = was.with(0, was.players[0].with(N64Button.A, key(l3)))
        File(dir(), "games/Mario.json").writeText(own.toJson().put("own", JSONArray().put(JSONArray().put("A")).put(JSONArray()).put(JSONArray()).put(JSONArray())).toString())
        val s = before(was)
        assertEquals(own, s.forGame("Mario"))
        // Another controller for the player: the game's change stays with the player.
        editor(s, "Mario").setDevice(0, xbox, setup(xbox, 5))
        val now = s.forGame("Mario").players[0]
        assertEquals(xbox, now.device); assertEquals(5, now.deadZone); assertEquals(key(l3), now.buttons[N64Button.A])
    }

    @Test fun aFreshInstallHasNothingToKeep() {
        val s = ControlsStore(dir())
        assertEquals(ControlsSet.defaults(), s.all())
        assertTrue(s.knownPads().isEmpty())
        assertEquals(0, dir().listFiles()!!.size)
        s.saveAll(ControlsSet.defaults())
        assertFalse(File(dir(), "before-pads").exists())
    }

    @Test fun aDamagedPadsFileStartsOverFromTheSharedFiles() {
        val was = set(setup(bitdo, 25))
        val s = before(was, Hotkeys().withButton(l3)); s.knownPads()
        File(dir(), "pads.json").writeText("{ damaged")
        assertEquals(was, ControlsStore(dir()).all())
        assertEquals(l3, ControlsStore(dir()).hotkeysFor("8bitdo").button)
    }

    // ---- buttons ----

    @Test fun aReplacedControllerHasItsButtonsAgain() {
        val s = before(set(setup(bitdo, 25)))
        val e = editor(s)
        e.setDevice(0, xbox, setup(xbox, 5))
        assertEquals(5, s.all().players[0].deadZone)
        e.set(0, e.shown.players[0].copy(deadZone = 30))
        e.setDevice(0, bitdo, setup(bitdo, 0))
        assertEquals(25, s.all().players[0].deadZone)
        e.setDevice(0, DeviceChoice.None)
        ControlsEditor(ControlsStore(dir()), null) { it }.setDevice(2, xbox, setup(xbox, 0))
        assertEquals(30, s.all().players[2].deadZone)
        // Picked again for the player who has it: nothing changes.
        editor(s).setDevice(2, xbox, setup(xbox, 0))
        assertEquals(30, s.all().players[2].deadZone)
    }

    @Test fun theBuiltInControlsTurnedOffHaveTheirButtonsAgain() {
        val s = before(set(setup(DeviceChoice.BuiltIn, 25)))
        val card = NewPadCard(s.all(), xbox, false, null, ConnectSettings(builtIn = BuiltInTaken.Off))
        s.saveAll(card.pick(0, setup(xbox, 5)))
        assertTrue(s.all().players.none { it.device == DeviceChoice.BuiltIn })
        editor(s).setDevice(1, DeviceChoice.BuiltIn, setup(DeviceChoice.BuiltIn, 0))
        assertEquals(25, s.all().players[1].deadZone)
    }

    @Test fun swappedPlayersKeepTheirPaks() {
        val s = before(set(setup(bitdo, 25, Pak.Rumble), setup(xbox, 5, Pak.Controller)))
        editor(s).setDevice(0, xbox)
        val (a, b) = s.all().players
        assertEquals(listOf(xbox, bitdo), listOf(a.device, b.device))
        assertEquals(listOf(5, 25), listOf(a.deadZone, b.deadZone))
        assertEquals(listOf(Pak.Rumble, Pak.Controller), listOf(a.pak, b.pak))
        // The card's swap does the same.
        val back = NewPadCard(s.all(), bitdo, true, null, ConnectSettings(), true).pick(0, setup(bitdo, 0))
        assertEquals(listOf(25, 5), back.players.take(2).map { it.deadZone })
        assertEquals(listOf(Pak.Rumble, Pak.Controller), back.players.take(2).map { it.pak })
    }

    @Test fun playingOnTheBuiltInControlsForNowUsesTheirsAndSavesNothing() {
        val s = before(set(setup(bitdo, 25, Pak.Rumble), setup(DeviceChoice.BuiltIn, 15)))
        val text = File(dir(), "all.json").readText()
        val p = s.playing("Mario", 0, DeviceChoice.BuiltIn, setup(DeviceChoice.BuiltIn, 0))
        assertEquals(15, p.deadZone); assertEquals(Pak.Rumble, p.pak); assertEquals(DeviceChoice.BuiltIn, p.device)
        assertEquals(text, File(dir(), "all.json").readText())
    }

    // ---- hotkeys ----

    @Test fun aHotkeyChangedOnOneControllerStaysThere() {
        val s = before(set(setup(bitdo, 25), setup(DeviceChoice.BuiltIn, 15)))
        val e = editor(s)
        e.showHotkeysOf(bitdo)
        e.setHotkeys(e.hotkeys.withButton(l3).copy(ffSpeed = 150))
        assertEquals(l3, s.hotkeysFor("8bitdo").button)
        assertEquals(select, s.hotkeysFor(ControlsStore.BUILT_IN).button)
        assertEquals(select, s.hotkeysFor("old").button)
        // The speed is every controller's.
        for (id in listOf(ControlsStore.BUILT_IN, "8bitdo", "old")) assertEquals(150, s.hotkeysFor(id).ffSpeed)
        e.showHotkeysOf(DeviceChoice.BuiltIn)
        e.setHotkeys(e.hotkeys.withKey(HotkeyAction.Reset, KeyEvent.KEYCODE_BUTTON_Y).copy(ffSpeed = 300))
        assertNull(s.hotkeysFor("8bitdo").keys[HotkeyAction.Reset])
        assertEquals(300, s.hotkeysFor("8bitdo").ffSpeed)
        assertEquals(l3, s.hotkeysFor("8bitdo").button)
    }

    @Test fun aNewControllerCopiesTheBuiltInHotkeysAsTheyAre() {
        val s = before(set(setup(DeviceChoice.BuiltIn, 15)))
        s.saveHotkeys(s.hotkeys().withButton(l3))
        s.markPadSeen("xbox", xbox.name)
        s.saveHotkeys(s.hotkeys().withButton(select))
        assertEquals(l3, s.hotkeysFor("xbox").button)
        assertEquals(select, s.hotkeysFor("old").button) // seen before the change: today's hotkeys then
        assertEquals(listOf(xbox), s.knownPads())
        // Seen before the update by ID only: listed once it has connected.
        s.markPadSeen("old", "Old pad")
        assertEquals(select, s.hotkeysFor("old").button)
        assertEquals(listOf("old", "xbox"), s.knownPads().map { it.descriptor }.sorted())
    }

    // ---- identical controllers ----

    private var clock = 0L
    private val here = LinkedHashMap<Int, String>()
    private val numbers = PadNumbers(400) { clock }
    private fun n(id: Int) = numbers.number(id, here[id]!!) { here.toList() }

    @Test fun identicalControllersAreNumberedInTheOrderTheyConnected() {
        here[7] = "a"; here[5] = "a"; here[6] = "b"
        assertEquals(listOf(1, 2, 1), listOf(n(5), n(7), n(6)))
        assertEquals("a", PadIds.id("a", 1)); assertEquals("a#2", PadIds.id("a", 2))
    }

    @Test fun theSecondKeepsItsNumberWhenTheFirstGoes() {
        here[5] = "a"; here[7] = "a"; n(5); n(7); clock = 1000
        here.remove(5)
        assertEquals(2, n(7))
        here[9] = "a" // back under a new device id
        assertEquals(1, n(9)); assertEquals(2, n(7))
        clock = 2000
        here.remove(7); here.remove(9); here[11] = "a" // alone again
        assertEquals(1, n(11))
        here[12] = "a"
        assertEquals(2, n(12)); assertEquals(1, n(11))
    }

    @Test fun aShortLivedCopyTakesNoNumber() {
        here[5] = "a"; here[6] = "a"
        assertEquals(2, n(6)); clock = 80
        here.remove(5)
        assertEquals(1, n(6)); clock = 1000
        assertEquals(1, n(6))
    }

    /** Nothing asked between the copy's end and [PadNumbers]' settling: its number was only for now all the same. */
    @Test fun aShortLivedCopyTakesNoNumberWhenNothingAsksMeanwhile() {
        here[10] = "a"; here[11] = "a"
        assertEquals(2, n(11)); clock = 100
        here.remove(10); numbers.gone(10); clock = 500
        assertEquals(1, n(11))
    }

    @Test fun aStablePairKeepsItsNumbersWhenNothingAsksMeanwhile() {
        here[10] = "a"; here[11] = "a"
        n(11); clock = 5000
        here.remove(10); numbers.gone(10)
        assertEquals(2, n(11))
        numbers.gone(99)
        assertEquals(2, n(11))
    }

    @Test fun aCopyThatGoesLeavesASettledControllerAlone() {
        here[10] = "a"; here[11] = "a"
        n(10); n(11); clock = 5000
        here[12] = "a"; assertEquals(3, n(12)); clock = 5100
        here.remove(12); numbers.gone(12)
        assertEquals(listOf(1, 2), listOf(n(10), n(11)))
    }

    @Test fun aDeviceGoneFromTheListStillHasANumber() = assertEquals(1, numbers.number(3, "a") { emptyList() })

    @Test fun identicalControllersHaveTheirOwnButtonsAndHotkeysAndAName() {
        val s = before(set(setup(DeviceChoice.BuiltIn, 15)), seen = "")
        s.markPadSeen("a", "8BitDo Pro 2")
        val second = DeviceChoice.Pad("a#2", s.padName("a#2", "8BitDo Pro 2"))
        assertEquals("8BitDo Pro 2 (2)", second.name)
        val first = DeviceChoice.Pad("a", "8BitDo Pro 2")
        val e = editor(s)
        e.setDevice(1, first, setup(first, 5)); e.setDevice(2, second, setup(second, 20))
        assertFalse(first == second)
        assertEquals(listOf(5, 20), s.all().players.slice(1..2).map { it.deadZone })
        e.showHotkeysOf(second); e.setHotkeys(e.hotkeys.withButton(l3))
        assertEquals(select, s.hotkeysFor("a").button); assertEquals(l3, s.hotkeysFor("a#2").button)
        assertEquals(listOf("8BitDo Pro 2", "8BitDo Pro 2 (2)"), s.knownPads().map { it.name })
        assertTrue(s.padSeen("a#2")); assertFalse(s.padSeen("a#3"))
    }

    @Test fun twoAndroidTellsApartWithOneNameAreNumberedInTheLists() {
        val s = before(set(setup(DeviceChoice.Pad("x", "Pad"), 5), setup(DeviceChoice.Pad("y", "Pad"), 20)), seen = "x\ny\n")
        assertEquals(listOf("Pad", "Pad (2)"), s.knownPads().map { it.name })
        assertEquals(listOf("Pad", "Pad (2)"), s.all().players.take(2).map { (it.device as DeviceChoice.Pad).name })
        assertEquals("Pad (3)", s.padName("z", "Pad"))
        assertEquals("Pad (2)", s.padName("y", "Pad")) // its name stays its own
        assertEquals("Pad (2)", PadIds.name("q#2", "Pad", emptyMap()))
    }

    @Test fun trackedOwnersTellIdenticalControllersApart() {
        val set = set(setup(DeviceChoice.Pad("a", "P"), 5), setup(DeviceChoice.Pad("a#2", "P (2)"), 20))
        val owners = HashMap<Int, Int>(); val names = HashMap<Int, String>()
        NewPads.trackAssigned(set, 9, "a#2", "P (2)", owners, names)
        assertEquals(mapOf(9 to 1), owners)
    }

    // ---- backups and the settings copy ----

    @Test fun anOldCopysHotkeysAreEveryControllers() {
        val s = before(set(setup(bitdo, 25), setup(DeviceChoice.BuiltIn, 15)))
        s.saveHotkeysFor("8bitdo", s.hotkeysFor("8bitdo").withButton(l3))
        // The copy's files over these, without a pads.json.
        File(dir(), "all.json").writeText(set(setup(xbox, 40), setup(DeviceChoice.BuiltIn, 35)).toJson().toString())
        File(dir(), "hotkeys.json").writeText(Hotkeys().withButton(KeyEvent.KEYCODE_BUTTON_THUMBR).toJson().toString())
        s.hotkeysToAll()
        for (id in listOf(ControlsStore.BUILT_IN, "8bitdo", "old")) assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBR, s.hotkeysFor(id).button)
        // The copy's players play as the copy says; a controller it doesn't know keeps its buttons.
        assertEquals(listOf(40, 35), s.all().players.take(2).map { it.deadZone })
        editor(s).setDevice(0, bitdo, setup(bitdo, 0))
        assertEquals(25, s.all().players[0].deadZone)
        editor(s).setDevice(0, xbox, setup(xbox, 0))
        assertEquals(40, s.all().players[0].deadZone)
    }

    @Test fun aCopyFromAnotherModelBringsItsControllersNotItsBuiltInControls() {
        val s = before(set(setup(DeviceChoice.BuiltIn, 15), setup(bitdo, 25)))
        s.saveHotkeysFor("8bitdo", s.hotkeysFor("8bitdo").withButton(l3))
        val other = ControlsStore(File(tmp.root, "other"))
        other.saveAll(set(setup(DeviceChoice.BuiltIn, 45), setup(xbox, 5), setup(DeviceChoice.Pad("8bitdo-b", "8BitDo Pro 2"), 20)))
        other.saveHotkeysFor("xbox", other.hotkeysFor("xbox").withButton(KeyEvent.KEYCODE_BUTTON_THUMBR))
        assertEquals(1, AppBackup.carryControls(tmp.root, mapOf("controls/pads.json" to File(tmp.root, "other/pads.json").readBytes())))
        val now = ControlsStore(dir())
        assertEquals(15, now.ownSetup(DeviceChoice.BuiltIn)!!.deadZone)
        assertEquals(5, now.ownSetup(xbox)!!.deadZone); assertEquals(KeyEvent.KEYCODE_BUTTON_THUMBR, now.hotkeysFor("xbox").button)
        assertEquals(25, now.ownSetup(bitdo)!!.deadZone); assertEquals(l3, now.hotkeysFor("8bitdo").button)
        assertEquals("8BitDo Pro 2 (2)", now.padNames()["8bitdo-b"])
    }

    @Test fun theCopyFromBeforeStaysOnThisDevice() {
        assertTrue(AppBackup.settingsFile("controls/pads.json"))
        assertFalse(AppBackup.settingsFile("controls/before-pads/all.json"))
        assertTrue(com.joeysretro.joey64.saves.SettingsMirror.removedSince(setOf("files/controls/pads.json"), emptySet()).isEmpty())
    }

    @Test fun anOlderJoey64ReadsWhatThisOneWrites() {
        // It reads all.json and hotkeys.json as before; the second identical controller is one it hasn't met.
        val s = before(set(setup(bitdo, 25)))
        s.saveHotkeysFor("8bitdo", s.hotkeysFor("8bitdo").withButton(l3))
        assertEquals(1, JSONObject(File(dir(), "all.json").readText()).getInt("version"))
        assertEquals(select, Hotkeys.fromJson(JSONObject(File(dir(), "hotkeys.json").apply { if (!isFile) writeText(Hotkeys().toJson().toString()) }.readText())).button)
    }

    @Test fun theCardSaysItsOwnButtonsComeBackOnlyWhenItHasSome() {
        val s = before(set(setup(DeviceChoice.BuiltIn, 15), setup(bitdo, 25)))
        assertTrue(s.ownSetup(bitdo) != null)
        s.markPadSeen("xbox", xbox.name) // Not now: seen, never a player's
        assertNull(s.ownSetup(xbox))
    }
}
