package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.data.GameCollection
import com.joeysretro.joey64.launcher.data.LibraryGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LibraryViewsTest {
    private val mk = LibraryGame(1, "Mario Kart 64", "a".repeat(32), crc32 = "3E5055B6", played = true, favourite = true)
    private val snap = LibraryGame(2, "Pokémon Snap", "b".repeat(32), crc32 = "CFE2CB31")
    private val hack = LibraryGame(3, "Mario Kart 64: Amped Up", "c".repeat(32), crc32 = "00000000")
    private val games = listOf(mk, snap, hack)
    private val facts = LibraryFacts(
        players = mapOf("3E5055B6" to 4, "CFE2CB31" to 1),
        listed = setOf(mk.md5, snap.md5),
        members = mapOf(7L to setOf(2L, 3L)),
        withSets = setOf("a".repeat(32), "b".repeat(32)),
    )

    private fun ids(v: LibraryView) = LibraryViews.show(games, v, facts).map { it.id }

    @Test fun eachViewShowsItsGames() {
        assertEquals(listOf(1L, 2L, 3L), ids(LibraryView.All))
        assertEquals(listOf(1L), ids(LibraryView.Favourites))
        assertEquals(listOf(2L, 3L), ids(LibraryView.Collection(7, "Party games")))
        assertEquals(emptyList<Long>(), ids(LibraryView.Collection(8, "Empty")))
        assertEquals(listOf(1L), ids(LibraryView.Filter(AutoFilter.FourPlayers)))
        assertEquals(listOf(3L), ids(LibraryView.Filter(AutoFilter.Hacks)))
        assertEquals(listOf(2L, 3L), ids(LibraryView.Filter(AutoFilter.NeverPlayed)))
        assertEquals(listOf(1L, 2L), ids(LibraryView.Filter(AutoFilter.HasAchievements)))
    }

    private fun name(v: LibraryView): String = when (v) {
        LibraryView.All -> com.joeysretro.joey64.TestWords.get(com.joeysretro.joey64.R.string.library_view_all)
        LibraryView.Favourites -> com.joeysretro.joey64.TestWords.get(com.joeysretro.joey64.R.string.library_view_favourites)
        LibraryView.Hidden -> com.joeysretro.joey64.TestWords.get(com.joeysretro.joey64.R.string.library_view_hidden)
        is LibraryView.Collection -> v.name
        is LibraryView.Filter -> com.joeysretro.joey64.TestWords.get(v.filter.label)
    }

    @Test fun countsListFavouritesThenCollectionsThenFilters() {
        val counts = LibraryViews.counts(games, listOf(GameCollection(7, "Party games")), facts)
        assertEquals(listOf("All games", "Favourites", "Party games", "4 players", "Hacks and translations", "Never played", "Has achievements",
            "Has widescreen", "Has 60 fps", "Finished", "Not finished"), counts.keys.map { name(it) })
        assertEquals(listOf(3, 1, 2, 1, 1, 2, 2, 0, 0, 0, 3), counts.values.toList())
    }

    @Test fun searchMatchesEveryWordAnyCaseWithoutAccents() {
        assertEquals(listOf(2L), LibraryViews.search(games, "pokemon").map { it.id })
        assertEquals(listOf(1L, 3L), LibraryViews.search(games, "KART").map { it.id })
        assertEquals(listOf(3L), LibraryViews.search(games, "mario amped").map { it.id })
        assertEquals(emptyList<Long>(), LibraryViews.search(games, "   "))
    }

    @Test fun searchIgnoresPunctuationAndSpacesInsideAWord() {
        val titles = listOf("Conker's Bad Fur Day (USA)", "Legend of Zelda, The - Majora's Mask (USA)", "F-Zero X (USA)",
            "Star Fox 64 (USA)", "Dr. Mario 64 (USA)", "Banjo-Kazooie (USA)", "Mario Kart 64 (USA)")
        val list = titles.mapIndexed { i, t -> LibraryGame(i + 10L, t, i.toString().repeat(32)) }
        fun find(q: String) = LibraryViews.search(list, q).map { it.title }
        assertEquals(listOf(titles[0]), find("conkers"))
        assertEquals(listOf(titles[0]), find("Conker’s bad"))
        assertEquals(listOf(titles[1]), find("majoras mask"))
        assertEquals(listOf(titles[1]), find("zelda: majora's"))
        assertEquals(listOf(titles[2]), find("fzero"))
        assertEquals(listOf(titles[2]), find("f-zero"))
        assertEquals(listOf(titles[3]), find("starfox"))
        assertEquals(listOf(titles[4]), find("dr mario"))
        assertEquals(listOf(titles[5]), find("banjo kazooie"))
        assertEquals(listOf(titles[5]), find("banjokazooie"))
        assertEquals(listOf(titles[4], titles[6]), find("mario 64"))
        assertEquals(emptyList<String>(), find("- . '"))
    }

    @Test fun playerTableParsesTheShippedAsset() {
        val table = LibraryViews.parsePlayers(File("src/main/assets/n64-players.tsv").readText())
        // Mario Kart 64 (USA) and GoldenEye 007 (USA) take four, Super Mario 64 (USA) one (CRCs as the Thor's library has them).
        assertEquals(4, table["434389C1"])
        assertEquals(4, table["B6330846"])
        assertEquals(1, table["3CE60709"])
        // By game code: Super Smash Bros. (NAL) four, Super Mario 64 (NSM) one.
        assertEquals(4, table["@NAL"])
        assertEquals(1, table["@NSM"])
    }

    @Test fun aHackFallsBackToItsGameCode() {
        val facts = LibraryFacts(players = mapOf("434389C1" to 4, "@NAL" to 4, "@NSM" to 1), listed = emptySet(), members = emptyMap())
        val remix = LibraryGame(9, "Smash Remix", "d".repeat(32), crc32 = "12345678", headerId = "NALE")
        val starRoad = LibraryGame(10, "Super Mario Star Road", "e".repeat(32), crc32 = "87654321", headerId = "NSME")
        val unknown = LibraryGame(11, "Homebrew", "f".repeat(32), crc32 = "11111111", headerId = null)
        assertEquals(4, LibraryViews.playersOf(remix, facts))
        assertEquals(1, LibraryViews.playersOf(starRoad, facts))
        assertEquals(null, LibraryViews.playersOf(unknown, facts))
        assertEquals(listOf(9L), LibraryViews.show(listOf(remix, starRoad, unknown), LibraryView.Filter(AutoFilter.FourPlayers), facts).map { it.id })
    }

    @Test fun widescreenAnd60FpsFromTheIndexAndOwnModes() {
        // Queue 5aa: the index's extras under either key ("CRC1-CRC2-CC" or "CRC1-CRC2"), or a 16:9 mode of its own.
        val facts = LibraryFacts(players = emptyMap(), listed = emptySet(), members = emptyMap(), extras = mapOf(
            "3E5055B6-2E92DA52-45" to setOf("widescreen", "60fps"), // Mario Kart 64 (USA)
            "AAAAAAAA-BBBBBBBB" to setOf("widescreen"),            // a list with no country
        ))
        val mk = LibraryGame(1, "Mario Kart 64", "a".repeat(32), headerKey = "3E5055B6-2E92DA52-45", headerId = "NKTE")
        val noCountry = LibraryGame(2, "Some game", "b".repeat(32), headerKey = "AAAAAAAA-BBBBBBBB-50")
        val pd = LibraryGame(3, "Perfect Dark", "c".repeat(32), headerKey = "11111111-22222222-45", headerId = "NPDE")
        val none = LibraryGame(4, "Snap", "d".repeat(32), headerKey = "CFE2CB31-00000000-45", headerId = "NPFE")
        val unread = LibraryGame(5, "Not read yet", "e".repeat(32))
        val all = listOf(mk, noCountry, pd, none, unread)
        assertEquals(listOf(1L, 2L, 3L), LibraryViews.show(all, LibraryView.Filter(AutoFilter.HasWidescreen), facts).map { it.id })
        assertEquals(listOf(1L), LibraryViews.show(all, LibraryView.Filter(AutoFilter.HasFps), facts).map { it.id })
        assertEquals(emptySet<String>(), LibraryViews.extrasOf(unread, facts))
    }

    @Test fun viewKeysReadBack() {
        val views = listOf(LibraryView.All, LibraryView.Favourites, LibraryView.Collection(7, "Party: 4 players")) +
            AutoFilter.entries.map { LibraryView.Filter(it) }
        for (v in views) assertEquals(v, LibraryViews.fromKey(LibraryViews.key(v)))
        assertEquals(LibraryView.All, LibraryViews.fromKey(null))
        assertEquals(LibraryView.All, LibraryViews.fromKey("filter:Gone"))
        assertEquals(LibraryView.All, LibraryViews.fromKey("collection:x:Party"))
    }

    @Test fun finishedGamesAreAViewAndLeaveTheOther() {
        val games = listOf(LibraryGame(1, "Banjo-Kazooie (USA)", "a", finishedAt = 9, ownName = "Bear and Bird"), LibraryGame(2, "Paper Mario (USA)", "b"))
        val none = LibraryFacts(emptyMap(), emptySet(), emptyMap())
        assertEquals(listOf(1L), LibraryViews.show(games, LibraryView.Filter(AutoFilter.Finished), none).map { it.id })
        assertEquals(listOf(2L), LibraryViews.show(games, LibraryView.Filter(AutoFilter.NotFinished), none).map { it.id })
        // Search finds a renamed game by either name.
        for (q in listOf("bear", "bear and", "kazooie")) assertEquals(q, listOf(1L), LibraryViews.search(games, q).map { it.id })
        assertTrue(LibraryViews.search(games, "zelda").isEmpty())
    }
}
