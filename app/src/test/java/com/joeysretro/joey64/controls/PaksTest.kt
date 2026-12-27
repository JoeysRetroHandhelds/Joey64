package com.joeysretro.joey64.controls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Paks (paks mockup 2026-11-08, scratchpad build_paks2.py): Rumble on, Rumble strength, Transfer Pak. */
class PaksTest {
    private val gold = GameBoyFiles.Found("content://x/gb/Pokemon%20Gold.gbc", "Pokémon Gold (USA).gbc")

    @Test fun newFieldsRoundTrip() {
        val d = ControlsSet.defaults().players[0]
        val s = d.copy(pak = Pak.Transfer, rumbleOn = RumbleOn.Device, rumbleStrength = 40, gbGame = gold,
            gbSave = GameBoyFiles.Found("content://x/gb/s", "Pokémon Gold (USA).sav"))
        assertEquals(s, PlayerSetup.fromJson(s.toJson(), d))
        // An older file has none of them: the defaults.
        val old = PlayerSetup.fromJson(d.toJson().apply { remove("rumbleOn"); remove("rumbleStrength") }, d)
        assertEquals(RumbleOn.Controller, old.rumbleOn)
        assertEquals(100, old.rumbleStrength)
        assertNull(old.gbGame)
        // A strength off the steps falls back.
        assertEquals(100, PlayerSetup.fromJson(d.toJson().put("rumbleStrength", 133), d).rumbleStrength)
    }

    @Test fun differencesNameTheRows() {
        val d = ControlsSet.defaults().players[0]
        assertEquals(setOf("RumbleOn"), d.copy(rumbleOn = RumbleOn.Off).differences(d))
        assertEquals(setOf("RumbleStrength"), d.copy(rumbleStrength = 50).differences(d))
        assertEquals(setOf("Pak"), d.copy(gbGame = gold).differences(d))
    }

    @Test fun transferPakIsTheCoresValue() {
        assertEquals("transfer", Pak.Transfer.core)
    }

    @Test fun profilesKeepRumbleNotThePak() {
        val d = ControlsSet.defaults().players[0]
        val prof = Profile("x", 0, "pad", d.copy(rumbleOn = RumbleOn.Off, rumbleStrength = 30, pak = Pak.Transfer, gbGame = gold))
        val out = Profile.applyTo(d, prof)
        assertEquals(RumbleOn.Off, out.rumbleOn)
        assertEquals(30, out.rumbleStrength)
        assertEquals(d.pak, out.pak)
        assertNull(out.gbGame)
    }

    @Test fun gameBoyNames() {
        assertEquals("Pokémon Gold (USA)", GameBoyFiles.title("Pokémon Gold (USA).gbc"))
        assertTrue(GameBoyFiles.isGame("a.GBC")); assertTrue(GameBoyFiles.isGame("a.zip")); assertFalse(GameBoyFiles.isGame("a.sav"))
        assertTrue(GameBoyFiles.isSave("a.srm")); assertFalse(GameBoyFiles.isSave("a.gb"))
        assertTrue(GameBoyFiles.isGameBoyFolder("GBC")); assertTrue(GameBoyFiles.isGameBoyFolder("Game Boy")); assertFalse(GameBoyFiles.isGameBoyFolder("n64"))
    }

    /** Game Boy folder mockup 2026-11-08 (build_gbfolder.py): which folders are read, and the saves named like a game. */
    @Test fun gameBoyFoldersToRead() {
        // ROMs picked (as a ROM folder or a Game Boy folder): its gb and gbc folders.
        assertEquals(listOf("gb", "gbc"), GameBoyFiles.foldersToRead("ROMs", listOf("gb", "gbc", "n64", "snes"), gbFolder = true))
        assertEquals(listOf("gb", "gbc"), GameBoyFiles.foldersToRead("ROMs", listOf("gb", "gbc", "n64"), gbFolder = false))
        // A gb folder itself.
        assertEquals(listOf(""), GameBoyFiles.foldersToRead("gbc", listOf("x"), gbFolder = true))
        // The n64 ROM folder: nothing (its zips are N64 games).
        assertEquals(emptyList<String>(), GameBoyFiles.foldersToRead("n64", listOf("hacks"), gbFolder = false))
        // RetroArch's saves folder picked for Game Boy saves: itself and its Game Boy cores' folders, not the N64 core's
        // (Mario Golf (USA) is a Game Boy Color game and an N64 one).
        assertEquals(listOf("", "Gambatte", "mGBA"),
            GameBoyFiles.foldersToRead("saves", listOf("Gambatte", "Mupen64Plus-Next", "mGBA", "FCEUmm"), gbFolder = true))
    }

