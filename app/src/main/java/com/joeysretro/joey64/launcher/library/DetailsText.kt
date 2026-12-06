package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Details popup's values (approved mockup, details2.html), pure so they're tested (DetailsTextTest). */
object DetailsText {

    /** "Never", "Today", "Yesterday", "Oct 12", or "Oct 12, 2025" for another year. */
    fun lastPlayed(at: Long?, now: Long, zone: ZoneId, w: Words, locale: Locale = Locale.getDefault()): String {
        if (at == null || at <= 0) return w.get(R.string.game_details_never)
        val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when {
            day == today -> w.get(R.string.game_details_today)
            day == today.minusDays(1) -> w.get(R.string.game_details_yesterday)
            day.year == today.year -> day.format(DateTimeFormatter.ofPattern("MMM d", locale))
            else -> day.format(DateTimeFormatter.ofPattern("MMM d, yyyy", locale))
        }
    }

    /** "None yet", "Under a minute", "45 min", "6 h", "6 h 20 min". */
    fun playTime(seconds: Long, w: Words): String {
        if (seconds <= 0) return w.get(R.string.game_details_none_yet)
        if (seconds < 60) return w.get(R.string.game_details_under_a_minute)
        val min = seconds / 60
        val h = (min / 60).toInt()
        val m = (min % 60).toInt()
        return when {
            h == 0 -> w.get(R.string.game_details_minutes, m)
            m == 0 -> w.get(R.string.game_details_hours, h)
            else -> w.get(R.string.game_details_hours_minutes, h, m)
        }
    }

    /** "Original", "Rev 1"; blank until the game's file is read again. */
    fun revision(rev: Int?, w: Words): String = when (rev) {
        null -> ""
        0 -> w.get(R.string.game_details_original)
        else -> w.get(R.string.game_details_rev, rev)
    }

    /** "USA · NTSC". */
    fun region(code: Char?, w: Words): String = if (code == null) "" else RomRegion.of(code).label(w)

    /** "12 MB" (N64 ROMs are whole MiB: 4, 8, 12, 16, 32, 64); "0.5 MB" for smaller homebrew. */
    fun size(bytes: Long?, w: Words): String {
        if (bytes == null || bytes <= 0) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1) w.get(R.string.game_details_size_mb, Math.round(mb)) else w.get(R.string.game_details_size_mb_small, "%.1f".format(Locale.ROOT, mb))
    }

}
