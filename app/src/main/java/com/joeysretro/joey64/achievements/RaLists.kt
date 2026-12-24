package com.joeysretro.joey64.achievements

import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.ingame.SlotDates
import com.joeysretro.joey64.launcher.text.Words
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** One achievement as rc_client lists it ([RaBridge.achievementList]), live or from the progress cache. */
data class RaAchievement(
    val id: Int,
    val title: String,
    val description: String,
    val points: Int,
    val badge: String,
    val badgeLocked: String,
    /** RetroAchievements' measured progress, "3/16"; empty when it isn't tracked. */
    val progress: String,
    val percent: Float,
    /** Share of players who have it, 0-100. */
    val rarity: Float,
    /** Seconds since 1970; 0 when locked. */
    val unlockTime: Long,
    /** rc_client's bits: 1 softcore, 2 hardcore. */
    val unlocked: Int,
    /** rc_client's type: 1 is Missable. */
    val type: Int,
    /** rc_client's section (bucket) when the list was made. */
    val section: Int,
    /** Its set's id when the game has more than one set ([RaGame.sets]), else 0. */
    val set: Int = 0,
    /** Earned here and not sent to RetroAchievements yet ([RaCache.withWaiting]). */
    val waiting: Boolean = false,
) {
    val isUnlocked get() = unlocked != 0
    val missable get() = type == TYPE_MISSABLE
    /**
     * RetroAchievements' "Warning: Unknown Emulator", which the server adds while it doesn't know the client. Shown
     * (2026-11-12) but not counted (2026-11-12: "unknown emulator shouldnt count as a
     * numbered achievement"): the Show counts and "N of M" match the header's.
     */
    val isWarning get() = id == WARNING_ID
    /** The approved "Almost there": a tracked one at 80% or more (rcheevos' own line). */
    val almostThere get() = !isUnlocked && progress.isNotEmpty() && percent >= 80f

    companion object {
        const val TYPE_MISSABLE = 1
        const val WARNING_ID = 101000001 // rcheevos RC_CLIENT_ACHIEVEMENT_WARNING_ID (was 101000000, so the warning counted: 2026-11-27)
        // rc_client's buckets (RC_CLIENT_ACHIEVEMENT_BUCKET_*).
        const val LOCKED = 1; const val UNLOCKED = 2; const val UNSUPPORTED = 3; const val UNOFFICIAL = 4
        const val RECENTLY_UNLOCKED = 5; const val ACTIVE_CHALLENGE = 6; const val ALMOST_THERE = 7; const val UNSYNCED = 8

        fun parse(o: JSONObject) = RaAchievement(
            o.optInt("id"), o.optString("title"), o.optString("description"), o.optInt("points"),
            o.optString("badge"), o.optString("badgeLocked"), o.optString("progress"), o.optDouble("percent", 0.0).toFloat(),
            o.optDouble("rarity", 0.0).toFloat(), o.optDouble("unlockTime", 0.0).toLong(), o.optInt("unlocked"),
            o.optInt("type"), o.optInt("sectionType"), o.optInt("set"), o.optBoolean("waiting"),
        )

        /**
         * [list] as the Unofficial achievements setting has it: without the Unofficial ones while it's off
         * (2026-11-12). A list kept from the website has them whatever the setting,
         * so a game's page counted them in All (Yoshi's Story 240 against the header's 121).
         */
        fun forSetting(list: List<RaAchievement>, unofficial: Boolean) =
            if (unofficial) list else list.filterNot { it.section == UNOFFICIAL }

        fun parseList(json: String?): List<RaAchievement> {
            if (json.isNullOrBlank()) return emptyList()
            val a = try { JSONArray(json) } catch (e: Exception) { return emptyList() }
            return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::parse) }
        }
    }
}

