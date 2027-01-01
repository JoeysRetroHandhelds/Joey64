package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.R
import androidx.annotation.StringRes
import com.joeysretro.joey64.launcher.data.LibraryGame

/*
 * Settings › Library's Show and Covers rows (mockup 2026-11-08,
 * scratchpad build_libtab.py): the library's order, which regions it shows, one
 * version per game, cover size and names. Pure, so LibraryArrangeTest checks them.
 */

/** Sort by: Name (A to Z), Recently played (the default, 2026-11-11; never-played games after, A to Z), Most played (play time), Recently added. */
enum class SortBy(@StringRes val label: Int, @StringRes val detail: Int) {
    Name(R.string.library_sort_name, R.string.library_choice_sort_name_detail),
    RecentlyPlayed(R.string.library_sort_recently_played, R.string.library_choice_sort_recently_played_detail),
    MostPlayed(R.string.library_sort_most_played, R.string.library_choice_sort_most_played_detail),
    RecentlyAdded(R.string.library_sort_recently_added, R.string.library_choice_sort_recently_added_detail),
}

/** The Regions popup's ticks, from the ROM header's destination code (no file names needed). */
enum class RegionGroup(@StringRes val label: Int, @StringRes val detail: Int?) {
    USA(R.string.library_choice_region_usa, R.string.library_choice_region_usa_detail),
    Europe(R.string.library_choice_region_europe, R.string.library_choice_region_europe_detail),
    Japan(R.string.library_choice_region_japan, null),
    Other(R.string.library_choice_region_other, R.string.library_choice_region_other_detail),
}

enum class CoverSize(@StringRes val label: Int, val delta: Int) { Small(R.string.library_choice_cover_small, 1), Medium(R.string.library_choice_cover_medium, 0), Large(R.string.library_choice_cover_large, -1) }

/** Names: Off (the cover alone), Under the cover, or Only without box art (a game with no cover shows its name). */
enum class NamesMode(@StringRes val label: Int, @StringRes val detail: Int) {
    Off(R.string.common_off, R.string.library_choice_names_off_detail),
    Under(R.string.library_choice_names_under, R.string.library_choice_names_under_detail),
    NoArt(R.string.library_choice_names_no_art, R.string.library_choice_names_no_art_detail);

    companion object {
        /** Under the cover (2026-11-08, after a mockup with names on every cover; the mockup had drawn Off). */
        val DEFAULT = Under
    }
}

/** Name style: Short "Conker's Bad Fur Day", Full "Conker's Bad Fur Day (Europe)" (the file's name). */
enum class NameStyle(@StringRes val label: Int) { Short(R.string.library_choice_name_style_short), Full(R.string.library_choice_name_style_full) }

/**
 * Betas and demos, under One version per game (mockup 1A, 2026-11-11; scratchpad
 * regional/build_versions.py): betas, protos, demos, kiosk and sample copies go in their game's Versions (With the
 * game, the default), get a tile each (On their own), or are left out of the library (Hidden: Search still has them).
 */
enum class BetaMode(@StringRes val label: Int, @StringRes val detail: Int) {
    WithGame(R.string.library_choice_betas_with_game, R.string.library_choice_betas_with_game_detail),
    OwnTile(R.string.library_choice_betas_own_tile, R.string.library_choice_betas_own_tile_detail),
    Hidden(R.string.library_choice_betas_hidden, R.string.library_choice_betas_hidden_detail),
}

/** Look for new games: when Joey64 starts (a quick check of sizes and dates, as before), once a day, or only on Look now. */
enum class LookFor(@StringRes val label: Int, @StringRes val detail: Int) {
    Start(R.string.library_choice_look_for_start, R.string.library_choice_look_for_start_detail),
    Daily(R.string.library_choice_look_for_daily, R.string.library_choice_look_for_daily_detail),
    Asked(R.string.library_choice_look_for_asked, R.string.library_choice_look_for_asked_detail),
}

object LibraryArrange {

    /** The header's destination code to the Regions tick it falls under; "USA and Japan" (A) is both. */
    fun regionsOf(code: Char?): Set<RegionGroup> = when (code) {
        'E', 'N' -> setOf(RegionGroup.USA)
        'A' -> setOf(RegionGroup.USA, RegionGroup.Japan)
        'J' -> setOf(RegionGroup.Japan)
        'P', 'X', 'Y', 'Z', 'D', 'F', 'I', 'S', 'H', 'W', 'U' -> setOf(RegionGroup.Europe)
        else -> setOf(RegionGroup.Other)
    }