    @Test fun savesNamedLikeTheGame() {
        val t = "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible)"
        assertTrue(GameBoyFiles.namedLike("$t.srm", t))
        assertTrue(GameBoyFiles.namedLike("$t.sync-conflict-20250914-204718-RRJANSG.srm", t))
        assertTrue(GameBoyFiles.namedLike("pokemon - silver version (usa, europe) (sgb enhanced) (gb compatible) (1).srm", t))
        assertFalse(GameBoyFiles.namedLike("Pokemon - Silver Version (USA, Europe) (SGB Enhanced).srm", t))
        assertFalse(GameBoyFiles.namedLike("Pokemon - Gold97.srm", "Pokemon - Gold"))
    }

    @Test fun gameBoySaveCopyLivesWithTheSaves() {
        assertEquals("Pokemon Stadium 2 (USA).gb.sav", GameBoyFiles.saveFileName("Pokemon Stadium 2 (USA)"))
        // one per player: player 1 keeps the name from before (README (44)), 2-4 get their own
        assertEquals("Pokemon Stadium 2 (USA).gb.sav", GameBoyFiles.saveFileName("Pokemon Stadium 2 (USA)", 1))
        assertEquals("Pokemon Stadium 2 (USA).p2.gb.sav", GameBoyFiles.saveFileName("Pokemon Stadium 2 (USA)", 2))
        assertEquals("Pokemon Stadium 2 (USA).p4.gb.sav", GameBoyFiles.saveFileName("Pokemon Stadium 2 (USA)", 4))
    }

    @Test fun gameBoySaveCopyIsNamedAfterTheGameBoyGame() {
        // RetroArch's name: the game's (a zip's own name), so it copies to Gambatte's folder as it is, shared by Stadium 1
        // and 2; in saves/transferpak/, so it is never an N64 game's save RAM, whatever it is called.
        assertEquals("transferpak/Pokemon - Yellow Version (USA, Europe) (SGB Enhanced).srm", GameBoyFiles.saveFileFor("Pokemon - Yellow Version (USA, Europe) (SGB Enhanced).gbc"))
        assertEquals("transferpak/Pokemon - Yellow Version (USA, Europe) (SGB Enhanced).srm", GameBoyFiles.saveFileFor("Pokemon - Yellow Version (USA, Europe) (SGB Enhanced).zip"))
        assertEquals("transferpak/Pokemon Red.p2.srm", GameBoyFiles.saveFileFor("Pokemon Red.gb", 2))
        assertEquals("transferpak/Pokemon Red.p4.srm", GameBoyFiles.saveFileFor("roms/gb/Pokemon Red.gb", 4))
        assertEquals("transferpak/Perfect Dark (USA).srm", GameBoyFiles.saveFileFor("Perfect Dark (USA).gbc"))
    }

    @Test fun aPortKeepsItsCopyNameWhenAnotherPortChanges() {
        val saves = java.nio.file.Files.createTempDirectory("ports").toFile()
        try {
            val both = listOf("Pokemon Blue.gb", "Pokemon Blue.gb")
            val first = GameBoyFiles.saveTags(both, GameBoyFiles.keptTagsIn(saves))
            assertEquals(listOf(1, 2), first)
            GameBoyFiles.keepTagsIn(saves, both, first, now = 1000)
            // Player 1 picks Red: player 2 stays on Blue.p2, not player 1's old Blue, in every N64 game (Stadium 2 too).
            val after = listOf("Pokemon Red.gb", "Pokemon Blue.gb")
            assertEquals(listOf(1, 2), GameBoyFiles.saveTags(after, GameBoyFiles.keptTagsIn(saves)))
            assertTrue(File(saves, "transferpak/ports.txt").exists())
        } finally { saves.deleteRecursively() }
    }