/** A game with achievements, for the Achievements page: its set and the user's progress in it. */
data class RaGame(
    /** The library's game id. */
    val gameId: Long,
    val raId: Int,
    val title: String,
    val badge: String,
    val achievements: Int,
    val unlocked: Int,
    val points: Int,
    val pointsUnlocked: Int,
    /** When the set was beaten / completed (seconds), 0 when it isn't. */
    val beaten: Long,
    val completed: Long,
    /** The library's last-played time (ms), 0 when never. */
    val lastPlayed: Long,
    /** Its sets when it has more than one: the main set first, then the subsets. Empty for one set. */
    val sets: List<RaSet> = emptyList(),
) {
    val mastered get() = achievements > 0 && unlocked >= achievements
    val fraction get() = if (achievements == 0) 0f else unlocked.toFloat() / achievements

    companion object {
        fun parse(gameId: Long, o: JSONObject, lastPlayed: Long) = RaGame(
            gameId, o.optInt("id"), o.optString("title"), o.optString("badge"), o.optInt("achievements"),
            o.optInt("unlocked"), o.optInt("points"), o.optInt("pointsUnlocked"),
            o.optDouble("beaten", 0.0).toLong(), o.optDouble("completed", 0.0).toLong(), lastPlayed,
            o.optJSONArray("sets")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(RaSet::parse) } }.orEmpty()
                .takeIf { it.size > 1 }.orEmpty(),
        )
    }
}

/**
 * One of a game's sets (approved set tabs mockup 2026-11-08, subsets_mock.png): the main set or a
 * subset, with the user's progress in it. RetroAchievements counts each set on its own.
 */
data class RaSet(val id: Int, val title: String, val achievements: Int, val unlocked: Int, val points: Int, val pointsUnlocked: Int) {
    val fraction get() = if (achievements == 0) 0f else unlocked.toFloat() / achievements

    companion object {
        fun parse(o: JSONObject) = RaSet(o.optInt("id"), o.optString("title"), o.optInt("achievements"), o.optInt("unlocked"),
            o.optInt("points"), o.optInt("pointsUnlocked"))
    }
}

/** The games page's Show popup (approved ach2.html): one filter and one sort. [label]: its name in strings.xml. */
enum class GameFilter(@StringRes val label: Int) {
    All(R.string.ach_filter_all_games), InProgress(R.string.ach_filter_in_progress), Beaten(R.string.ach_filter_beaten),
    Mastered(R.string.ach_filter_mastered), NotStarted(R.string.ach_filter_not_started)
}
enum class GameSort(@StringRes val label: Int) {
    RecentlyPlayed(R.string.ach_sort_recently_played), Name(R.string.ach_sort_name), MostComplete(R.string.ach_sort_most_complete)
}
/** One game's Show popup (approved ach2.html, Rarest first from ach3.html). */
enum class AchFilter(@StringRes val label: Int) {
    All(R.string.ach_filter_all), Unlocked(R.string.ach_filter_unlocked), Locked(R.string.ach_filter_locked),
    Missable(R.string.ach_filter_missable), AlmostThere(R.string.ach_filter_almost_there)
}
enum class AchSort(@StringRes val label: Int) {
    RaOrder(R.string.ach_sort_ra_order), MostPoints(R.string.ach_sort_most_points), RecentlyUnlocked(R.string.ach_sort_recently_unlocked),
    Rarest(R.string.ach_sort_rarest)
}

object RaLists {
    fun matches(g: RaGame, f: GameFilter) = when (f) {
        GameFilter.All -> true
        GameFilter.InProgress -> g.unlocked > 0 && !g.mastered
        GameFilter.Beaten -> g.beaten > 0
        GameFilter.Mastered -> g.mastered
        GameFilter.NotStarted -> g.unlocked == 0
    }

    fun games(list: List<RaGame>, f: GameFilter, s: GameSort): List<RaGame> {
        val kept = list.filter { matches(it, f) }
        return when (s) {
            GameSort.RecentlyPlayed -> kept.sortedWith(compareByDescending<RaGame> { it.lastPlayed }.thenBy { it.title.lowercase() })
            GameSort.Name -> kept.sortedBy { it.title.lowercase() }
            GameSort.MostComplete -> kept.sortedWith(compareByDescending<RaGame> { it.fraction }.thenBy { it.title.lowercase() })
        }
    }

