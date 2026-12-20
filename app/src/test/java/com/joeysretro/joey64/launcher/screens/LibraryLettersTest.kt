package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.assertEquals
import com.joeysretro.joey64.launcher.library.SortBy
import org.junit.Test

class LibraryLettersTest {
    @Test fun lettersOfTitles() {
        assertEquals('S', LibraryLetters.of("Super Mario 64"))
        assertEquals('S', LibraryLetters.of("  super smash"))
        assertEquals('E', LibraryLetters.of("Éxcitebike 64"))
        assertEquals('#', LibraryLetters.of("1080° Snowboarding"))
        assertEquals('#', LibraryLetters.of("[Hack] Star Road"))
        assertEquals('#', LibraryLetters.of(""))
    }

    private fun game(i: Int, t: String, fav: Boolean = false, played: Long? = null, secs: Long = 0, added: Long = 0) =
        com.joeysretro.joey64.launcher.data.LibraryGame(i.toLong(), t, i.toString().padStart(32, '0'), favourite = fav,
            lastPlayedAt = played, playSeconds = secs, addedAt = added)
    private val utc = java.time.ZoneId.of("UTC")
    private fun at(y: Int, m: Int) = java.time.LocalDate.of(y, m, 10).atStartOfDay(utc).toInstant().toEpochMilli()

    @Test fun nameRailLitAndStep() {
        val list = listOf(game(0, "1080"), game(1, "Banjo"), game(2, "Blast Corps"), game(3, "F-Zero X"), game(4, "Zool"))
        val p = LibraryLetters.plan(list, SortBy.Name, false)
        assertEquals(27, p.entries.size)
        assertEquals(listOf("#", "B", "F", "Z"), p.entries.filter { it.present }.map { it.label })
        assertEquals("B", p.entries[p.litAt(2)].label)
        val b = p.entries.indexOfFirst { it.label == "B" }
        assertEquals("F", p.entries[p.step(b, 1)].label)                         // C, D, E skipped
        assertEquals("#", p.entries[p.step(b, -1)].label)
        assertEquals(p.entries.indexOfFirst { it.label == "Z" }, p.step(p.entries.indexOfFirst { it.label == "Z" }, 1))   // the end: stays
        assertEquals(com.joeysretro.joey64.R.string.hint_letter, p.hint)
        // L2 / R2: from Blast Corps (index 2) forward to F, back to B's first game, and from Banjo back to #.
        assertEquals("F", p.entries[p.jumpFrom(2, 1)].label)
        assertEquals("B", p.entries[p.jumpFrom(2, -1)].label)
        assertEquals("#", p.entries[p.jumpFrom(1, -1)].label)
        assertEquals(-1, p.jumpFrom(4, 1))
        assertEquals(-1, p.jumpFrom(0, -1))
    }

    /** Recently played: a clock for the played part, then # to Z for the never-played rest (libletall). */
    @Test fun recentlyPlayedClockThenLetters() {
        val list = listOf(game(0, "Zool", played = 5), game(1, "Banjo", played = 3), game(2, "Aero Gauge"), game(3, "Body Harvest"))
        val p = LibraryLetters.plan(list, SortBy.RecentlyPlayed, false)
        assertEquals(RailIcon.Clock, p.entries[0].icon)
        assertEquals(0, p.entries[0].start)
        assertEquals(true, p.entries[0].lineAfter)
        assertEquals(2, p.entries.first { it.label == "A" }.start)
        assertEquals(3, p.entries.first { it.label == "B" }.start)              // Banjo is in the played part: not B's
        assertEquals(-1, p.entries.first { it.label == "Z" }.start)
        assertEquals(0, p.litAt(1))                                              // a played game lights the clock
        assertEquals("A", p.entries[p.litAt(2)].label)
    }

    @Test fun mostPlayedHourglass() {
        val list = listOf(game(0, "Zool", secs = 90), game(1, "Aero Gauge"))
        val p = LibraryLetters.plan(list, SortBy.MostPlayed, false)
        assertEquals(RailIcon.Hourglass, p.entries[0].icon)
        assertEquals(1, p.entries.first { it.label == "A" }.start)
        // Nothing played: no hourglass.
        assertEquals(null, LibraryLetters.plan(listOf(game(0, "Aero")), SortBy.MostPlayed, false).entries[0].icon)
    }

    /** Recently added: the months there are, then older games by year, top-aligned; the big tile has the month's year. */
    @Test fun recentlyAddedMonthsThenYears() {
        val list = listOf(game(0, "A", added = at(2026, 11)), game(1, "B", added = at(2026, 11)), game(2, "C", added = at(2026, 8)),
            game(3, "D", added = at(2026, 1)), game(4, "E", added = at(2025, 9)), game(5, "F", added = at(2025, 3)), game(6, "G", added = at(2024, 6)))
        val p = LibraryLetters.plan(list, SortBy.RecentlyAdded, false, now = at(2026, 12), zone = utc)
        assertEquals(true, p.months)
        assertEquals(com.joeysretro.joey64.R.string.hint_month, p.hint)
        if (java.util.Locale.getDefault().language == "en") assertEquals(listOf("Nov", "Aug", "Jan"), p.entries.take(3).map { it.label })
        assertEquals(listOf("2025", "2024"), p.entries.drop(3).map { it.label })
        assertEquals(listOf(0, 2, 3, 4, 6), p.entries.map { it.start })    // Jan 2026 is within 12 months; Sep 2025 starts 2025
        assertEquals("2026", p.entries[0].sub)
        assertEquals(null, p.entries[3].sub)
        assertEquals(1, p.litAt(2))
    }

