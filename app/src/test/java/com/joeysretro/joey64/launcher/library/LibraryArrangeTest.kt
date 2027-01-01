package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.data.LibraryGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings › Library's Show and Covers rows (mockup 2026-11-08). */
class LibraryArrangeTest {
    private fun g(id: Long, title: String, region: Char? = 'E', code: String? = null, rev: Int? = 0, listed: Boolean = true,
                  fav: Boolean = false, last: Long? = null, secs: Long = 0, added: Long = 0) =
        LibraryGame(id, title, (if (listed) "l" else "h") + id.toString().padStart(31, '0'), headerId = code, region = region, revision = rev,
            favourite = fav, lastPlayedAt = last, playSeconds = secs, addedAt = added)

    private val conkerU = g(1, "Conker's Bad Fur Day (USA)", 'E', "NFUE")
    private val conkerE = g(2, "Conker's Bad Fur Day (Europe)", 'P', "NFUP")
    private val ootU0 = g(3, "Legend of Zelda, The - Ocarina of Time (USA)", 'E', "CZLE", rev = 0)
    private val ootU2 = g(4, "Legend of Zelda, The - Ocarina of Time (USA) (Rev 2)", 'E', "CZLE", rev = 2)
    private val ootJ = g(5, "Zelda no Densetsu - Toki no Ocarina (Japan)", 'J', "CZLJ")
    private val ootBeta = g(6, "Legend of Zelda, The - Ocarina of Time (USA) (Beta)", 'E', "CZLE", rev = 3)
    private val hack = g(7, "Ocarina of Time Master Quest Hack", 'E', "CZLE", listed = false)
    private val disk = g(8, "SimCity 64 (Japan)", null, null)
    private val all = listOf(conkerU, conkerE, ootU0, ootU2, ootJ, ootBeta, hack, disk)
    private val listed = all.filter { it.md5.startsWith("l") }.map { it.md5 }.toSet()
    private val every = RegionGroup.entries.toSet()

    private fun ids(l: List<LibraryGame>) = l.map { it.id }

    @Test fun regionsComeFromTheHeaderCode() {
        assertEquals(setOf(RegionGroup.USA), LibraryArrange.regionsOf('E'))
        assertEquals(setOf(RegionGroup.USA, RegionGroup.Japan), LibraryArrange.regionsOf('A'))
        assertEquals(setOf(RegionGroup.Europe), LibraryArrange.regionsOf('U'))
        assertEquals(setOf(RegionGroup.Other), LibraryArrange.regionsOf('B'))
        assertEquals(setOf(RegionGroup.Other), LibraryArrange.regionsOf(null))
    }

    @Test fun regionsLabel() {
        assertEquals("All regions", LibraryArrange.regionsLabel(com.joeysretro.joey64.TestWords, every))
        assertEquals("USA", LibraryArrange.regionsLabel(com.joeysretro.joey64.TestWords, setOf(RegionGroup.USA)))
        assertEquals("USA, Japan", LibraryArrange.regionsLabel(com.joeysretro.joey64.TestWords, setOf(RegionGroup.Japan, RegionGroup.USA)))
    }

    @Test fun allRegionsWithoutOneVersionShowsEverything() {
        assertEquals(ids(all), ids(LibraryArrange.visible(all, every, false, listed)))
    }

    @Test fun onlyTickedRegionsShow() {
        assertEquals(listOf(2L), ids(LibraryArrange.visible(all, setOf(RegionGroup.Europe), false, listed)))
        assertEquals(listOf(5L, 8L), ids(LibraryArrange.visible(all, setOf(RegionGroup.Japan, RegionGroup.Other), false, listed)))
    }

    @Test fun oneVersionKeepsTheFirstTickedRegionsNewestRevision() {
        // USA first: Conker (USA), OoT Rev 2 (not the beta); the hack and the disk always show.
        assertEquals(listOf(1L, 4L, 7L, 8L), ids(LibraryArrange.visible(all, every, true, listed)))
        // Without USA: Conker (Europe), OoT (Japan).
        assertEquals(listOf(2L, 5L, 8L), ids(LibraryArrange.visible(all, setOf(RegionGroup.Europe, RegionGroup.Japan, RegionGroup.Other), true, listed)))
    }