    /** The Regions row: "All regions" with every tick, else the ticked ones ("USA", "USA, Japan"). */
    fun regionsLabel(words: com.joeysretro.joey64.launcher.text.Words, on: Set<RegionGroup>): String =
        if (on.containsAll(RegionGroup.entries)) words.get(R.string.library_regions_all)
        else RegionGroup.entries.filter { it in on }.joinToString(words.get(R.string.library_regions_separator)) { words.get(it.label) }

    /** The library's order; Favourites first moves favourites to the top, each part in that order. */
    fun sort(games: List<LibraryGame>, by: SortBy, favouritesFirst: Boolean): List<LibraryGame> {
        val name = compareBy<LibraryGame, String>(String.CASE_INSENSITIVE_ORDER) { sortName(it.shown) }
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.shown }
        val order = when (by) {
            SortBy.Name -> name
            SortBy.RecentlyPlayed -> compareByDescending<LibraryGame> { it.lastPlayedAt ?: Long.MIN_VALUE }.then(name)
            SortBy.MostPlayed -> compareByDescending<LibraryGame> { it.playSeconds }.then(name)
            SortBy.RecentlyAdded -> compareByDescending<LibraryGame> { it.addedAt }.then(name)
        }
        val sorted = games.sortedWith(order)
        return if (favouritesFirst) sorted.filter { it.favourite } + sorted.filterNot { it.favourite } else sorted
    }

    private val MARKS = Regex("\\p{Mn}+")

    /** Shared name key for sorting and the letter rail. Keep the original title for display. */
    fun sortName(title: String): String {
        val text = title.trimStart()
        val skip = when {
            text.startsWith("The", ignoreCase = true) -> 3
            text.startsWith("An", ignoreCase = true) -> 2
            text.startsWith("A", ignoreCase = true) -> 1
            else -> 0
        }
        val name = if (skip > 0 && text.getOrNull(skip)?.isWhitespace() == true)
            text.substring(skip).trimStart().ifEmpty { text }
        else text
        return if (name.all { it.code < 0x80 }) name
        else MARKS.replace(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD), "")
    }

    /**
     * What the grid shows of [games]: only the ticked [regions]; with [oneVersion], each game once ([arrange]).
     */
    fun visible(games: List<LibraryGame>, regions: Set<RegionGroup>, oneVersion: Boolean, listed: Set<String>,
                betas: BetaMode = BetaMode.WithGame): List<LibraryGame> = arrange(games, regions, oneVersion, listed, betas).shown

    /**
     * The grid's tiles ([shown], in [games]' order) and, for each tile that stands for several copies, those copies
     * ([versions], every copy's id to its game's; the Versions popup, mockup 3, 2026-11-11).
     */
    class Arranged(val shown: List<LibraryGame>, val versions: Map<Long, Versions>)

    /** One game's copies in the library: [copies] in the Versions popup's order, [plays] the one its tile plays. */
    class Versions(val plays: LibraryGame, val copies: List<LibraryGame>)

    /**
     * Only the ticked [regions]; with [oneVersion], a game you have in several regions, revisions, ports or early
     * copies shows once (measured on the Odin 3's 1,231-game library 2026-11-11: README; the rule the mockup used):
     *  - Games No-Intro lists ([listed] MD5s) are one game by the header's game code without its region letter, except
     *    that two names under one code with a copy for the same destination are two games (Ocarina of Time and its
     *    Master Quest, homebrew that took NED or another game's code); names for other destinations are the game's
     *    regional names (Lylat Wars, Star Fox 64). The same name under two codes is one game (OoT's CZL and NZL).
     *  - Aftermarket, Unl and Pirate copies, and with [betas] With the game the betas, protos, demos, kiosk and sample
     *    copies, go with the game of the same short name only: their header codes are often another game's (007's v2
     *    beta has Mortal Kombat 4's). Hidden leaves the early copies out; On their own gives each its own tile.
     *  - Everything else (hacks, unlisted homebrew, 64DD disks) has its own tile: hacks keep the original's code.
     * The tile plays the copy played or picked (Versions) last; with none, the copy with the most saves and states
     * ([saves]: game id to its in-game saves plus states, [saveFileOf]; 2026-11-26/27, queue 5s: only when no copy was last
     * played or picked), a tie or none going to the first in [order]; never played and no saves, the first in [order].
     * [withSets]: the RetroAchievements hashes (lower case) of games with achievements, while signed in ([order]).
     */
    fun arrange(games: List<LibraryGame>, regions: Set<RegionGroup>, oneVersion: Boolean, listed: Set<String>,
                betas: BetaMode = BetaMode.WithGame, saves: Map<Long, Int> = emptyMap(), withSets: Set<String> = emptySet()): Arranged {
        val inRegion = games.filter { g -> regionsOf(g.region).any { it in regions } }
        if (!oneVersion) return Arranged(inRegion, emptyMap())
        val pool = if (betas == BetaMode.Hidden) inRegion.filterNot { early(it) } else inRegion
        val key = HashMap<Long, String>()
        // Licensed, listed, released copies by game code, split into games by name and destination.
        val byCode = pool.filter { codeOf(it, listed) != null && !unofficial(it) && !early(it) }.groupBy { codeOf(it, listed)!! }
        for ((code, copies) in byCode) {
            // Each game here: its destinations and names. A name goes to the game whose names it is most like (the
            // longest shared start, then the first); if that game already has a copy for one of its destinations it
            // is a game of its own, even when another game here has room: Toki no Ocarina GC (Japan) is like Ocarina
            // of Time's Japanese name, and joining Master Quest, which had no Japanese copy yet, folded it wrong.
            val here = ArrayList<Pair<MutableSet<Char>, MutableList<String>>>()
            for ((name, named) in copies.groupBy { nameKey(it) }.entries.sortedWith(compareByDescending<Map.Entry<String, List<LibraryGame>>> { it.value.size }.thenBy { it.key })) {
                val letters = named.flatMapTo(HashSet()) { if (it.region == 'A') listOf('E', 'J') else listOf(it.region ?: '?') }
                val like = here.indices.maxByOrNull { j -> here[j].second.maxOf { name.commonPrefixWith(it).length } * here.size - j }
                var i = like?.takeIf { (here[it].first intersect letters).isEmpty() } ?: -1
                if (i < 0) { here.add(HashSet<Char>() to ArrayList()); i = here.size - 1 }
                here[i].first.addAll(letters); here[i].second.add(name)
                for (g in named) key[g.id] = "$code#$i"
            }
        }
        // The same name under two codes is one game.
        val joined = HashMap<String, String>()
        fun root(k: String): String { var r = k; while (true) { r = joined[r] ?: return r } }
        val firstOfName = HashMap<String, String>()
        for (g in pool.filter { it.id in key }.sortedBy { it.id }) {
            val k = root(key.getValue(g.id))
            val had = firstOfName[nameKey(g)]
            if (had == null) firstOfName[nameKey(g)] = k else if (root(had) != k) joined[k] = root(had)
        }
        for (id in key.keys.toList()) key[id] = root(key.getValue(id))
        // Unofficial and early copies by name: with the licensed game of that name, else with each other.
        for (g in pool) {
            if (g.id in key) continue
            // An early copy follows Betas and demos even when it's also aftermarket (a game jam demo).
            val byName = if (early(g)) betas == BetaMode.WithGame else unofficial(g)
            if (byName) key[g.id] = firstOfName[nameKey(g)]?.let { root(it) } ?: ("name:" + nameKey(g))
        }
        val groups = pool.filter { it.id in key }.groupBy { key.getValue(it.id) }.values
        val versions = HashMap<Long, Versions>()
        val drop = HashSet<Long>()
        val order = order(regions, withSets)
        for (copies in groups) {
            if (copies.size < 2) continue
            val sorted = copies.sortedWith(order)
            val last = copies.filter { latest(it) != null }.maxWithOrNull(compareBy<LibraryGame> { latest(it) }.thenComparator { a, b -> order.compare(b, a) })
            val most = if (last != null) null else copies.filter { (saves[it.id] ?: 0) > 0 }
                .maxWithOrNull(compareBy<LibraryGame> { saves[it.id] ?: 0 }.thenComparator { a, b -> order.compare(b, a) })
            val v = Versions(last ?: most ?: sorted.first(), sorted)
            for (g in copies) { versions[g.id] = v; if (g.id != v.plays.id) drop += g.id }
        }
        // Finished and a name of the user's are the game's: a copy that came later shows them too.
        return Arranged(pool.filter { it.id !in drop }.map { g -> versions[g.id]?.let { ofTheGame(g, it.copies) } ?: g }, versions)
    }

    private fun ofTheGame(g: LibraryGame, copies: List<LibraryGame>): LibraryGame {
        val done = g.finishedAt ?: copies.firstNotNullOfOrNull { it.finishedAt }
        val name = g.ownName ?: copies.firstNotNullOfOrNull { it.ownName }
        return if (done == g.finishedAt && name == g.ownName) g else g.copy(finishedAt = done, ownName = name)
    }

    /** Every copy of [game] in [games], itself included, whatever Regions and One version per game say. */
    fun copiesOf(game: LibraryGame, games: List<LibraryGame>, listed: Set<String>): List<LibraryGame> =
        arrange(games, RegionGroup.entries.toSet(), true, listed).versions[game.id]?.copies ?: listOf(game)

    /**
     * The Versions popup's order, and which copy a tile plays before any is played: signed in to RetroAchievements, a
     * copy whose MD5 is in [withSets] (it has achievements; top of the order since 2026-12-10), then releases before early copies,
     * then the first ticked region, then the cartridge before a port or special copy (GameCube, Virtual Console, iQue,
     * debug, LodgeNet, aftermarket), then the newest version (the name's "v1.1" or "Rev 2", then the header's
     * revision: GameCube ports say 15), then the older entry.
     */
    fun order(regions: Set<RegionGroup>, withSets: Set<String> = emptySet()): Comparator<LibraryGame> =
        compareBy<LibraryGame> { withSets.isNotEmpty() && it.md5.lowercase() !in withSets }
            .thenBy { early(it) }
            .thenBy { g -> RegionGroup.entries.indexOfFirst { it in regions && it in regionsOf(g.region) }.let { if (it < 0) 99 else it } }
            .thenBy { port(it) }
            .thenComparator { a, b -> compareVersions(b, a) }
            .thenBy { it.id }

    private val SAVE_FILE = Regex("""^(.+)\.(srm|ndd\.disk_save|d64\.disk_save|state\d*|state\.auto\d*)$""")

    /**
     * The save name a file in the data folder's saves/ or states/ counts for ([arrange]'s saves): the game's own save
     * (.srm, a 64DD disk save) and each state (.state, .stateN, .state.auto, .state.autoN); null for anything else
     * (the states' pictures, Transfer Pak .gb.sav copies, staged .new files).
     */
    fun saveFileOf(fileName: String): String? = SAVE_FILE.matchEntire(fileName)?.groupValues?.get(1)

    /** When the copy was last played or picked in Versions; null: neither. */
    private fun latest(g: LibraryGame): Long? = listOfNotNull(g.lastPlayedAt, g.pickedAt).maxOrNull()

    private fun codeOf(g: LibraryGame, listed: Set<String>): String? =
        g.headerId?.takeIf { it.length == 4 && g.md5 in listed }?.take(3)

    private fun nameKey(g: LibraryGame) = fileTitle(g.title).lowercase()

    private fun early(g: LibraryGame) = EARLY.containsMatchIn(g.title)
    private fun unofficial(g: LibraryGame) = UNOFFICIAL.containsMatchIn(g.title)
    private fun port(g: LibraryGame) = PORT.containsMatchIn(g.title) || g.region == 'G'

    /** The name's version ("(v1.1)", "(Rev 2)", none = 0), then the header's revision. */
    private fun compareVersions(a: LibraryGame, b: LibraryGame): Int {
        fun tag(g: LibraryGame) = VERSION.find(g.title)?.groupValues?.get(1)?.split('.')?.mapNotNull { it.toIntOrNull() }.orEmpty()
        val ta = tag(a); val tb = tag(b)
        for (i in 0 until maxOf(ta.size, tb.size)) {
            val d = (ta.getOrNull(i) ?: 0).compareTo(tb.getOrNull(i) ?: 0)
            if (d != 0) return d
        }
        return (a.revision ?: 0).compareTo(b.revision ?: 0)
    }

    private val EARLY = Regex("""\((Beta|Proto|Prototype|Demo|Sample|Kiosk)[^)]*\)""", RegexOption.IGNORE_CASE)
    private val UNOFFICIAL = Regex("""\((Aftermarket|Unl|Pirate)\)""", RegexOption.IGNORE_CASE)
    private val PORT = Regex("""GameCube|Virtual Console|iQue|Debug|LodgeNet|Aftermarket|Unl\)|Pirate""", RegexOption.IGNORE_CASE)
    private val VERSION = Regex("""\((?:v|Version |Rev )([0-9][0-9.]*)[^)]*\)""", RegexOption.IGNORE_CASE)

    /** [title] up to its first tag " (", for a sentence; a name the user gave stays whole ([OwnNames]). */
    fun untagged(title: String): String = if (title in OwnNames) title else title.substringBefore(" (").ifBlank { title }

    /** Name style Short: the name before its first " (" or " [" tag ("Conker's Bad Fur Day (Europe)" -> "Conker's Bad Fur Day"). */
    fun shortTitle(title: String): String = if (title in OwnNames) title else fileTitle(title)

    /** [shortTitle] of a file's name. */
    internal fun fileTitle(title: String): String {
        val cut = listOf(title.indexOf(" ("), title.indexOf(" [")).filter { it > 0 }.minOrNull() ?: return title
        return title.substring(0, cut).trim().ifEmpty { title }
    }

    fun title(game: LibraryGame, style: NameStyle, tidy: Boolean = false): String {
        game.ownName?.let { return it }
        val t = if (tidy) tidyTitle(game.title) else game.title
        return if (style == NameStyle.Short) shortTitle(t) else t
    }

    // No-Intro's names put an article at the end of the name or of a part of it: "Legend of Zelda, The - Ocarina of Time".
    private val TRAILING_ARTICLE = Regex("""^(.+), (The|A|An|Die|Der|Das|Le|La|Les|El|Los|Las|Il|Lo)$""")

    private val GOOD_TAG = Regex(""" (?:\([UEJ]\)|\[!\])(?= |$)""")

    /**
     * Tidy names (2026-11-12): the article goes back in front, in each " - " part of the name before its tags:
     * "Legend of Zelda, The - Ocarina of Time (USA)" -> "The Legend of Zelda - Ocarina of Time (USA)",
     * "New Tetris, The" -> "The New Tetris". Only the name shown changes; sorting and matching use the file's name.
     */
    fun tidyTitle(raw: String): String {
        if (raw in OwnNames) return raw
        val spaced = raw.replace('_', ' ')
        val title = GOOD_TAG.replace(spaced) { tag ->
            when (tag.value) {
                " (U)" -> " (USA)"
                " (E)" -> " (Europe)"
                " (J)" -> " (Japan)"
                else -> "" // [!] is the verified dump marker.
            }
        }.trim().ifEmpty { raw }
        val cut = listOf(title.indexOf(" ("), title.indexOf(" [")).filter { it > 0 }.minOrNull() ?: title.length
        val name = title.substring(0, cut)
        val tidy = name.split(" - ").joinToString(" - ") { part ->
            TRAILING_ARTICLE.matchEntire(part)?.let { m -> m.groupValues[2] + " " + m.groupValues[1] } ?: part
        }
        return tidy + title.substring(cut)
    }

    /**
     * Where focus goes when [gone] left a list: the place in [now] of the first one after it in [before] that is still
     * there, else of the last one before it; -1 when none is.
     */
    fun <T> nearestLeft(before: List<T>, now: List<T>, gone: T): Int {
        val at = before.indexOf(gone)
        if (at < 0) return -1
        val places = HashMap<T, Int>().apply { now.forEachIndexed { i, t -> putIfAbsent(t, i) } }
        for (i in at + 1 until before.size) places[before[i]]?.let { return it }
        for (i in at - 1 downTo 0) places[before[i]]?.let { return it }
        return -1
    }

    /** Covers across: the screen's own count ([base], as before) with Small one more, Large one fewer, never under 2. */
    fun columns(base: Int, size: CoverSize) = (base + size.delta).coerceAtLeast(2)

    /** Look for new games: whether this start reads the folders. [lastDay] is the last day (epoch day) it read for Once a day. */
    fun lookNow(mode: LookFor, lastDay: Long?, today: Long): Boolean = when (mode) {
        LookFor.Start -> true
        LookFor.Daily -> lastDay != today
        LookFor.Asked -> false
    }
}