    fun counts(list: List<RaGame>) = GameFilter.entries.associateWith { f -> list.count { matches(it, f) } }

    fun matches(a: RaAchievement, f: AchFilter) = when (f) {
        AchFilter.All -> true
        AchFilter.Unlocked -> a.isUnlocked
        AchFilter.Locked -> !a.isUnlocked
        AchFilter.Missable -> a.missable
        AchFilter.AlmostThere -> a.almostThere
    }

    fun achCounts(list: List<RaAchievement>) = AchFilter.entries.associateWith { f -> list.count { !it.isWarning && matches(it, f) } }

    /** How many of [list] count ([RaAchievement.isWarning] doesn't): the "N" of a filtered header line. */
    fun counted(list: List<RaAchievement>) = list.count { !it.isWarning }

    /**
     * RetroAchievements order (2026-11-04, RetroArch's rcheevos grouping): Active challenges,
     * Recently unlocked, Almost there, Unsynced, Locked, Unofficial, Unsupported, Unlocked. In a
     * running game rc_client has already put them so. Outside a game ([live] false) the cached
     * sections are from the last session: challenges and recent unlocks don't apply any more, so
     * those go back to Locked and Unlocked, and Almost there comes from the cached progress.
     */
    fun order(list: List<RaAchievement>, live: Boolean): List<RaAchievement> {
        if (live) return list
        fun rank(a: RaAchievement) = when {
            a.isUnlocked -> 5
            a.almostThere -> 0
            a.section == RaAchievement.UNSYNCED -> 1
            a.section == RaAchievement.UNOFFICIAL -> 3
            a.section == RaAchievement.UNSUPPORTED -> 4
            else -> 2
        }
        return list.withIndex().sortedWith(compareBy<IndexedValue<RaAchievement>> { rank(it.value) }.thenBy {
            if (it.value.isUnlocked) -it.value.unlockTime else it.index.toLong()
        }).map { it.value }
    }

    fun achievements(list: List<RaAchievement>, f: AchFilter, s: AchSort, live: Boolean): List<RaAchievement> {
        // Each id once: rc_client gives every set its own Unknown Emulator warning, all with id 101000001, and the
        // list's rows are keyed by id (player report 176, 2026-11-30: Star Fox 64 (USA) (LodgeNet), the in-game
        // Achievements page crashed with "Key 101000001 was already used"). Lists kept from before can still have it.
        val ordered = order(list.distinctBy { it.id }, live)
        val kept = ordered.filter { matches(it, f) }
        return when (s) {
            AchSort.RaOrder -> kept
            AchSort.MostPoints -> kept.sortedByDescending { it.points }
            AchSort.RecentlyUnlocked -> kept.sortedWith(compareBy<RaAchievement> { !it.isUnlocked }.thenByDescending { it.unlockTime })
            AchSort.Rarest -> kept.sortedBy { if (it.rarity > 0f) it.rarity else Float.MAX_VALUE }
        }
    }

    /** Points with their digits grouped ("2,184"), as before: the words around them come from strings.xml. */
    private fun n(v: Int) = String.format(Locale.US, "%,d", v)

    /**
     * A game row's grey line: "18 of 40 unlocked · 164 points", "All 36 unlocked · 400 points". With
     * subsets it's the main set's, and the others are counted: "13 of 115 unlocked · 130 points · + 2 sets".
     */
    fun gameLine(words: Words, g: RaGame): String {
        val more = g.sets.size - 1
        return when {
            more > 0 && g.mastered -> words.plural(R.plurals.ach_line_all_more_sets, more, g.achievements, n(g.points), more)
            more > 0 -> words.plural(R.plurals.ach_line_some_more_sets, more, g.unlocked, g.achievements, n(g.pointsUnlocked), more)
            g.mastered -> words.get(R.string.ach_line_all, g.achievements, n(g.points))
            else -> words.get(R.string.ach_line_some, g.unlocked, g.achievements, n(g.pointsUnlocked))
        }
    }

