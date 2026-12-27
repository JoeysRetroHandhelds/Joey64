package com.joeysretro.joey64.launcher.library

import android.content.Context
import com.joeysretro.joey64.launcher.data.GameCollection
import com.joeysretro.joey64.launcher.data.LibraryGame

/** The filters that fill themselves (Show popup, 2026-11-04). */
enum class AutoFilter(@androidx.annotation.StringRes val label: Int) {
    /** Games that take four players or more, from libretro-database's player counts. */
    FourPlayers(com.joeysretro.joey64.R.string.library_filter_four_players),
    /** Games not in No-Intro's list (the box-art table): hacks, translations, homebrew. */
    Hacks(com.joeysretro.joey64.R.string.library_filter_hacks),
    NeverPlayed(com.joeysretro.joey64.R.string.library_filter_never_played),
    /** Games with a RetroAchievements set ([com.joeysretro.joey64.achievements.RaGameList]); listed while signed in. */
    HasAchievements(com.joeysretro.joey64.R.string.library_filter_has_achievements),
    /** A widescreen code in the game's cheat lists (the kept index's flags), or a 16:9 mode of its own
     *  ([com.joeysretro.joey64.video.OwnWidescreen]). Queue 5aa, mockup widescreen5aa.png. */
    HasWidescreen(com.joeysretro.joey64.R.string.library_filter_has_widescreen),
    /** A 60 fps code in the game's cheat lists. */
    HasFps(com.joeysretro.joey64.R.string.library_filter_has_fps),
    /** The games the user set Finished, and the rest; both listed while at least one is (mockup 2026-12-26). */
    Finished(com.joeysretro.joey64.R.string.library_filter_finished),
    NotFinished(com.joeysretro.joey64.R.string.library_filter_not_finished),
}

/** What the library shows: one at a time, named on the Filter button (blue when it isn't All games). */
sealed interface LibraryView {
    data object All : LibraryView
    data object Favourites : LibraryView
    data class Collection(val id: Long, val name: String) : LibraryView
    data class Filter(val filter: AutoFilter) : LibraryView
    /** The hidden games (D7 2026-11-11, hidden_mock.png): the Show popup's last filter while one is hidden. */
    data object Hidden : LibraryView
}

/** What the filters need beyond the games themselves. */
class LibraryFacts(
    /** CRC32 to the most players a game takes; "@" + a game code's first 3 characters for any version of it. */
    val players: Map<String, Int>,
    /** MD5s No-Intro lists. */
    val listed: Set<String>,
    /** Collection id to its games. */
    val members: Map<Long, Set<Long>>,
    /** RetroAchievements hashes (lower case) of games with achievements; empty until the list is fetched. */
    val withSets: Set<String> = emptySet(),
    /** The cheat index's key ("CRC1-CRC2-CC" or "CRC1-CRC2") to its extras ("widescreen", "60fps"); empty until it's downloaded. */
    val extras: Map<String, Set<String>> = emptyMap(),
)

object LibraryViews {
    /** [view] as text for the launcher's saved state ([fromKey] reads it back): the view stays after a game. */
    fun key(view: LibraryView): String = when (view) {
        LibraryView.All -> "all"
        LibraryView.Favourites -> "favourites"
        is LibraryView.Collection -> "collection:${view.id}:${view.name}"
        is LibraryView.Filter -> "filter:${view.filter.name}"
        LibraryView.Hidden -> "hidden"
    }

    /** The view [key] names; All games for none, or for one that doesn't read (a filter an update took out). */
    fun fromKey(key: String?): LibraryView {
        val k = key ?: return LibraryView.All
        return when {
            k == "favourites" -> LibraryView.Favourites
            k == "hidden" -> LibraryView.Hidden
            k.startsWith("collection:") -> k.removePrefix("collection:").split(':', limit = 2).let { p ->
                p[0].toLongOrNull()?.let { LibraryView.Collection(it, p.getOrElse(1) { "" }) }
            } ?: LibraryView.All
            k.startsWith("filter:") -> AutoFilter.entries.firstOrNull { it.name == k.removePrefix("filter:") }
                ?.let { LibraryView.Filter(it) } ?: LibraryView.All
            else -> LibraryView.All
        }
    }

