package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.launcher.library.ImportText
import com.joeysretro.joey64.launcher.storage.DataKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class ImportTextTest {
    private val zone = ZoneId.of("UTC")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test fun counts() {
        assertEquals("104 saves and 119 save states", ImportText.counts(TestWords, 104, 119))
        assertEquals("1 save and 1 save state", ImportText.counts(TestWords, 1, 1))
        assertEquals("3 save states", ImportText.counts(TestWords, 0, 3))
        assertEquals("1 save", ImportText.counts(TestWords, 1, 0))
        assertEquals("", ImportText.counts(TestWords, 0, 0))
    }

    @Test fun gameOfStripsRetroArchEndings() {
        assertEquals("Super Mario 64 (USA)", ImportText.gameOf("Super Mario 64 (USA).srm"))
        assertEquals("Paper Mario (USA)", ImportText.gameOf("Paper Mario (USA).state"))
        assertEquals("Paper Mario (USA)", ImportText.gameOf("Paper Mario (USA).state3"))
        assertEquals("Paper Mario (USA)", ImportText.gameOf("Paper Mario (USA).state.auto"))
        // A dot in the name stays.
        assertEquals("F-Zero X Climax v1.1", ImportText.gameOf("F-Zero X Climax v1.1.srm"))
    }

    @Test fun clashTitles() {
        assertEquals("Super Mario 64 (USA) already has a save in Joey64", ImportText.clashTitle(TestWords, DataKind.Saves, "Super Mario 64 (USA).srm"))
        assertEquals("Ocarina of Time already has a save state in slot 3", ImportText.clashTitle(TestWords, DataKind.States, "Ocarina of Time.state3"))
        assertEquals("Ocarina of Time already has a save state in slot 0", ImportText.clashTitle(TestWords, DataKind.States, "Ocarina of Time.state"))
        assertEquals("Ocarina of Time already has an auto save state in Joey64", ImportText.clashTitle(TestWords, DataKind.States, "Ocarina of Time.state.auto"))
    }

    @Test fun clashQuestion() {
        assertEquals("Which save do you want to keep? 1 of 3 clashes.", ImportText.clashQuestion(TestWords, DataKind.Saves, 1, 3))
        assertEquals("Which save state do you want to keep?", ImportText.clashQuestion(TestWords, DataKind.States, 1, 1))
    }

    @Test fun dates() {
        val now = at(2026, 11, 6, 15, 0)
        assertEquals("Today, 14:02 · newer", ImportText.date(TestWords, at(2026, 11, 6, 14, 2), now, zone, true, true, Locale.UK))
        assertEquals("2 Nov, 21:40", ImportText.date(TestWords, at(2026, 11, 2, 21, 40), now, zone, true, false, Locale.UK))
        assertEquals("2 Nov 2025", ImportText.date(TestWords, at(2025, 11, 2, 21, 40), now, zone, true, false, Locale.UK))
        assertEquals("Today, 2:02 PM", ImportText.date(TestWords, at(2026, 11, 6, 14, 2), now, zone, false, false, Locale.US))
    }

    /** The import-again card (approved fzagain mockup 2026-11-30). */
    @Test fun fzAgainCard() {
        val zone = java.time.ZoneId.of("America/Denver")
        val nov28 = java.time.ZonedDateTime.of(2026, 11, 28, 23, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("Nov\u00A028", ImportText.day(nov28, zone, java.util.Locale.US))   // never wraps between month and day
        assertEquals("Already in Joey64: 1 save and 3 save states from your last import", ImportText.alreadyIn(TestWords, 1, 3))
        assertEquals("Joey64 now also copies the in-game saves and save state slots M64Plus FZ keeps loose in its GameData folder. " +
            "Your import on Nov 28 may have missed them. Pick FZ's folder again to copy them.", ImportText.fzAgain(TestWords, "Nov 28"))
    }

    @Test fun playedAndKept() {
        assertEquals("under 1 min played", ImportText.played(TestWords, 40))
        assertEquals("2 min played", ImportText.played(TestWords, 150))
        assertEquals("1 h played", ImportText.played(TestWords, 3600))
        assertEquals("3 h 20 min played", ImportText.played(TestWords, 12_000))
        assertEquals("Kept Joey64's own for Banjo-Kazooie (USA) (save state), Conker's Bad Fur Day (Europe) (save, save state)",
            ImportText.keptFor(TestWords, listOf("Conker's Bad Fur Day (Europe)" to DataKind.Saves, "Banjo-Kazooie (USA)" to DataKind.States,
                "Conker's Bad Fur Day (Europe)" to DataKind.States)))
        assertEquals("Kept Joey64's own for Yoshi's Story (USA) (2 save states)",
            ImportText.keptFor(TestWords, listOf("Yoshi's Story (USA)" to DataKind.States, "Yoshi's Story (USA)" to DataKind.States)))
    }
}