    @Test fun oneVersionWithoutNoIntroFactsGroupsNothing() {
        assertEquals(ids(all), ids(LibraryArrange.visible(all, every, true, emptySet())))
    }

    // The rule measured on the Odin 3's 1,231-game library (Versions mockup, 2026-11-11).
    private fun arrange(vararg gs: LibraryGame, regions: Set<RegionGroup> = every, betas: BetaMode = BetaMode.WithGame) =
        LibraryArrange.arrange(gs.toList(), regions, true, gs.filter { it.md5.startsWith("l") }.map { it.md5 }.toSet(), betas)

    @Test fun twoNamesUnderOneCodeForOneDestinationAreTwoGames() {
        // Ocarina of Time and its Master Quest share CZL; homebrew took NED from Power Struggle.
        val mq = g(10, "Legend of Zelda, The - Ocarina of Time - Master Quest (USA) (Debug) (GameCube)", 'E', "CZLE")
        val ps = g(11, "Power Struggle (USA)", 'E', "NEDE")
        val styx = g(12, "Styx (World) (Aftermarket) (Unl)", 'E', "NEDE")
        val slime = g(13, "Slime Heist (World)", 'E', "NEDE")
        assertEquals(listOf(4L, 10L, 11L, 12L, 13L), ids(arrange(ootU2, mq, ps, styx, slime).shown))
    }

    @Test fun aNameLikeAGameThatHasItsDestinationIsAGameOfItsOwn() {
        // Toki no Ocarina GC is like Ocarina of Time's Japanese name, which has a Japanese copy: it doesn't join
        // Master Quest just because Master Quest had none. (GC Ura is Master Quest's, but nothing in its name says so.)
        val mq = g(70, "Legend of Zelda, The - Ocarina of Time - Master Quest (USA) (GameCube)", 'E', "CZLE", rev = 15)
        val gc = g(71, "Zelda no Densetsu - Toki no Ocarina GC (Japan) (GameCube)", 'J', "CZLJ", rev = 15)
        val ura = g(72, "Zelda no Densetsu - Toki no Ocarina GC Ura (Japan) (GameCube)", 'J', "CZLJ", rev = 15)
        assertEquals(listOf(4L, 70L, 71L, 72L), ids(arrange(ootU2, ootJ, mq, gc, ura).shown))
    }

    @Test fun regionalNamesAndTheSameNameUnderTwoCodesAreOneGame() {
        val sf = g(20, "Star Fox 64 (USA)", 'E', "NFXE")
        val lylat = g(21, "Lylat Wars (Europe) (En,Fr,De)", 'P', "NFXP")
        val ootE = g(22, "Legend of Zelda, The - Ocarina of Time (Europe) (En,Fr,De)", 'P', "NZLP")
        val a = arrange(sf, lylat, ootU2, ootJ, ootE)
        assertEquals(listOf(20L, 4L), ids(a.shown))
        assertEquals(listOf(4L, 22L, 5L), ids(a.versions.getValue(5L).copies))
        assertEquals(listOf(20L, 21L), ids(a.versions.getValue(21L).copies))
    }

    @Test fun betasGoWithTheGameOfTheirNameNotTheirCode() {
        // 007's v2 beta carries Mortal Kombat 4's code.
        val bond = g(30, "007 - The World Is Not Enough (USA)", 'E', "NO7E")
        val beta = g(31, "007 - The World Is Not Enough (USA) (v2) (Beta)", 'E', "NM4E", listed = false)
        val mk4 = g(32, "Mortal Kombat 4 (USA)", 'E', "NM4E")
        assertEquals(listOf(30L, 32L), ids(arrange(bond, beta, mk4).shown))
        assertEquals(listOf(30L, 31L), ids(arrange(bond, beta, mk4).versions.getValue(30L).copies))
        assertEquals(listOf(30L, 31L, 32L), ids(arrange(bond, beta, mk4, betas = BetaMode.OwnTile).shown))
        assertEquals(listOf(30L, 32L), ids(arrange(bond, beta, mk4, betas = BetaMode.Hidden).shown))
        assertTrue(arrange(bond, beta, mk4, betas = BetaMode.Hidden).versions.isEmpty())
    }

