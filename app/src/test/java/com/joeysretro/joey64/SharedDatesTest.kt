package com.joeysretro.joey64

import com.joeysretro.joey64.achievements.RaLists
import com.joeysretro.joey64.launcher.screens.lastSentDetail
import org.junit.Assert.*
import org.junit.Test

class SharedDatesTest {
    private val now = 1770000000000L

    @Test fun leaderboardEntryWithoutTimeKeepsItsLabel() {
        for (seconds in listOf(0L, -1L, Long.MAX_VALUE)) {
            assertEquals("Your entry", RaLists.entryDetail(TestWords, seconds, now, best = false))
            assertEquals("Hardcore", RaLists.entryDetail(TestWords, seconds, now, best = true))
        }
    }

    @Test fun timedEntriesStillShowTheDate() {
        assertTrue(RaLists.entryDetail(TestWords, now / 1000, now, false).startsWith("You · Today "))
        assertTrue(RaLists.entryDetail(TestWords, now / 1000, now, true).startsWith("Hardcore · Today "))
    }

    @Test fun noTimestampUsesOnlyTheKnownReportDay() {
        for (at in listOf(0L, -1L)) {
            assertEquals("Nothing sent yet", lastSentDetail(TestWords, at, null, now))
            assertEquals("Last sent yesterday", lastSentDetail(TestWords, at, "yesterday", now))
        }
        assertTrue(lastSentDetail(TestWords, now, "yesterday", now).startsWith("Last sent today"))
    }
}