    @Test fun aRestoredBackupsNamesWinOverNewerLines() {
        val b = "pokemon blue"
        // The backup: port 2 had Blue as .p5. Since then (newer lines here) port 2 got the plain name and port 3 .p5.
        val restored = "2\t$b\t5\t100\n"
        val folder = "2\t$b\t1\t900\n3\t$b\t5\t900\n1\tpokemon red\t1\t800\n"
        val local = "2\t$b\t1\t950\n"
        val m = GameBoyFiles.parsePorts(GameBoyFiles.restoredPorts(restored, folder, local, now = 500))
        assertEquals(5, m["2\t$b"]?.tag)
        assertEquals(951L, m["2\t$b"]?.at)
        // Port 3's .p5 goes (the restored line holds that name); other games' lines stay.
        assertNull(m["3\t$b"])
        assertEquals(1, m["1\tpokemon red"]?.tag)
    }

    @Test fun notesThatCantBeReadAreNeverWrittenOver() {
        val saves = java.nio.file.Files.createTempDirectory("ports").toFile()
        try {
            // There but unreadable (a folder in its place stands in for a read error).
            val f = File(saves, "transferpak/ports.txt").apply { mkdirs(); File(this, "inside").writeText("x") }
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Blue.gb"), listOf(1), now = 1000)
            assertTrue(f.isDirectory && File(f, "inside").readText() == "x")
            assertFalse(File(saves, "transferpak/ports.txt.tmp").exists())
        } finally { saves.deleteRecursively() }
    }

    @Test fun theNewestHolderOfACopyNameKeepsIt() {
        val saves = java.nio.file.Files.createTempDirectory("ports").toFile()
        try {
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Blue.gb", null), listOf(1, 1), now = 1000)
            // Later player 1 on Red, player 2 alone on Blue: player 2 plays Blue now, and player 1's old note goes.
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Red.gb", "Pokemon Blue.gb"), listOf(1, 1), now = 2000)
            assertEquals(listOf(2, 1), GameBoyFiles.saveTags(listOf("Pokemon Blue.gb", "Pokemon Blue.gb"), GameBoyFiles.keptTagsIn(saves)))
        } finally { saves.deleteRecursively() }
    }

    @Test fun aNewPortDoesntTakeAnAbsentPortsName() {
        val saves = java.nio.file.Files.createTempDirectory("ports").toFile()
        try {
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Blue.gb", "Pokemon Blue.gb"), listOf(1, 2), now = 1000)
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Red.gb", "Pokemon Blue.gb"), listOf(1, 2), now = 2000)
            // Player 3 joins on Blue while player 1 plays Red: player 1's Blue stays theirs.
            val t = GameBoyFiles.saveTags(listOf("Pokemon Red.gb", "Pokemon Blue.gb", "Pokemon Blue.gb"), GameBoyFiles.keptTagsIn(saves))
            assertEquals(listOf(1, 2, 3), t)
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Red.gb", "Pokemon Blue.gb", "Pokemon Blue.gb"), t, now = 3000)
            // Player 1 back on Blue gets their own copy back.
            assertEquals(listOf(1, 2, 3), GameBoyFiles.saveTags(List(3) { "Pokemon Blue.gb" }, GameBoyFiles.keptTagsIn(saves)))
        } finally { saves.deleteRecursively() }
    }

    @Test fun aClockBehindStillWritesTheNewestLine() {
        val saves = java.nio.file.Files.createTempDirectory("ports").toFile()
        try {
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Blue.gb", null), listOf(1, 1), now = 5000)
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Red.gb", "Pokemon Blue.gb"), listOf(1, 1), now = 10)
            assertEquals(mapOf("1\tpokemon red" to 1, "2\tpokemon blue" to 1), GameBoyFiles.keptTagsIn(saves).filterKeys { true })
        } finally { saves.deleteRecursively() }
    }