    @Test fun aGameNoOneReleasedKeepsItsOwnTile() {
        // Glover 2 has Glover's code; there's no Glover 2 release, so its prototype is a tile of its own.
        val glover = g(40, "Glover (USA)", 'E', "NGVE")
        val gloverUnl = g(41, "Glover (USA) (Aftermarket) (Unl)", 'E', "NGVE", rev = 1)
        val glover2 = g(42, "Glover 2 (USA) (Proto)", 'E', "NGVE")
        val a = arrange(glover, gloverUnl, glover2)
        assertEquals(listOf(40L, 42L), ids(a.shown))
        // The cartridge before the aftermarket copy, newer revision or not.
        assertEquals(listOf(40L, 41L), ids(a.versions.getValue(41L).copies))
    }

    @Test fun theCartBeforeAPortAndTheCopyPlayedOrPickedLast() {
        val gc = g(50, "Legend of Zelda, The - Ocarina of Time (USA) (GameCube)", 'E', "CZLE", rev = 15)
        assertEquals(listOf(4L), ids(arrange(ootU0, ootU2, gc).shown))
        assertEquals(listOf(4L, 3L, 50L), ids(arrange(ootU0, ootU2, gc).versions.getValue(4L).copies))
        val played = gc.copy(lastPlayedAt = 100)
        assertEquals(listOf(50L), ids(arrange(ootU0, ootU2, played).shown))
        val picked = ootU0.copy(pickedAt = 200)
        assertEquals(listOf(3L), ids(arrange(picked, ootU2, played).shown))
        // The Versions order doesn't move with the pick.
        assertEquals(listOf(4L, 3L, 50L), ids(arrange(picked, ootU2, played).versions.getValue(3L).copies))
        assertEquals(3L, arrange(picked, ootU2, played).versions.getValue(50L).plays.id)
    }

    // Queue 5s (2026-11-26/27): the most saves and states plays, only when no copy was last played or picked.
    @Test fun theCopyWithTheMostSavesPlaysWhenNoneWasPlayedOrPicked() {
        val gc = g(50, "Legend of Zelda, The - Ocarina of Time (USA) (GameCube)", 'E', "CZLE", rev = 15)
        fun plays(saves: Map<Long, Int>, vararg gs: LibraryGame) =
            LibraryArrange.arrange(gs.toList(), every, true, gs.filter { it.md5.startsWith("l") }.map { it.md5 }.toSet(), saves = saves)
                .versions.getValue(gs.first().id).plays.id
        assertEquals(4L, plays(emptyMap(), ootU0, ootU2, gc))
        assertEquals(3L, plays(mapOf(3L to 2), ootU0, ootU2, gc))                       // only states count too
        assertEquals(50L, plays(mapOf(3L to 2, 50L to 5), ootU0, ootU2, gc))           // the most wins, a port included
        assertEquals(4L, plays(mapOf(3L to 2, 4L to 2), ootU0, ootU2, gc))             // a tie: today's order
        assertEquals(4L, plays(mapOf(3L to 0), ootU0, ootU2, gc))                      // none: today's order
        assertEquals(50L, plays(mapOf(3L to 9), ootU0, ootU2, gc.copy(lastPlayedAt = 1)))  // played wins
        assertEquals(4L, plays(mapOf(3L to 9), ootU0, ootU2.copy(pickedAt = 1), gc))      // picked wins
        // The Versions order doesn't move with it.
        assertEquals(listOf(4L, 3L, 50L), ids(LibraryArrange.arrange(listOf(ootU0, ootU2, gc), every, true,
            setOf(ootU0.md5, ootU2.md5, gc.md5), saves = mapOf(50L to 3)).versions.getValue(50L).copies))
        // An early copy with saves plays too (With the game).
        assertEquals(6L, plays(mapOf(6L to 1), ootU0, ootU2, ootBeta))
    }