    /** Favourites first: a star before the sort's own rail, lit while a favourite is the top row's (libletall). */
    @Test fun favouritesFirstStar() {
        val list = listOf(game(0, "Zool", fav = true), game(1, "Mario", fav = true, played = 9), game(2, "Banjo", played = 4), game(3, "Aero"))
        val p = LibraryLetters.plan(list, SortBy.RecentlyPlayed, true)
        assertEquals(listOf(RailIcon.Star, RailIcon.Clock), p.entries.take(2).map { it.icon })
        assertEquals(listOf(0, 2), p.entries.take(2).map { it.start })
        assertEquals(3, p.entries.first { it.label == "A" }.start)
        assertEquals(-1, p.entries.first { it.label == "Z" }.start)              // Zool is a favourite: not in the letters
        assertEquals(0, p.litAt(1))
        assertEquals(1, p.litAt(2))
        // Only favourites (or none): no star.
        assertEquals(null, LibraryLetters.plan(list.take(2), SortBy.Name, true).entries[0].icon)
    }

    /** Name sort puts an accented title where its rail letter is (release audit 0.2.13, S5: Éxcitebike sorted after Z). */
    @Test fun nameSortMatchesTheRail() {
        val titles = listOf("Zool", "Éxcitebike 64", "F-Zero X", "excitebike", "Banjo", "1080")
        val games = titles.mapIndexed { i, t -> com.joeysretro.joey64.launcher.data.LibraryGame(i.toLong(), t, i.toString().padStart(32, '0')) }
        val sorted = com.joeysretro.joey64.launcher.library.LibraryArrange.sort(games, com.joeysretro.joey64.launcher.library.SortBy.Name, false)
        assertEquals(listOf("1080", "Banjo", "excitebike", "Éxcitebike 64", "F-Zero X", "Zool"), sorted.map { it.title })
        val letters = sorted.map { LibraryLetters.LETTERS.indexOf(LibraryLetters.of(it.title)) }
        assertEquals(letters.sorted(), letters)
    }

    @Test fun firstIndexFindsTheFirstGame() {
        val titles = listOf("1080", "Banjo", "Blast Corps", "F-Zero X")
        assertEquals(1, LibraryLetters.firstIndex(titles, 'B'))
        assertEquals(0, LibraryLetters.firstIndex(titles, '#'))
        assertEquals(-1, LibraryLetters.firstIndex(titles, 'Q'))
    }

    @Test fun sameMonthPrefixDoesNotHideAJumpTarget() {
        val list = listOf(game(0, "Fav", fav = true, added = at(2026, 6)),
            game(1, "July", added = at(2026, 7)), game(2, "June", added = at(2026, 6)),
            game(3, "Also June", added = at(2026, 6)), game(4, "Older", added = at(2025, 1)))
        val p = LibraryLetters.plan(list, SortBy.RecentlyAdded, true, at(2026, 11), utc, java.util.Locale.FRANCE)
        assertEquals(listOf(0, 1, 2, 4), p.entries.map { it.start })
        org.junit.Assert.assertTrue(p.entries[1].label != p.entries[2].label)
        assertEquals(2, p.jumpFrom(1, 1))
        assertEquals(1, p.jumpFrom(2, -1))
        assertEquals(2, p.litAt(3))
    }

    @Test fun allMonthsKeepDistinctJumpTargetsAcrossLocales() {
        val list = (12 downTo 1).map { game(it, "Game", added = at(2026, it)) }
        for (locale in listOf(java.util.Locale.FRANCE, java.util.Locale.US, java.util.Locale.CHINA,
            java.util.Locale.TAIWAN, java.util.Locale.forLanguageTag("pl"))) {
            val p = LibraryLetters.plan(list, SortBy.RecentlyAdded, false, at(2026, 12), utc, locale)
            assertEquals(list.indices.toList(), p.entries.map { it.start })
            assertEquals(12, p.entries.map { it.label }.distinct().size)
            if (locale == java.util.Locale.US) assertEquals("Dec", p.entries.first().label)
        }
    }

    @Test fun railUsesSameArticleAndAccentRulesAsSortedTitles() {
        val names = listOf("The 1080", "A Bug's Life", "The Éxcitebike 64", "The Legend of Zelda", "An Owl", "Theatre")
        val games = names.reversed().mapIndexed { i, name -> game(i, name) }
        val sorted = com.joeysretro.joey64.launcher.library.LibraryArrange.sort(games, SortBy.Name, false)
        val rail = LibraryLetters.plan(sorted, SortBy.Name, false)
        val labels = listOf("#", "B", "E", "L", "O", "T")
        assertEquals(labels, rail.entries.filter { it.present }.map { it.label })
        assertEquals(names, sorted.map { it.title })
        labels.forEachIndexed { i, label ->
            assertEquals(i, rail.entries.single { it.label == label }.start)
            assertEquals(label, rail.entries[rail.litAt(i)].label)
        }
    }
}
