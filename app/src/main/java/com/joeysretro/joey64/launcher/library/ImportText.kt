package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.text.Words
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The words on the Import from RetroArch screens and its clash popup (mockups approved
 * 2026-11-05, scratchpad `build_first3.py`), apart from Android so they're unit tested.
 * The English is in res/values/strings.xml (import_...); [Words] reads it.
 */
object ImportText {

    /** "104 saves and 119 states", "1 save", "3 states"; "" when both are 0. */
    fun counts(words: Words, saves: Int, states: Int): String {
        val s = if (saves > 0) words.plural(R.plurals.import_count_saves, saves, saves) else null
        val t = if (states > 0) words.plural(R.plurals.import_count_states, states, states) else null
        return when {
            s != null && t != null -> words.get(R.string.import_counts_and, s, t)
            else -> s ?: t ?: ""
        }
    }

    /** The game a RetroArch file belongs to: its name without `.srm` or `.state…` (RetroArch names it after the ROM file). */
    fun gameOf(name: String): String = when {
        name.endsWith(".srm", ignoreCase = true) -> name.dropLast(4)
        else -> STATE.matchEntire(name)?.groupValues?.get(1) ?: name
    }

    /** "Super Mario 64 (USA) already has a save in Joey64", "… already has a state in slot 3". */
    fun clashTitle(words: Words, kind: DataKind, name: String): String {
        val game = gameOf(name)
        if (kind == DataKind.Saves) return words.get(R.string.import_clash_save, game)
        val m = STATE.matchEntire(name)
        return when {
            m == null -> words.get(R.string.import_clash_this_state, game)
            m.groupValues[2] == ".auto" -> words.get(R.string.import_clash_auto_state, game)
            else -> words.get(R.string.import_clash_slot_state, game, m.groupValues[2].ifEmpty { "0" })
        }
    }

    /** "Which save do you want to keep? 1 of 3 clashes." The count is left out when there's only one. */
    fun clashQuestion(words: Words, kind: DataKind, index: Int, total: Int): String {
        val q = words.get(if (kind == DataKind.States) R.string.import_which_state else R.string.import_which_save)
        return if (total > 1) words.plural(R.plurals.import_which_of, total, q, index, total) else q
    }

    fun keepOurs(words: Words, kind: DataKind) = words.get(if (kind == DataKind.States) R.string.import_keep_ours_state else R.string.import_keep_ours_save)
    fun useTheirs(words: Words, kind: DataKind) = words.get(if (kind == DataKind.States) R.string.import_use_ra_state else R.string.import_use_ra_save)
    fun doTheSame(words: Words, others: Int) = words.plural(R.plurals.import_do_the_same, others, others)

    /** The import-again card's text (approved fzagain mockup 2026-11-30): [lastImport] the last import's day, "Nov 28". */
    fun fzAgain(words: Words, lastImport: String) = words.get(R.string.import_fz_again, lastImport)

    /** The Found page's grey line (approved fzagain mockup 2026-11-30): "Already in Joey64: 3 save states from your last import". */
    fun alreadyIn(words: Words, saves: Int, states: Int) = words.get(R.string.import_already_in, counts(words, saves, states))

    /** A day as the card says it: "Nov 28". */
    fun day(millis: Long, zone: java.time.ZoneId, locale: java.util.Locale = java.util.Locale.getDefault()): String =
        java.time.format.DateTimeFormatter.ofPattern("MMM d", locale).format(java.time.Instant.ofEpochMilli(millis).atZone(zone)).replace(' ', ' ')

    /** The game's play time in Joey64 on the FZ clash popup (approved fzclash mockup 2026-11-30): "2 min played", "3 h 20 min played". */
    fun played(words: Words, seconds: Long): String {
        val m = (seconds / 60).toInt()
        return when {
            m < 1 -> words.get(R.string.import_played_under_min)
            m < 60 -> words.get(R.string.import_played_min, m)
            m % 60 == 0 -> words.get(R.string.import_played_h, m / 60)
            else -> words.get(R.string.import_played_h_min, m / 60, m % 60)
        }
    }

    /** The FZ Done page's box: "Kept Joey64's own for Banjo-Kazooie (USA) (save state), Conker's Bad Fur Day (Europe) (save, save state)". */
    fun keptFor(words: Words, kept: List<Pair<String, DataKind>>): String {
        val sep = words.get(R.string.common_list_separator)
        return words.get(R.string.import_kept_for, kept.groupBy({ it.first }, { it.second }).toSortedMap(String.CASE_INSENSITIVE_ORDER).entries
            .joinToString(sep) { (game, kinds) ->
                val states = kinds.count { it == DataKind.States }
                words.get(R.string.import_kept_game, game, listOfNotNull(if (DataKind.Saves in kinds) words.get(R.string.import_what_save) else null,
                    if (states > 0) words.plural(R.plurals.import_what_states, states, states) else null).joinToString(sep))
            })
    }

    /** "Today, 14:02", "2 Nov, 21:40", "2 Nov 2025" (another year), plus " · newer" on the newer file. */
    fun date(words: Words, millis: Long, now: Long, zone: ZoneId, twentyFour: Boolean, newer: Boolean, locale: Locale = Locale.getDefault()): String {
        val at = Instant.ofEpochMilli(millis).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone)
        val time = DateTimeFormatter.ofPattern(if (twentyFour) "HH:mm" else "h:mm a", locale).format(at)
        val text = when {
            at.toLocalDate() == today.toLocalDate() -> words.get(R.string.import_date_today, time)
            at.year == today.year -> words.get(R.string.import_date_day_time, DateTimeFormatter.ofPattern("d MMM", locale).format(at), time)
            else -> DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(at)
        }
        return if (newer) words.get(R.string.import_date_newer, text) else text
    }

    /** `name.state`, `name.state3`, `name.state.auto`: the game, then the slot part. */
    private val STATE = Regex("""^(.+)\.state(\d*|\.auto)$""")
}
