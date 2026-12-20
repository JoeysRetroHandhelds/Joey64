package com.joeysretro.joey64.launcher.ingame

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SlotDatesTest {
    private val zone = TimeZone.getTimeZone("America/Toronto")

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        Calendar.getInstance(zone).apply { clear(); set(y, m - 1, d, h, min) }.timeInMillis

    private val now = at(2026, 11, 6, 21, 41)

    @Test fun today() = assertEquals("Today 9:12 pm", SlotDates.label(TestWords, at(2026, 11, 6, 21, 12), now, zone))
    @Test fun morning() = assertEquals("Today 8:05 am", SlotDates.label(TestWords, at(2026, 11, 6, 8, 5), now, zone))
    @Test fun yesterday() = assertEquals("Yesterday", SlotDates.label(TestWords, at(2026, 11, 5, 23, 59), now, zone))
    @Test fun thisYear() = assertEquals("Oct 30", SlotDates.label(TestWords, at(2026, 10, 30, 12, 0), now, zone))
    @Test fun lastYear() = assertEquals("Oct 30, 2025", SlotDates.label(TestWords, at(2025, 10, 30, 12, 0), now, zone))
    @Test fun withTimeToday() = assertEquals("Today, 9:12 pm", SlotDates.withTime(TestWords, at(2026, 11, 6, 21, 12), now, zone))
    @Test fun withTimeYesterday() = assertEquals("Yesterday, 8:40 pm", SlotDates.withTime(TestWords, at(2026, 11, 5, 20, 40), now, zone))
    @Test fun withTimeThisYear() = assertEquals("Nov 2, 7:05 pm", SlotDates.withTime(TestWords, at(2026, 11, 2, 19, 5), now, zone))
    @Test fun withTimeLastYear() = assertEquals("Oct 30, 2025, 12:00 pm", SlotDates.withTime(TestWords, at(2025, 10, 30, 12, 0), now, zone))
    @Test fun newYearsDay() = assertEquals("Yesterday", SlotDates.label(TestWords, at(2025, 12, 31, 10, 0), at(2027 - 1, 1, 1, 9, 0), zone))

    /** The day kinds the words are picked by (withTime's "Today, " came from comparing the shown "Today "). */
    @Test fun dayKinds() {
        assertEquals(SlotDates.Day.Today, SlotDates.day(at(2026, 11, 6, 0, 1), now, zone))
        assertEquals(SlotDates.Day.Yesterday, SlotDates.day(at(2026, 11, 5, 23, 59), now, zone))
        assertEquals(SlotDates.Day.ThisYear, SlotDates.day(at(2026, 1, 1, 0, 0), now, zone))
        assertEquals(SlotDates.Day.Earlier, SlotDates.day(at(2025, 12, 31, 23, 59), now, zone))
    }

    /** Midnight is today's. */
    @Test fun withTimeTodayMidnight() = assertEquals("Today, 12:00 am", SlotDates.withTime(TestWords, at(2026, 11, 6, 0, 0), now, zone))

    /** withTime picks by the day, not by the shown word: with other words for Today it still writes today's form. */
    @Test fun withTimeFollowsTheDayNotTheWord() {
        val other = object : com.joeysretro.joey64.launcher.text.Words {
            override fun get(id: Int, vararg args: Any): String = when (id) {
                com.joeysretro.joey64.R.string.slot_date_today -> "Heute " + args[0]
                com.joeysretro.joey64.R.string.slot_date_today_with_time -> "Heute um " + args[0]
                else -> TestWords.get(id, *args)
            }
            override fun plural(id: Int, count: Int, vararg args: Any) = TestWords.plural(id, count, *args)
        }
        assertEquals("Heute 9:12 pm", SlotDates.label(other, at(2026, 11, 6, 21, 12), now, zone))
        assertEquals("Heute um 9:12 pm", SlotDates.withTime(other, at(2026, 11, 6, 21, 12), now, zone))
    }

    @Test fun missingFileTimeIsNotAnEpochDate() {
        for (missing in listOf(0L, -1L)) {
            assertEquals("—", SlotDates.label(TestWords, missing, now, zone))
            assertEquals("—", SlotDates.withTime(TestWords, missing, now, zone))
        }
    }
}
