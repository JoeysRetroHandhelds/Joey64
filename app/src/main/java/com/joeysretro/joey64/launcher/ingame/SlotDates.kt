package com.joeysretro.joey64.launcher.ingame

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * When a state slot was saved, as the slot picker writes it: "Today 9:12 pm", "Yesterday",
 * "Oct 30", and the year added once it isn't this year's ("Oct 30, 2025"). The words come from [Words]
 * (slot_date_*); the month names and am / pm from [locale] (US English, as before).
 */
object SlotDates {
    /** Which day [savedAt] was, against [now]: what the words are picked by (never the words themselves). */
    enum class Day { Today, Yesterday, ThisYear, Earlier }

    fun day(savedAt: Long, now: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.US): Day {
        fun cal(t: Long) = Calendar.getInstance(zone, locale).apply { timeInMillis = t }
        val then = cal(savedAt)
        val today = cal(now)
        fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        val yesterday = cal(now).apply { add(Calendar.DAY_OF_YEAR, -1) }
        return when {
            sameDay(then, today) -> Day.Today
            sameDay(then, yesterday) -> Day.Yesterday
            then.get(Calendar.YEAR) == today.get(Calendar.YEAR) -> Day.ThisYear
            else -> Day.Earlier
        }
    }

    private fun fmt(p: String, at: Long, zone: TimeZone, locale: Locale) =
        SimpleDateFormat(p, locale).apply { timeZone = zone }.format(java.util.Date(at))

    private fun time(at: Long, zone: TimeZone, locale: Locale) = fmt("h:mm a", at, zone, locale).lowercase(locale)

    fun label(words: Words, savedAt: Long, now: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.US): String =
        // SAF can report an unknown timestamp for a real, loadable file.
        if (savedAt <= 0L) "—" else when (day(savedAt, now, zone, locale)) {
            Day.Today -> words.get(R.string.slot_date_today, time(savedAt, zone, locale))
            Day.Yesterday -> words.get(R.string.slot_date_yesterday)
            Day.ThisYear -> fmt("MMM d", savedAt, zone, locale)
            Day.Earlier -> fmt("MMM d, yyyy", savedAt, zone, locale)
        }

    /** The same inside a sentence: "today at 9:12 pm", "on Nov 2 at 7:05 pm". */
    fun inText(words: Words, savedAt: Long, now: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.US): String {
        if (savedAt <= 0L) return "—"
        val time = time(savedAt, zone, locale)
        return when (day(savedAt, now, zone, locale)) {
            Day.Today -> words.get(R.string.sync_day_today, time)
            Day.Yesterday -> words.get(R.string.sync_day_yesterday, time)
            else -> words.get(R.string.sync_day_other, label(words, savedAt, now, zone, locale), time)
        }
    }

    /**
     * The same with the time always there, as the Saves page writes it (mockup 2026-11-08):
     * "Today, 9:12 pm", "Yesterday, 8:40 pm", "Nov 2, 7:05 pm". Two backups of one day stay told apart.
     */
    fun withTime(words: Words, savedAt: Long, now: Long, zone: TimeZone = TimeZone.getDefault(), locale: Locale = Locale.US): String {
        if (savedAt <= 0L) return "—"
        val time = time(savedAt, zone, locale)
        return if (day(savedAt, now, zone, locale) == Day.Today) words.get(R.string.slot_date_today_with_time, time)
            else words.get(R.string.slot_date_with_time, label(words, savedAt, now, zone, locale), time)
    }
}
