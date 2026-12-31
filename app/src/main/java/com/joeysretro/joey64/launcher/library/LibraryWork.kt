package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.R

/** What the Library says it's busy with, on its chips' line and in the popup behind it. */
sealed interface LibraryWork {
    /** Counted work: reading the games, or getting their box art. */
    data class Running(val label: Int, val progress: Progress) : LibraryWork
    data class Paused(val why: ArtPause) : LibraryWork

    companion object {
        /** Reading first, but only once it has taken a second ([readingLong]); until then box art keeps the line. */
        fun of(reading: Progress?, readingLong: Boolean, art: Progress?, pause: ArtPause?): LibraryWork? = when {
            reading != null && readingLong -> Running(R.string.library_reading, reading.oneInMegabytes())
            pause != null && (art == null || pause.overProgress) -> Paused(pause)
            art != null -> Running(R.string.library_getting_box_art, art)
            else -> null
        }

        /**
         * What a screen reader is told as [before] becomes [now], as string resources: a pause when it starts, and with the
         * details [open] their new title too. Nothing for a count that moves.
         */
        fun said(before: LibraryWork?, now: LibraryWork?, open: Boolean): List<Int> = when {
            now is Paused && (before as? Paused)?.why != now.why -> listOf(R.string.library_box_art_paused, now.why.text)
            open && now is Running && (before as? Running)?.label != now.label -> listOf(now.label)
            else -> emptyList()
        }
    }
}

/** Why box art waits: the line's words, its [short] ones, and the popup's text under "Box art paused". A new reason is one more here. */
enum class ArtPause(val full: Int, val short: Int, val text: Int, /** Said even while a run counts: it waits for an answer. */ val overProgress: Boolean = false) {
    Offline(R.string.library_box_art_offline, R.string.library_box_art_offline_short, R.string.library_box_art_offline_why, overProgress = true),
    Limited(R.string.library_box_art_waits, R.string.library_box_art_waits_short, R.string.library_box_art_waits_why),
    Busy(R.string.library_box_art_busy, R.string.library_box_art_busy_short, R.string.library_box_art_busy_why),
}

/** How much of the work's line fits beside the chips. */
enum class WorkForm { Full, Count, ShortBar, BarOnly, Ring;
    companion object {
        /** The first whose width fits [room]; the ring always does (the chips make way for it). */
        fun fitting(room: Int, widths: List<Pair<WorkForm, Int>>): WorkForm = widths.firstOrNull { it.second <= room }?.first ?: Ring
    }
}

/** How much narrower each of [widths] gets so that the line is [over] shorter, none by more than [most]. */
fun trimmed(widths: List<Int>, over: Int, most: Int): List<Int> {
    if (over <= 0 || widths.isEmpty()) return widths
    val each = minOf(most, (over + widths.size - 1) / widths.size)
    return widths.map { it - each }
}