    /**
     * A set's tab: "Main set" first, then the subset's own name. RetroAchievements has named subsets
     * as their own games ("Super Mario 64 [Subset - Bonus]"): then only the part in the brackets.
     */
    fun setLabel(words: Words, index: Int, s: RaSet): String {
        if (index == 0) return words.get(R.string.ach_main_set)
        return Regex("""\[Subset\s*-\s*(.+?)\s*]""").find(s.title)?.groupValues?.get(1) ?: s.title.ifEmpty { words.get(R.string.ach_set_n, index + 1) }
    }

    /** The header line on a set's tab: "Bonus · 1 of 48 unlocked · 1 of 240 points", or with a filter "Bonus · Locked · 47 of 48". */
    fun setSummary(words: Words, label: String, s: RaSet, f: AchFilter, shown: Int) =
        if (f == AchFilter.All) words.get(R.string.ach_set_summary, label, s.unlocked, s.achievements, n(s.pointsUnlocked), n(s.points))
        else words.get(R.string.ach_set_filtered, label, words.get(f.label), shown, s.achievements)

    /** The achievements of the set with [setId] (all of them when the game has one set). */
    fun inSet(list: List<RaAchievement>, setId: Int?) = if (setId == null) list else list.filter { it.set == setId }

    /** One game's header line: "18 of 40 unlocked · 164 of 400 points", or with a filter "Locked · 22 of 40". */
    fun gameSummary(words: Words, g: RaGame, f: AchFilter, shown: Int) =
        if (f == AchFilter.All) words.get(R.string.ach_summary, g.unlocked, g.achievements, n(g.pointsUnlocked), n(g.points))
        else words.get(R.string.ach_filtered, words.get(f.label), shown, g.achievements)

    /** The games page's header line: "JoeyRetro · 2,184 points", or with a filter "In progress · 5 of 7". */
    fun pageSummary(words: Words, user: String, points: Int?, f: GameFilter, shown: Int, total: Int) =
        if (f == GameFilter.All) (if (points == null) user else words.get(R.string.ach_user_points, user, n(points)))
        else words.get(R.string.ach_filtered, words.get(f.label), shown, total)

    /** "8.4% of players"; null when RetroAchievements gave none. */
    fun rarity(words: Words, a: RaAchievement): String? =
        if (a.rarity <= 0f) null else words.get(R.string.ach_rarity, String.format(Locale.US, "%.1f", a.rarity))

    /** "3 / 16" from rcheevos' "3/16". */
    fun progress(a: RaAchievement): String = a.progress.replace("/", " / ")

    internal fun entryDetail(words: Words, seconds: Long, now: Long, best: Boolean): String {
        if (seconds !in 1..Long.MAX_VALUE / 1000)
            return words.get(if (best) R.string.ach_mode_hardcore else R.string.ach_lb_your_entry)
        return words.get(if (best) R.string.ach_lb_hardcore_when else R.string.ach_lb_you_when,
            SlotDates.label(words, seconds * 1000, now))
    }

    /** When an unlock was: "Just now" in the last minute, else the slot picker's words ("Today 9:12 pm", "Oct 12");
     *  null when the time isn't known (a library look-up before the game is played here: RetroAchievements' unlocks
     *  request gives ids only, so those were shown as Jan 1 1970). */
    fun unlockDate(words: Words, a: RaAchievement, nowMs: Long): String? {
        if (a.unlockTime !in 1..Long.MAX_VALUE / 1000) return null
        val at = a.unlockTime * 1000
        return if (nowMs - at in 0 until 60_000) words.get(R.string.ach_just_now) else SlotDates.label(words, at, nowMs)
    }

    /** The unlocked row's mode word (approved ach3): Hardcore (in yellow) or Casual (RetroAchievements' word since docs #394). */
    fun mode(words: Words, a: RaAchievement) = words.get(if (a.unlocked and 2 != 0) R.string.ach_mode_hardcore else R.string.ach_mode_casual)
}