    @Test fun saveFilesCountForTheirGame() {
        val n = "Mario Tennis (USA) (Rev 1)"
        for (f in listOf("$n.srm", "$n.state", "$n.state3", "$n.state.auto", "$n.state.auto4", "$n.ndd.disk_save"))
            assertEquals(f, n, LibraryArrange.saveFileOf(f))
        for (f in listOf("$n.state.png", "$n.state.auto.png", "$n.gb.sav", "$n.p2.gb.sav", "$n.state.auto.new", "$n.txt"))
            assertNull(f, LibraryArrange.saveFileOf(f))
    }

    @Test fun versionTagsCountBeforeTheHeaderRevision() {
        val v10 = g(60, "Homebrew Game (World) (v1.0) (Aftermarket) (Unl)", 'E', "NHBE", rev = 3)
        val v11 = g(61, "Homebrew Game (World) (v1.1) (Aftermarket) (Unl)", 'E', "NHBE", rev = 0)
        assertEquals(listOf(61L), ids(arrange(v10, v11).shown))
    }

    @Test fun withoutOneVersionNothingFolds() {
        val a = LibraryArrange.arrange(all, every, false, listed)
        assertEquals(ids(all), ids(a.shown))
        assertTrue(a.versions.isEmpty())
    }

    // Signed in to RetroAchievements, a copy with achievements plays first (2026-12-10), above region and early copies.
    private fun playsWithSets(sets: Set<String>, vararg gs: LibraryGame, last: Map<Long, Int> = emptyMap()) =
        LibraryArrange.arrange(gs.toList(), every, true, gs.filter { it.md5.lowercase().startsWith("l") }.map { it.md5 }.toSet(),
            saves = last, withSets = sets).versions.getValue(gs.first().id).plays.id

    @Test fun aCopyWithAchievementsPlaysFirst() {
        // Only Japan's Ocarina has a set: it beats USA's region order and Rev 2.
        assertEquals(5L, playsWithSets(setOf(ootJ.md5), ootU0, ootU2, ootJ))
        // Hashes come lower case from the set list; a copy's MD5 matches whatever its case.
        val upper = g(5, "Zelda no Densetsu - Toki no Ocarina (Japan)", 'J', "CZLJ").let { it.copy(md5 = it.md5.uppercase()) }
        assertEquals(5L, playsWithSets(setOf(ootJ.md5), ootU0, ootU2, upper))
        // Several copies with sets: the usual order among them (USA Rev 2).
        assertEquals(4L, playsWithSets(setOf(ootU0.md5, ootU2.md5, ootJ.md5), ootU0, ootU2, ootJ))
        // A beta with a set beats a release without one.
        assertEquals(6L, playsWithSets(setOf(ootBeta.md5), ootU2, ootBeta))
        // No set list (signed out): today's order.
        assertEquals(4L, playsWithSets(emptySet(), ootU0, ootU2, ootJ))
        // A set list without any of these copies: today's order.
        assertEquals(4L, playsWithSets(setOf("f".repeat(32)), ootU0, ootU2, ootJ))
    }

    @Test fun savesStillWinOverAchievements() {
        // The copy with saves (step 2) stays ahead of the one with a set.
        assertEquals(3L, playsWithSets(setOf(ootJ.md5), ootU0, ootU2, ootJ, last = mapOf(3L to 2)))
    }

    @Test fun aPlayedCopyStillWinsOverAchievements() {
        val played = g(3, "Legend of Zelda, The - Ocarina of Time (USA)", 'E', "CZLE", rev = 0, last = 1000L)
        assertEquals(3L, playsWithSets(setOf(ootJ.md5), played, ootU2, ootJ))
    }