    @Test fun aStartWithNothingNewWritesNoNotes() {
        val saves = java.nio.file.Files.createTempDirectory("ports").toFile()
        try {
            GameBoyFiles.keepTagsIn(saves, listOf(null, null), listOf(1, 1), now = 1000)
            assertFalse(File(saves, "transferpak/ports.txt").exists())
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Blue.gb"), listOf(1), now = 1000)
            val f = File(saves, "transferpak/ports.txt"); val was = f.readText()
            GameBoyFiles.keepTagsIn(saves, listOf("Pokemon Blue.gb"), listOf(1), now = 9000)
            assertEquals(was, f.readText())
        } finally { saves.deleteRecursively() }
    }

    @Test fun twoDevicesNotesMergeNewestFirst() {
        val a = GameBoyFiles.parsePorts("1\tpokemon blue\t1\t1000\n2\tpokemon blue\t2\t1000\n")
        val b = GameBoyFiles.parsePorts("2\tpokemon blue\t1\t3000\n9\tbad\t0\t5\n")
        val m = GameBoyFiles.mergePorts(a, b).mapValues { it.value.tag }
        // Device B gave player 2 the plain name later: player 1's older claim on it goes, a bad line is dropped.
        assertEquals(mapOf("2\tpokemon blue" to 1), m)
        assertEquals(m, GameBoyFiles.parsePorts(GameBoyFiles.portsText(GameBoyFiles.mergePorts(a, b))).mapValues { it.value.tag })
    }

    @Test fun aPortNewOnTheSameGameDoesntTakeAKeptName() {
        // Player 2 alone on Blue had the plain name; player 1 picks Blue too: player 2 keeps it, player 1 gets Blue.p2.
        val kept = mapOf(GameBoyFiles.portKey(2, "Pokemon Blue.gb") to 1)
        assertEquals(listOf(2, 1), GameBoyFiles.saveTags(listOf("Pokemon Blue.gb", "Pokemon Blue.gb"), kept))
        // Kept Blue.p2 for player 2 and a newcomer player 3 and 4: every name its own.
        val k2 = mapOf(GameBoyFiles.portKey(2, "Pokemon Blue.gb") to 2)
        assertEquals(listOf(1, 2, 3, 4), GameBoyFiles.saveTags(List(4) { "Pokemon Blue.gb" }, k2))
        // Names kept the other way round stay that way.
        val swapped = mapOf(GameBoyFiles.portKey(1, "Pokemon Blue.gb") to 2, GameBoyFiles.portKey(2, "Pokemon Blue.gb") to 1)
        assertEquals(listOf(2, 1), GameBoyFiles.saveTags(listOf("Pokemon Blue.gb", "Pokemon Blue.gb"), swapped))
    }