    fun matches(game: LibraryGame, view: LibraryView, facts: LibraryFacts): Boolean = when (view) {
        LibraryView.All -> true
        LibraryView.Favourites -> game.favourite
        // The hidden games are a list of their own ([LibraryModel.hidden]); a shown game never matches.
        LibraryView.Hidden -> game.hiddenAt != null
        is LibraryView.Collection -> game.id in facts.members[view.id].orEmpty()
        is LibraryView.Filter -> when (view.filter) {
            AutoFilter.FourPlayers -> (playersOf(game, facts) ?: 0) >= 4
            AutoFilter.Hacks -> game.md5 !in facts.listed
            AutoFilter.NeverPlayed -> !game.played
            AutoFilter.HasAchievements -> game.md5.lowercase() in facts.withSets
            AutoFilter.HasWidescreen -> hasWidescreen(game, facts)
            AutoFilter.HasFps -> "60fps" in extrasOf(game, facts)
            AutoFilter.Finished -> game.finishedAt != null
            AutoFilter.NotFinished -> game.finishedAt == null
        }
    }

    /** [game]'s extras in the cheat index, under either of its keys. */
    fun extrasOf(game: LibraryGame, facts: LibraryFacts): Set<String> =
        com.joeysretro.joey64.cheats.CheatLogic.keys(game.headerKey).flatMapTo(HashSet()) { facts.extras[it].orEmpty() }

    /** A widescreen code, or a 16:9 mode of its own (what Widescreen's "When a game has one" uses). */
    fun hasWidescreen(game: LibraryGame, facts: LibraryFacts): Boolean =
        "widescreen" in extrasOf(game, facts) || com.joeysretro.joey64.video.OwnWidescreen.where(game.headerId) != null

    /**
     * The most players [game] takes: by its CRC, else by its header's game code (a hack, translation
     * or randomizer: Smash Remix has Super Smash Bros.' NALE), else null.
     */
    fun playersOf(game: LibraryGame, facts: LibraryFacts): Int? =
        facts.players[game.crc32] ?: game.headerId?.takeIf { it.length == 4 }?.let { facts.players["@" + it.take(3)] }

    fun show(games: List<LibraryGame>, view: LibraryView, facts: LibraryFacts) = games.filter { matches(it, view, facts) }

    /** Every view the Show popup lists, Favourites and the collections first, with how many games each shows. */
    fun counts(games: List<LibraryGame>, collections: List<GameCollection>, facts: LibraryFacts): Map<LibraryView, Int> {
        val views = listOf(LibraryView.All, LibraryView.Favourites) +
            collections.map { LibraryView.Collection(it.id, it.name) } + AutoFilter.entries.map { LibraryView.Filter(it) }
        return views.associateWith { v -> games.count { matches(it, v, facts) } }
    }

    /**
     * Search (2026-11-04): every word typed appears in the title, any case, accents ignored ("pokemon" finds Pokémon Snap).
     * Punctuation is ignored and a word may run over the title's spaces: "conkers" finds Conker's Bad Fur Day,
     * "majoras" Majora's Mask, "fzero" and "f-zero" F-Zero X, "starfox" Star Fox 64, "dr mario" Dr. Mario 64.
     */
    fun search(games: List<LibraryGame>, query: String): List<LibraryGame> {
        val words = fold(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        return games.filter { g ->
            // A renamed game is found by its new name and by its own.
            val all = g.ownName?.let { it + "\n" + g.title } ?: g.title
            val t = folded.getOrPut(all) { all.split("\n").joinToString("\n") { n -> fold(n).let { it + "\n" + it.replace(" ", "") } } }
            words.all { it in t }
        }
    }

    // Each key typed searches every title: with 1,231 games (2026-11-11) folding them all again, with a new Regex for
    // each, made about 30% of frames late while typing on the Odin 3. The pattern is made once, and a title's folded
    // form kept (a title changes only with a rename, which is a new key).
    private val MARKS = Regex("\\p{M}+")
    private val folded = java.util.concurrent.ConcurrentHashMap<String, String>()

    private val DROPPED = Regex("['‘’`.]")
    private val GAPS = Regex("[^\\p{L}\\p{N}]+")

    /** Lower case, no accents, apostrophes and full stops dropped, any other run of punctuation or spaces one space. */
    private fun fold(s: String): String =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(MARKS, "").lowercase()
            .replace(DROPPED, "").replace(GAPS, " ").trim()

    /** assets/n64-players.tsv (devtools/make-players.py): CRC32 (or "@" + a game code's first 3 characters), a tab, the most players. */
    fun parsePlayers(text: String): Map<String, Int> {
        val m = HashMap<String, Int>(2048)
        for (line in text.lineSequence()) {
            if (line.isEmpty() || line[0] == '#') continue
            val tab = line.indexOf('\t')
            if (tab == 8 || (tab == 4 && line[0] == '@')) line.substring(tab + 1).toIntOrNull()?.let { m[line.substring(0, tab)] = it }
        }
        return m
    }

    @Volatile private var players: Map<String, Int>? = null

    fun players(context: Context): Map<String, Int> =
        players ?: synchronized(this) {
            players ?: parsePlayers(context.assets.open("n64-players.tsv").bufferedReader().use { it.readText() }).also { players = it }
        }
}