    @Test fun sortOrders() {
        val a = g(1, "banjo", last = 10, secs = 50, added = 3)
        val b = g(2, "Aero Gauge", last = null, secs = 500, added = 1, fav = true)
        val c = g(3, "Conker", last = 20, secs = 5, added = 2)
        val l = listOf(a, b, c)
        assertEquals(listOf(2L, 1L, 3L), ids(LibraryArrange.sort(l, SortBy.Name, false)))
        assertEquals(listOf(3L, 1L, 2L), ids(LibraryArrange.sort(l, SortBy.RecentlyPlayed, false)))
        assertEquals(listOf(2L, 1L, 3L), ids(LibraryArrange.sort(l, SortBy.MostPlayed, false)))
        assertEquals(listOf(1L, 3L, 2L), ids(LibraryArrange.sort(l, SortBy.RecentlyAdded, false)))
        assertEquals(listOf(2L, 3L, 1L), ids(LibraryArrange.sort(l, SortBy.RecentlyPlayed, true)))
    }

    @Test fun shortNamesDropTheTags() {
        assertEquals("Conker's Bad Fur Day", LibraryArrange.shortTitle("Conker's Bad Fur Day (Europe)"))
        assertEquals("Sin and Punishment", LibraryArrange.shortTitle("Sin and Punishment [T+Eng] (Japan)"))
        assertEquals("Super Mario 64", LibraryArrange.shortTitle("Super Mario 64"))
        assertEquals("(Homebrew)", LibraryArrange.shortTitle("(Homebrew)"))
    }

    @Test fun coverSizeColumnsNeverUnderTwo() {
        assertEquals(5, LibraryArrange.columns(4, CoverSize.Small))
        assertEquals(4, LibraryArrange.columns(4, CoverSize.Medium))
        assertEquals(3, LibraryArrange.columns(4, CoverSize.Large))
        assertEquals(2, LibraryArrange.columns(2, CoverSize.Large))
    }