    @Test fun twoPortsNeverShareOneSaveFile() {
        val g = GameBoyFiles
        fun files(games: List<String?>, kept: Map<String, Int> = emptyMap()) =
            g.saveTags(games, kept).mapIndexed { i, t -> games[i]?.let { g.saveFileFor(it, t).lowercase() } }
        fun List<String?>.apart() = filterNotNull().let { assertEquals(toString(), it.size, it.distinct().size) }
        // New: "Blue.p2.gb" has its own plain name, so a second "Blue" takes another number.
        val blues = listOf("Blue.gb", "Blue.gb", "Blue.p2.gb", "blue.P2.gb")
        files(blues).apart()
        files(blues.reversed()).apart()
        // Noted with one file by an earlier version: the game whose name it is keeps it, whichever port it's in.
        val kept = mapOf(g.portKey(1, "Blue.p2.gb") to 1, g.portKey(2, "Blue.gb") to 2)
        assertEquals(listOf("transferpak/blue.p2.srm", "transferpak/blue.srm"), files(listOf("Blue.p2.gb", "Blue.gb"), kept))
        val turned = mapOf(g.portKey(1, "Blue.gb") to 2, g.portKey(2, "Blue.p2.gb") to 1)
        assertEquals(listOf("transferpak/blue.srm", "transferpak/blue.p2.srm"), files(listOf("Blue.gb", "Blue.p2.gb"), turned))
        // Player 2's copy of "Blue" stays theirs while they're away: another player's "Blue.p2.gb" doesn't take it.
        assertEquals(listOf("transferpak/blue.p2.p2.srm", null), files(listOf("Blue.p2.gb", null), mapOf(g.portKey(2, "Blue.gb") to 2)))
        // Alone, one after the other, each has its own file as before.
        assertEquals(listOf("transferpak/blue.p2.srm"), files(listOf("Blue.p2.gb"), mapOf(g.portKey(1, "Blue.p2.gb") to 1)))
        assertEquals(listOf(null, "transferpak/blue.p2.srm"), files(listOf(null, "Blue.gb"), mapOf(g.portKey(2, "Blue.gb") to 2)))
        // The notes name one file once too, the newest.
        val merged = g.mergePorts(mapOf(g.portKey(1, "Blue.p2.gb") to GameBoyFiles.PortNote(1, 5)), mapOf(g.portKey(2, "Blue.gb") to GameBoyFiles.PortNote(2, 9)))
        assertEquals(setOf(g.portKey(2, "Blue.gb")), merged.keys)
    }

    @Test fun saveTagsOnlyForTheSameGameTwice() {
        // One player trading between two games: both copies keep the Game Boy game's own name.
        assertEquals(listOf(1, 1, 1, 1), GameBoyFiles.saveTags(listOf("Pokemon Yellow.zip", "Pokemon Blue.zip", null, null)))
        // Two players with their own copy of one game: the second gets its port number; a zip and a .gb of it count as one.
        assertEquals(listOf(1, 2, 1, 4), GameBoyFiles.saveTags(listOf("Pokemon Red.gb", "pokemon red.zip", null, "roms/Pokemon Red.gb")))
        assertEquals(listOf(1, 1, 3), GameBoyFiles.saveTags(listOf(null, "Pokemon Blue.gb", "Pokemon Blue.gb")))
    }

    @Test fun copyNamesMatchTheGameStartsNames() {
        val base = ControlsSet.defaults().players[0]
        val none = base.copy(pak = Pak.None)
        fun gb(n: String) = base.copy(pak = Pak.Transfer, gbGame = GameBoyFiles.Found("u-$n", n))
        // One player trading: both copies keep the Game Boy game's own name (what the data folder syncs).
        assertEquals(listOf("transferpak/Pokemon Yellow.srm", "transferpak/Pokemon Blue.srm", null, null),
            GameBoyFiles.copyNames(listOf(gb("Pokemon Yellow.zip"), gb("Pokemon Blue.zip"), none, none)))
        // The same game twice: the later port gets its number; a Game Boy game without a Transfer Pak isn't one.
        assertEquals(listOf("transferpak/Pokemon Red.srm", null, "transferpak/Pokemon Red.p3.srm", null),
            GameBoyFiles.copyNames(listOf(gb("Pokemon Red.gb"), gb("Pokemon Red.gb").copy(pak = Pak.Rumble), gb("Pokemon Red.gb"), none)))
        assertEquals(listOf(1, 1, 3, 1), GameBoyFiles.tagsFor(listOf(gb("Pokemon Red.gb"), gb("Pokemon Red.gb").copy(pak = Pak.Rumble), gb("Pokemon Red.gb"), none)))
    }

    @Test fun defaultSaveIsTheSameNameSavFirst() {
        val srm = GameBoyFiles.Found("u1", "Pokémon Gold (USA).srm")
        val sav = GameBoyFiles.Found("u2", "pokémon gold (usa).sav")
        val other = GameBoyFiles.Found("u3", "Pokémon Silver (USA).sav")
        assertEquals(sav, GameBoyFiles.saveFor(gold, listOf(srm, other, sav)))
        assertEquals(srm, GameBoyFiles.saveFor(gold, listOf(srm, other)))
        assertNull(GameBoyFiles.saveFor(gold, listOf(other)))
    }
}