    @Test fun lookForNewGames() {
        assertTrue(LibraryArrange.lookNow(LookFor.Start, 100, 100))
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, 99, 100))
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, null, 100))
        assertFalse(LibraryArrange.lookNow(LookFor.Daily, 100, 100))
        assertFalse(LibraryArrange.lookNow(LookFor.Asked, null, 100))
    }

    @Test fun tidyGoodNamesOnlyWhenEnabled() {
        val raw = "Super_Mario_64_(U)_[!]"
        val game = g(1, raw)
        assertEquals(raw, LibraryArrange.title(game, NameStyle.Full))
        assertEquals(raw, LibraryArrange.title(game, NameStyle.Short))
        assertEquals("Super Mario 64 (USA)", LibraryArrange.title(game, NameStyle.Full, tidy = true))
        assertEquals("Super Mario 64", LibraryArrange.title(game, NameStyle.Short, tidy = true))
        assertEquals(raw, game.title)
    }

    @Test fun tidyRegionsPreserveOtherTagsAndLiteralText() {
        assertEquals("The Game (Japan) [hack]", LibraryArrange.tidyTitle("Game,_The_(J)_[!]_[hack]"))
        assertEquals("Demo (Europe)", LibraryArrange.tidyTitle("Demo_(E)"))
        assertEquals("Demo (U)topia [!]wow", LibraryArrange.tidyTitle("Demo_(U)topia_[!]wow"))
        assertEquals("___", LibraryArrange.tidyTitle("___"))
    }

    @Test fun tidyNamesPutTheArticleInFront() {
        assertEquals("The Legend of Zelda - Ocarina of Time (USA) (Rev 2)", LibraryArrange.tidyTitle(ootU2.title))
        assertEquals("The Legend of Zelda - Ocarina of Time", LibraryArrange.title(ootU0, NameStyle.Short, tidy = true))
        assertEquals("Legend of Zelda, The - Ocarina of Time", LibraryArrange.title(ootU0, NameStyle.Short))
        assertEquals("The New Tetris (USA)", LibraryArrange.tidyTitle("New Tetris, The (USA)"))
        assertEquals("The World Is Not Enough", LibraryArrange.tidyTitle("World Is Not Enough, The"))
        assertEquals("Bomberman 64 - The Second Attack! (USA)", LibraryArrange.tidyTitle("Bomberman 64 - The Second Attack! (USA)"))
        assertEquals("Conker's Bad Fur Day (Europe)", LibraryArrange.tidyTitle(conkerE.title))
        // Only the name before the tags: a tag with a comma stays as it is.
        assertEquals("Wipeout 64 (USA, Europe)", LibraryArrange.tidyTitle("Wipeout 64 (USA, Europe)"))
        assertEquals("A Bug's Life [hack]", LibraryArrange.tidyTitle("Bug's Life, A [hack]"))
    }

    @Test fun skipOnlyWholeLeadingArticlesForOrdering() {
        for (prefix in listOf("The ", "A ", "an  ", "  THE ")) {
            val name = prefix + "Legend"
            assertEquals("Legend", LibraryArrange.sortName(name))
            assertEquals(name, LibraryArrange.title(g(1, name), NameStyle.Full))
        }
        for (name in listOf("A", "An", "The", "Theatre", "A-Team", "Animal", "Legend, The"))
            assertEquals(name, LibraryArrange.sortName(name))
    }

    // ---- Finished and Rename (mockup 2026-12-26) ----

    @Test fun finishedAndTheNewNameAreTheGamesNotOneCopys() {
        val named = all.map { if (it.id == 3L) it.copy(ownName = "Ocarina (mine)", finishedAt = 5) else it }
        val shown = LibraryArrange.arrange(named, every, true, listed).shown
        // The tile plays Rev 2, and shows what was set while it stood for another copy.
        val tile = shown.first { it.id == 4L }
        assertEquals("Ocarina (mine)", tile.shown); assertEquals(5L, tile.finishedAt)
        assertEquals("Legend of Zelda, The - Ocarina of Time (USA) (Rev 2)", tile.title)
        // The hack has the original's code but is a game of its own.
        assertNull(shown.first { it.id == 7L }.ownName)
        assertEquals(setOf(3L, 4L, 5L, 6L), LibraryArrange.copiesOf(ootJ, all, listed).map { it.id }.toSet())
        assertEquals(listOf(hack), LibraryArrange.copiesOf(hack, all, listed))
    }

    @Test fun aNewNameIsShownAsTypedAndMovesTheGameInTheAlphabet() {
        val named = listOf(conkerU, ootU0.copy(ownName = "A Bear, The (hard)"), disk)
        OwnNames.set(named)
        try {
            assertEquals(listOf(3L, 1L, 8L), ids(LibraryArrange.sort(named, SortBy.Name, false)))
            for (style in NameStyle.entries) for (tidy in listOf(true, false))
                assertEquals("A Bear, The (hard)", LibraryArrange.title(named[1], style, tidy))
            // As text alone, where a page has only that.
            assertEquals("A Bear, The (hard)", LibraryArrange.shortTitle(LibraryArrange.tidyTitle("A Bear, The (hard)")))
            assertEquals("Conker's Bad Fur Day", LibraryArrange.shortTitle(conkerU.title))
            assertEquals("A Bear, The (hard)", LibraryArrange.untagged("A Bear, The (hard)")); assertEquals("Conker's Bad Fur Day", LibraryArrange.untagged(conkerU.title))
        } finally { OwnNames.set(emptyList()) }
    }

    @Test fun typedNamesAreCleaned() {
        assertEquals("Bear and Bird", OwnNames.clean("  Bear   and\tBird "))
        assertNull(OwnNames.clean("   ")); assertNull(OwnNames.clean(null))
        assertEquals(OwnNames.MAX, OwnNames.clean("x".repeat(300))!!.length)
    }

    @Test fun focusGoesToTheNearestGameLeft() {
        val before = listOf("a", "b", "c", "d", "e")
        fun near(gone: String, now: List<String>) = LibraryArrange.nearestLeft(before, now, gone)
        assertEquals(1, near("b", listOf("a", "c", "d", "e")))           // the one after it takes its place
        assertEquals(3, near("e", listOf("a", "b", "c", "d")))           // the last one: the one before
        assertEquals(1, near("b", listOf("a", "e")))                     // several went with it
        assertEquals(0, near("d", listOf("c")))
        assertEquals(0, near("b", listOf("c", "a", "d", "e")))           // sorted again in the same change
        assertEquals(1, near("a", listOf("new", "b", "c")))              // new ones don't count, only where the old one is now
        assertEquals(-1, near("a", emptyList()))
        assertEquals(-1, near("x", listOf("a")))
    }
}
