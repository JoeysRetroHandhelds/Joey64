package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.launcher.storage.DataFolderLost
import com.joeysretro.joey64.launcher.storage.withChannel
import com.joeysretro.joey64.launcher.storage.openChannel
import com.joeysretro.joey64.launcher.library.ArchiveReader
import com.joeysretro.joey64.JLog
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import android.net.ConnectivityManager
import android.net.Network
import com.joeysretro.joey64.launcher.boxart.BoxArt
import com.joeysretro.joey64.launcher.boxart.Cover
import com.joeysretro.joey64.launcher.boxart.Covers
import com.joeysretro.joey64.launcher.boxart.OwnArt
import com.joeysretro.joey64.launcher.boxart.coverStartAllowed
import com.joeysretro.joey64.states.GameStates
import com.joeysretro.joey64.states.StateSlots
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.library.GameLauncher
import com.joeysretro.joey64.launcher.library.LibraryScanner
import com.joeysretro.joey64.launcher.library.lasting
import com.joeysretro.joey64.launcher.library.Progress
import com.joeysretro.joey64.launcher.library.RomCheck
import com.joeysretro.joey64.launcher.storage.FolderNames
import com.joeysretro.joey64.launcher.storage.RomFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a picked ROMs folder holds, for first run's Found screen: "Found 82 N64 games" in "SD card › ROMs › n64". */
data class FolderLook(val tree: Uri, val roms: Int, val place: String, val folders: List<String>, /** The games' paths. */ val files: List<List<String>> = emptyList())


/**
 * The launcher's state that outlives a screen rotation: the library list, the background read
 * that keeps it current ([LibraryScanner]), and starting games ([GameLauncher]).
 */
/** Whether a library read is under way in this process, for screens outside the library (the FZ import waits for it). */
object LibraryReads {
    val running = MutableStateFlow(false)

    // A cancelled or failed scan must not consume the next launch's daily check.
    internal suspend fun runScan(
        day: Long?,
        remember: suspend (Long) -> Unit,
        read: suspend () -> LibraryScanner.Result,
    ) {
        val result = read()
        // A missing SD card can leave every folder unreadable without throwing. Retry when it returns.
        // One bad file or a missing secondary folder should not repeat a successful library walk.
        if (day != null && result.folders > result.foldersSkipped) remember(day)
    }
}

class LibraryModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {
    private val db = LibraryDb.get(app)
    private val scanner = LibraryScanner(app, db)
    private val launcher = GameLauncher(app, db, scanner::checkBeforePlay, scanner::unchecked, scanner::checkedAs)
    private val boxArt = BoxArt(app, db)
    /** ScreenScraper takes one request at a time from an app without a user account: the box-art run and room covers. */
    private val screenScraperOne = kotlinx.coroutines.sync.Mutex()
    private val settings = SettingsStore(app)

    private val _debugSetup = MutableStateFlow<String?>(null)
    /** Debug builds: a setup page ("first-run", "import") shown over the library by the SHOW broadcast. */
    val debugSetup: StateFlow<String?> = _debugSetup
    fun debugSetupPage(page: String?) { if (com.joeysretro.joey64.BuildConfig.DEBUG) _debugSetup.value = page }

    private val _offline = MutableStateFlow(false)
    /** The "Go online to get box art" popup is up (plan, Phase 2: once per scan that can't connect, never on every launch). */
    val offline: StateFlow<Boolean> = _offline
    private var art: Job? = null
    /** A scan added games while [art] ran: it runs again when it ends ([fetchArt]). */
    @Volatile private var artAgain = false
    /** elapsedRealtime before which a launcher resume doesn't start a run: [ART_BUSY_WAIT_MS] after ScreenScraper said busy. */
    @Volatile private var artRetryAt = 0L
    /** The last cover fetch couldn't connect: the next network that comes up tries again, silently. */
    @Volatile private var waitingForNetwork = false
    // Up here: the init block below collects into them.
    private val _artWaits = MutableStateFlow(false)
    @Volatile private var artChoice = BigDownloadsChoice.Wifi
    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) {
            if (waitingForNetwork) viewModelScope.launch { fetchArt(newGames = false) }
        }
    }

    /**
     * A game started from the library whose play isn't written yet (its id, and when it counts as played), so the list
     * already has it where the play puts it (Recently played: first) while the library is hidden behind it, and when a
     * game started the launcher again in a new process. Done only once the play was written, on return, the library
     * showed the old order for a few frames and the highlight jumped to the game's new place (2026-12-06, Thor;
     * Odin 2 Portal recordings: Cruis'n USA lit in row 2 for 4 frames, then first). The play written later is newer.
     */
    private val _playing = MutableStateFlow(plays.takeIf { it.contains("game") }?.let { it.getLong("game", 0) to it.getLong("wall", 0) })
    private fun withPlay(l: List<LibraryGame>, play: Pair<Long, Long>?): List<LibraryGame> =
        if (play == null) l else l.map { if (it.id == play.first && (it.lastPlayedAt ?: 0L) < play.second) it.copy(lastPlayedAt = play.second) else it }

    /** Every game in the ROM folders, hidden ones too, by title; null until the database has been read once. */
    private val _all = MutableStateFlow<List<LibraryGame>?>(null)
    /**
     * The games without hidden ones, in Settings › Library's Sort by order (mockup 2026-11-08):
     * what Search, the options and the Show popup's collections read. Null until the database has been read once.
     */
    val games: StateFlow<List<LibraryGame>?> = combine(_all, settings.settings, _playing) { all, s, play ->
        all?.let { l -> LibraryArrange.sort(withPlay(l, play).filter { it.hiddenAt == null }, s.sortBy, s.favouritesFirst) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** Settings › Library › Hidden games: the hidden ones, the last hidden first. */
    val hidden: StateFlow<List<LibraryGame>> = combine(_all, settings.settings) { all, _ ->
        all.orEmpty().filter { it.hiddenAt != null }.sortedByDescending { it.hiddenAt }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val _reading = MutableStateFlow<Progress?>(null)
    /** Non-null while new or changed files are being read: files read, files to read. */
    val reading: StateFlow<Progress?> = _reading
    /** [reading] for over a second: the line above the grid is up only then. */
    val readingLong: StateFlow<Boolean> = _reading.map { it != null }.lasting(1_000).stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private var scan: Job? = null
    private var starting = false

    // ---- Collections and filters (Phase 5) -------------------------------------------------------------

    // From the launcher's saved state: after a game the launcher is often made again in a new process, and the view
    // stayed All games (found on the Odin 3 Portal 2026-11-11).
    private val _view = MutableStateFlow(com.joeysretro.joey64.launcher.library.LibraryViews.fromKey(saved.get<String>(KEY_VIEW)))
    /** What the grid shows; named on the Filter button. */
    val view: StateFlow<com.joeysretro.joey64.launcher.library.LibraryView> = _view

    init {
        viewModelScope.launch(Dispatchers.IO) {
            com.joeysretro.joey64.video.PreviewFolders.app.clear(app.cacheDir)
            com.joeysretro.joey64.video.SlangPackJob.sweep(app)
        }
        // Kept as it changes (reloadCollections renames a collection's view, or drops it, off the main thread).
        viewModelScope.launch { _view.collect { saved[KEY_VIEW] = com.joeysretro.joey64.launcher.library.LibraryViews.key(it) } }
    }

    /**
     * Where the library grid was: the game that had focus last (or was tapped) and the scroll. A game's page or a game
     * puts the grid away, and it comes back there instead of at the first game (GamesGrid's keepPlace). In the saved
     * state, so it holds when a game starts the launcher again in a new process; a cold start begins at the first game.
     */
    var libraryFocus: Long?
        get() = saved.get<Long>(KEY_FOCUS)
        set(value) { saved[KEY_FOCUS] = value }
    /**
     * Search was opened from the Library's Search chip (A or Y with the chip focused), not from a tile: B on Search
     * lands back on the chip, else on the tile (2026-11-12: Search off the bar, a chip by All games).
     */
    var searchFromChip = false
    /** B on the grid (Back order): the grid goes back to the top as focus moves to the bar. */
    private val _toTop = kotlinx.coroutines.flow.MutableStateFlow(0)
    val toTop: kotlinx.coroutines.flow.StateFlow<Int> = _toTop
    /** The sort the grid was last laid out in: a new one starts it at the top (LibraryScreen). */
    var gridSort: com.joeysretro.joey64.launcher.library.SortBy? = null
    fun libraryToTop() { _toTop.value++; libraryFocus = null; libraryScroll = 0 to 0 }

    var libraryScroll: Pair<Int, Int>
        get() = (saved.get<Int>(KEY_SCROLL) ?: 0) to (saved.get<Int>(KEY_SCROLL_OFFSET) ?: 0)
        set(value) { saved[KEY_SCROLL] = value.first; saved[KEY_SCROLL_OFFSET] = value.second }

    /**
     * Search's words and the result that had focus, kept while a game's page is over Search: the page takes Search's
     * place, and Search's own state went with it. Forgotten when Search is left ([forgetSearch]).
     */
    var searchQuery = ""
    var searchFocus: Long? = null
    fun forgetSearch() { searchQuery = ""; searchFocus = null }
    /**
     * Each game's saves and states in the data folder (its .srm or disk save, plus states; [LibraryArrange.saveFileOf]), for
     * which copy a folded game's tile plays when none was played or picked (queue 5s). Counted again whenever the
     * library's games change (a scan, a play), off the main thread, from one listing of saves/ and states/.
     */
    private val _saveCounts = MutableStateFlow<Map<Long, Int>>(emptyMap())
    init {
        // The data folder step answered in first run: the box-art run held back by [fetchArt] goes now.
        viewModelScope.launch {
            var before: Boolean? = null
            settings.settings.map { it.setupDone || it.dataAsked }.collect { now ->
                if (before == false && now) fetchArt(newGames = false)
                before = now
            }
        }
        // Off mobile data, or Big downloads set to any connection: the box art that waited goes on.
        viewModelScope.launch {
            combine(BigDownloads.limitedFlow(app), settings.settings.map { it.bigDownloads }.distinctUntilChanged()) { limited, choice -> artChoice = choice; BigDownloads.waits(choice, limited) }
                .distinctUntilChanged().collect { waits ->
                    if (!waits && _artWaits.value) { _artWaits.value = false; art?.join(); fetchArt(newGames = false) }
                }
        }
        // Download box art turned Off stops a run already going (settings audit 2026-12-10, D1: it ran on for minutes).
        viewModelScope.launch {
            settings.settings.map { it.downloadBoxArt }.distinctUntilChanged().collect { on ->
                if (!on && art?.isActive == true) {
                    JLog.i(TAG, "box art: Download box art off, the run stops")
                    art?.cancel(); artAgain = false
                    _artPaused.value = false; _artOffline.value = false
                }
                if (!on) _artWaits.value = false
            }
        }
        // A bring-in (first run, a settings copy pulled from the data folder, Restore a backup's Settings part) replaced the
        // library lists (favourites, hidden, collections, play time, No box art): read them again, collections too
        // (settings audit 2026-12-10, L2: only the games were read, and only after a first-run bring-in).
        viewModelScope.launch { Covers.switched.collect { if (it > 0) tidyCovers() } }
        viewModelScope.launch {
            com.joeysretro.joey64.saves.SettingsMirror.broughtIn.collect { n ->
                if (n == 0) return@collect
                reloadCollections(games = true)
                com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
            }
        }
        viewModelScope.launch {
            _all.collectLatest { all ->
                if (all == null) return@collectLatest
                // Not during a scan (audit 0.2.9): the list is set every 6 files then, and each count lists saves/ and
                // states/ (about 200 listings in a 1,200-game first scan). The scan's end sets the list once more.
                if (_reading.value != null) return@collectLatest
                val n = withContext(Dispatchers.IO) {
                    try { countSaves() } catch (e: Exception) { JLog.e(TAG, "save counts: $e"); null }
                }
                if (n != null && n != _saveCounts.value) _saveCounts.value = n
            }
        }
    }

    private fun countSaves(): Map<Long, Int> {
        val folder = com.joeysretro.joey64.launcher.storage.DataFolders.current(getApplication())
        val byName = HashMap<String, Int>()
        for (kind in listOf(com.joeysretro.joey64.launcher.storage.DataKind.Saves, com.joeysretro.joey64.launcher.storage.DataKind.States))
            for (e in folder.list(kind)) LibraryArrange.saveFileOf(e.name)?.let { byName[it] = (byName[it] ?: 0) + 1 }
        // Saves by hand still on their way to the folder count too.
        for ((save, slots) in GameStates.waitingSlots(getApplication())) {
            val there = folder.list(com.joeysretro.joey64.launcher.storage.DataKind.States).map { it.name }.toSet()
            val more = slots.count { com.joeysretro.joey64.states.StateSlots.fileName(save, it) !in there }
            if (more > 0) byName[save] = (byName[save] ?: 0) + more
        }
        val out = HashMap<Long, Int>()
        if (byName.isEmpty()) return out
        for ((id, file) in db.gameFileNames()) {
            val n = byName[GameStates.saveNameOf(file)] ?: continue
            if (n > (out[id] ?: 0)) out[id] = n
        }
        return out
    }

    private val _collections = MutableStateFlow<List<com.joeysretro.joey64.launcher.data.GameCollection>>(emptyList())
    val collections: StateFlow<List<com.joeysretro.joey64.launcher.data.GameCollection>> = _collections
    private val _facts = MutableStateFlow<com.joeysretro.joey64.launcher.library.LibraryFacts?>(null)
    /** Null until the player table, No-Intro's list and the collections are read. */
    val facts: StateFlow<com.joeysretro.joey64.launcher.library.LibraryFacts?> = _facts

    /**
     * [games] in the ticked Regions, one version per game when that's on (Settings › Library, 2026-11-08),
     * with the betas as Regions › Betas and demos says, and each folded game's copies (Versions, mockup 3,
     * 2026-11-11). Signed in to RetroAchievements, a copy with achievements plays first (the set list in [facts]).
     */
    val arranged: StateFlow<LibraryArrange.Arranged?> = combine(games, settings.settings, _facts, _saveCounts,
        com.joeysretro.joey64.achievements.RaBridge.account) { g, s, f, n, ra ->
        g?.let { LibraryArrange.arrange(it, s.regions, s.oneVersion, f?.listed.orEmpty(), s.betas, n,
            if (ra != null) f?.withSets.orEmpty() else emptySet()) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What the library grid lays out before its view (All games, a collection, a filter). */
    val shown: StateFlow<List<LibraryGame>?> = arranged.map { it?.shown }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Each copy's line in its game's Versions and the hint row: "USA", "USA · Rev 2", "Europe · GameCube". */
    fun versionLabels(v: LibraryArrange.Versions): List<String> =
        com.joeysretro.joey64.launcher.library.CopyLabels.lines(words(), v.copies.map { it.title to it.region })

    /** UI words from the resources, read each time (they follow the locale). */
    private fun words() = com.joeysretro.joey64.launcher.text.ContextWords(getApplication<Application>())

    /** The library grid's focused tile, for the hint row's line (mockup 2A); null while focus is elsewhere. */
    val focusedTile = MutableStateFlow<Long?>(null)
    /** The library's filter chip has focus: the hint row says what A does there. */
    val chipFocused = MutableStateFlow(false)
    /** The Library's Search chip has focus: the hint row says A Search. */
    val searchChipFocused = MutableStateFlow(false)
    /** The line that says what the Library is busy with has focus: A shows its details. */
    val workFocused = MutableStateFlow(false)
    /** The rail beside the grid has focus (liblett / libletall mockups): its ▲▼ word's string ("Letter", "Month") for the hint row, else null. */
    val letterRailFocused = MutableStateFlow<Int?>(null)

    /** The focused tile's game and what it has (queue 5aa, mockup widescreen5aa.png): "Widescreen code", "Own
     *  16:9 mode", "60 fps code", "(WIP)" after a code whose versions are all marked WIP; the 60 fps filter puts its own first. */
    private val tileExtras = MutableStateFlow<Pair<Long, String?>?>(null)

    /** The hint row's right end on a tile: what it has (5aa), then for one that stands for several copies (mockup
     * 2A) "Plays USA · 4 versions". */
    val tileEnd: StateFlow<String?> = combine(focusedTile, arranged, tileExtras) { id, a, ex ->
        val extras = ex?.takeIf { it.first == id }?.second
        val v = id?.let { a?.versions?.get(it) }?.takeIf { it.plays.id == id }
        val versions = v?.let {
            val w = com.joeysretro.joey64.launcher.text.ContextWords(getApplication<Application>())
            val label = versionLabels(it)[it.copies.indexOf(it.plays)]
            listOfNotNull(label.takeIf { l -> l.isNotEmpty() }?.let { l -> w.get(com.joeysretro.joey64.R.string.library_tile_plays, l) },
                w.plural(com.joeysretro.joey64.R.plurals.library_tile_versions, it.copies.size, it.copies.size))
        }.orEmpty()
        (listOfNotNull(extras) + versions).takeIf { it.isNotEmpty() }?.joinToString(words().get(com.joeysretro.joey64.R.string.common_separator))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** [game]'s part of [tileEnd]: the kept index says which it has, its kept lists whether they're only WIP. */
    private suspend fun extrasLine(game: LibraryGame, view: com.joeysretro.joey64.launcher.library.LibraryView,
                                   facts: com.joeysretro.joey64.launcher.library.LibraryFacts): String? {
        val ex = com.joeysretro.joey64.launcher.library.LibraryViews.extrasOf(game, facts)
        val own = com.joeysretro.joey64.video.OwnWidescreen.where(game.headerId) != null
        if (ex.isEmpty() && !own) return null
        val keys = com.joeysretro.joey64.cheats.CheatLogic.keys(game.headerKey)
        val x = if (ex.isEmpty()) null else try {
            cheatLists.sourcesForGame(keys, download = false)?.let { com.joeysretro.joey64.video.GameExtras.from(it, keys.firstOrNull()) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e   // a newer read replaced this one: not a failure (it was logged as one, RG477M 2026-12-06)
        } catch (e: Exception) { JLog.w(TAG, "can't read ${game.title}'s lists: $e"); null }
        val w = com.joeysretro.joey64.launcher.text.ContextWords(getApplication<Application>())
        fun wip(text: String, vs: List<com.joeysretro.joey64.video.ExtraVersion>?) =
            if (!vs.isNullOrEmpty() && vs.all { it.wip }) w.get(com.joeysretro.joey64.R.string.library_tile_wip, text) else text
        val ws = when {
            "widescreen" in ex -> wip(w.get(com.joeysretro.joey64.R.string.library_tile_widescreen), x?.widescreen)
            own -> w.get(com.joeysretro.joey64.R.string.library_tile_own_widescreen)
            else -> null
        }
        val fps = if ("60fps" in ex) wip(w.get(com.joeysretro.joey64.R.string.library_tile_fps), x?.fps) else null
        val fpsFirst = view == com.joeysretro.joey64.launcher.library.LibraryView.Filter(com.joeysretro.joey64.launcher.library.AutoFilter.HasFps)
        return (if (fpsFirst) listOfNotNull(fps, ws) else listOfNotNull(ws, fps))
            .joinToString(w.get(com.joeysretro.joey64.R.string.common_separator)).takeIf { it.isNotEmpty() }
    }

    /** Versions › Select: [copy] is what its game's tile plays from now on (until another copy is played or picked). */
    fun useVersion(copy: LibraryGame, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _all.value = withContext(Dispatchers.IO) { db.setPicked(copy.id, System.currentTimeMillis()); db.libraryGames() }
            JLog.i(TAG, "versions: ${copy.title} picked")
            onDone()
        }
    }

    /**
     * A game's options › Hide game, or Show again (its options in the Hidden view, or Settings › Library › Hidden games).
     * Its saves, play time and collections stay. Shown again: "<game> is back in the library", and the last hidden one
     * takes the library back to All games (D7 2026-11-11).
     */
    fun setHidden(game: LibraryGame, hide: Boolean, onDone: () -> Unit = {}) {
        // Focus lands where it was (Thor 2026-11-12: it went to the first game both ways): a hidden game's place goes to
        // the game after it (the one before for the last); a game shown again keeps focus on itself.
        val shownNow = shown.value.orEmpty()
        val at = shownNow.indexOfFirst { it.id == game.id }
        val next = if (hide && at >= 0) (shownNow.getOrNull(at + 1) ?: shownNow.getOrNull(at - 1))?.id else game.id
        viewModelScope.launch {
            val games = withContext(Dispatchers.IO) {
                db.setHidden(game.id, if (hide) System.currentTimeMillis() else null); db.libraryGames()
            }
            // Set with the new list, after the closing popup gave focus back to the tile (which would set it again).
            libraryFocus = next
            _all.value = games
            JLog.i(TAG, "${game.title} ${if (hide) "hidden" else "shown again"}")
            if (!hide) {
                _libraryNote.value = words().let { w -> LibraryNote(w.get(com.joeysretro.joey64.R.string.library_note_library), w.get(com.joeysretro.joey64.R.string.library_note_back, game.shown)) }
                if (_view.value == com.joeysretro.joey64.launcher.library.LibraryView.Hidden && _all.value.orEmpty().none { it.hiddenAt != null }) {
                    show(com.joeysretro.joey64.launcher.library.LibraryView.All)
                    libraryFocus = game.id
                }
            }
            onDone()
        }
    }

    /** A game's options › Finished: every copy of it. In a view it leaves, focus goes to the game after it, as Hide game's. */
    fun setFinished(game: LibraryGame, on: Boolean) = ofGame(game, if (on) "finished" else "not finished any more") { ids -> db.setFinished(ids, if (on) System.currentTimeMillis() else null) }

    /** A game's options › Rename: [name] as typed; empty, or the name it has by itself, gives that back. The files keep theirs. */
    fun rename(game: LibraryGame, name: String) {
        val own = com.joeysretro.joey64.launcher.library.OwnNames.clean(name)?.takeIf { it != ownTitle(game) }
        ofGame(game, if (own == null) "has its own name back" else "renamed") { ids -> db.setOwnName(ids, own) }
    }

    /** The name [game] has without one of the user's, as the library shows it short. */
    fun ownTitle(game: LibraryGame): String = LibraryArrange.fileTitle(LibraryArrange.tidyTitle(game.title))

    private fun ofGame(game: LibraryGame, what: String, write: (List<Long>) -> Unit) {
        viewModelScope.launch {
            val games = withContext(Dispatchers.IO) {
                val ids = LibraryArrange.copiesOf(game, _all.value.orEmpty(), _facts.value?.listed.orEmpty()).map { it.id }
                write(ids)
                JLog.i(TAG, "${game.title} $what (${ids.size} copies)")
                db.libraryGames()
            }
            _all.value = games
            // The last finished game taken off: its two filters go, so the library goes back to All games.
            val v = (_view.value as? com.joeysretro.joey64.launcher.library.LibraryView.Filter)?.filter
            if ((v == com.joeysretro.joey64.launcher.library.AutoFilter.Finished || v == com.joeysretro.joey64.launcher.library.AutoFilter.NotFinished) && games.none { it.finishedAt != null }) {
                show(com.joeysretro.joey64.launcher.library.LibraryView.All)
                libraryFocus = game.id
            }
        }
    }

    /** A note at the bottom of the library for 3 s: its [label] line and its [text]. */
    data class LibraryNote(val label: String, val text: String)
    private val _libraryNote = MutableStateFlow<LibraryNote?>(null)
    /** A line at the bottom of the library for a few seconds ("<game> is back in the library"), null when none. */
    val libraryNote: StateFlow<LibraryNote?> = _libraryNote
    fun libraryNoteSeen() { _libraryNote.value = null }

    fun show(v: com.joeysretro.joey64.launcher.library.LibraryView) {
        // Another view starts at its first game, at the top.
        if (v != _view.value) { libraryFocus = null; libraryScroll = 0 to 0 }
        _view.value = v
        JLog.i(TAG, "showing $v")
    }

    /** Signed in: fetches which games have achievements when that list is a day old, then the filters read it. */
    fun refreshSetList() {
        viewModelScope.launch {
            val changed = withContext(Dispatchers.IO) {
                com.joeysretro.joey64.achievements.RaGameList.refreshIfOld(getApplication(), com.joeysretro.joey64.achievements.RaBridge.agent)
            }
            if (changed) reloadCollections()
            fetchAchievements()
        }
    }

    /**
     * Signed in: every library game's achievements before it's played (D3 2026-11-11), after the set list
     * and after each scan, with the box art. The Achievements pages read them from the progress cache.
     */
    fun fetchAchievements(afterScan: Boolean = false) {
        if (com.joeysretro.joey64.achievements.RaBridge.account.value == null) return
        viewModelScope.launch(Dispatchers.IO) {
            com.joeysretro.joey64.achievements.RaLibraryFetch.fetchMissing(getApplication(), com.joeysretro.joey64.achievements.RaBridge.agent, afterScan)
            com.joeysretro.joey64.achievements.RaBadgeSaver.wake(getApplication())
        }
    }

    /**
     * Reads the collections again after a change, and the games (Favourites is a column on them). A failed read (the
     * database or a list file unreadable) is logged and leaves the lists as they were (audit 0.2.9: unguarded, it
     * ended the launcher from a viewModelScope job).
     */
    private suspend fun reloadCollections(games: Boolean = false) = withContext(Dispatchers.IO) {
        try { readCollections(games) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { JLog.w(TAG, "library lists not read again: $e") }
    }

    private fun readCollections(games: Boolean) {
        val app = getApplication<Application>()
        _collections.value = db.collections()
        _facts.value = com.joeysretro.joey64.launcher.library.LibraryFacts(
            players = com.joeysretro.joey64.launcher.library.LibraryViews.players(app),
            listed = com.joeysretro.joey64.launcher.boxart.BoxArtTable.get(app).keys,
            members = db.collectionGames(),
            withSets = com.joeysretro.joey64.achievements.RaGameList.hashes(app).orEmpty(),
            extras = com.joeysretro.joey64.cheats.CheatLists(app).extrasByKey(),
        )
        if (games) _all.value = db.libraryGames()
        // A collection that's gone (deleted) or renamed: the button follows.
        val v = _view.value
        if (v is com.joeysretro.joey64.launcher.library.LibraryView.Collection) {
            val now = _collections.value.firstOrNull { it.id == v.id }
            _view.value = if (now == null) com.joeysretro.joey64.launcher.library.LibraryView.All
                else com.joeysretro.joey64.launcher.library.LibraryView.Collection(now.id, now.name)
        }
    }

    /** Add to collection: puts [game] in Favourites ([collectionId] null) or a collection, or takes it out. */
    fun setInCollection(game: LibraryGame, collectionId: Long?, on: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (collectionId == null) db.setFavourite(game.id, on) else db.setInCollection(collectionId, game.id, on)
            }
            JLog.i(TAG, "${game.title} ${if (on) "added to" else "taken out of"} ${collectionId ?: "Favourites"}")
            reloadCollections(games = collectionId == null)
        }
    }

    /** New collection: false when the name is empty or taken. [game] goes straight in. */
    suspend fun newCollection(name: String, game: LibraryGame?): Boolean {
        val id = withContext(Dispatchers.IO) { db.newCollection(name)?.also { id -> game?.let { db.setInCollection(id, it.id, true) } } }
            ?: return false
        JLog.i(TAG, "new collection $id" + (game?.let { " with ${it.title}" } ?: ""))
        reloadCollections()
        return true
    }

    suspend fun renameCollection(id: Long, name: String): Boolean {
        if (!withContext(Dispatchers.IO) { db.renameCollection(id, name) }) return false
        reloadCollections()
        return true
    }

    fun deleteCollection(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.deleteCollection(id) }
            JLog.i(TAG, "collection $id deleted (its games stay)")
            reloadCollections()
        }
    }

    /** A name the user may give a collection: not empty, not Favourites, not one already there. */
    suspend fun nameFree(name: String, except: Long? = null) = name.isNotBlank() && withContext(Dispatchers.IO) { !db.nameTaken(name, except) }

    init {
        viewModelScope.launch {
            combine(focusedTile, _view, _facts) { id, v, f -> Triple(id, v, f) }.collectLatest { (id, v, f) ->
                if (id == null || f == null) return@collectLatest
                val game = _all.value?.firstOrNull { it.id == id } ?: return@collectLatest
                tileExtras.value = id to withContext(Dispatchers.IO) { extrasLine(game, v, f) }
            }
        }
        viewModelScope.launch {
            _all.value = withContext(Dispatchers.IO) {
                try { OwnArt.start(app, settings.settings.first().artFolder) } catch (e: Exception) { JLog.w(TAG, "own box art: $e") }
                db.libraryGames()
            }
            try { reloadCollections() } catch (e: Exception) { JLog.e(TAG, "can't read collections" + "\n" + Log.getStackTraceString(e)) }
        }
        // A game the library started didn't start: a disk with no IPL for its region or a cartridge that didn't unpack is asked for again, a game that stopped gets its won't-start popup.
        viewModelScope.launch {
            GameStartFailed.failed.collect { failed ->
                if (failed == null) return@collect
                GameStartFailed.take()
                val md5 = failed.intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_MD5)
                val game = (_all.value ?: withContext(Dispatchers.IO) { db.libraryGames() }).firstOrNull { it.md5 == md5 }
                if (game == null) { JLog.w(TAG, "a game the library started didn't start, and it isn't in the library ($md5)"); return@collect }
                val code = GameLauncher.cartCode(game)
                if (failed.need == GameStartFailed.Need.Cart && code != null) {
                    JLog.i(TAG, "${game.title} didn't start (its $code cartridge didn't unpack): asking for it")
                    _needsCart.value = NeedsCart(game, code, failed.intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_LOAD_STATE),
                        failed.intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_SOURCE_NAME)?.let(GameStates::saveNameOf))
                } else if (failed.need == GameStartFailed.Need.Bios) {
                    JLog.i(TAG, "${game.title} didn't start (no IPL for " + (if (failed.development) "a development disk" else "its region") + "): asking for the 64DD BIOS")
                    _needsBios.value = NeedsBios(game, failed.intent, failedStart = true, development = failed.development)
                } else if (failed.need in NET_ENDS) {
                    JLog.i(TAG, "${game.title}: netplay ended (${failed.need.name}): saying so")
                    _netEnded.value = NetEnded(failed.need, game,
                        failed.intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_SOURCE_NAME) ?: game.title, failed.intent)
                } else if (failed.need == GameStartFailed.Need.Rom) {
                    _startFailed.value = withContext(Dispatchers.IO) { startFailedOf(game, failed) }
                    GameStartFailed.showing = failed
                    JLog.i(TAG, "${game.title} didn't start (${failed.why?.name}): saying so" + if (_startFailed.value?.damaged == true) ", the file looks damaged" else "")
                }
            }
        }
        app.getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(network)
        com.joeysretro.joey64.netplay.RoomList.init(app)
        // Netplay: a join that ended before the game (full, another copy, can't reach) is said by the library's popups.
        // Dispatchers.Main, not the scope's Main.immediate: the first value comes at once, and the fields it reads
        // (netplayFor, _netEnded) are set further down this class, after this init block.
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            com.joeysretro.joey64.netplay.PlayTogether.state.collect { s ->
                val mine = netplayFor.value ?: netplayGame
                val e = when (s) {
                    is com.joeysretro.joey64.netplay.PlayTogether.Full -> NetEnded(GameStartFailed.Need.NetTurnedDown, mine, mine?.title ?: "", hostName = s.hostName, retry = s.again)
                    is com.joeysretro.joey64.netplay.PlayTogether.Mismatch -> NetEnded(GameStartFailed.Need.NetMismatch, mine?.takeIf { s.mine.md5.isNotEmpty() }, mine?.title ?: "",
                        hostName = s.hostName, hostGame = s.hostGame.title.ifEmpty { null })
                    is com.joeysretro.joey64.netplay.PlayTogether.Unreachable -> NetEnded(GameStartFailed.Need.NetUnreachable, mine, "", hostName = s.hostName, fromCode = s.fromCode)
                    is com.joeysretro.joey64.netplay.PlayTogether.OtherVersion -> NetEnded(GameStartFailed.Need.NetVersion, mine, "", hostName = s.hostName, version = s.version)
                    else -> null
                } ?: return@collect
                com.joeysretro.joey64.netplay.PlayTogether.endedSeen()
                _netEnded.value = e
            }
        }
    }

    override fun onCleared() {
        getApplication<Application>().getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(network)
    }

    private fun hasNetwork(): Boolean = try {
        val cm = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (e: Exception) { true }

    /** Covers for games not looked up yet, when Download box art is on. [newGames]: this scan added games, so an offline popup is due. */
    private suspend fun fetchArt(newGames: Boolean, automatic: Boolean = true) {
        // A run lists its games when it starts: games a scan adds meanwhile wait for the next run, which could be a day off
        // (Look for new games: Once a day / Only when I ask). Players 2026-11-22: "added games while it was scraping and it
        // broke ... didn't rescrape new ones". So the run goes again for them when it ends.
        // With the box art and achievements: parallel-RDP's pipelines for this GPU, once per driver (no UI; video/PipelineWarmup).
        // The pipeline records' index first (joey64-data's pipelines/), noting the library's games it has lists for: the
        // warm-up fetches its own class's lists of them and compiles them too.
        val headerKeys = _all.value.orEmpty().map { it.headerKey }
        val played = _all.value.orEmpty().filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }.map { it.headerKey }
        // And the games with a per-game driver rule, for the second-driver warm-up (none in most libraries).
        val md5s = _all.value?.map { it.md5 }
        viewModelScope.launch(Dispatchers.IO) {
            try { com.joeysretro.joey64.video.PipelineRecords.prefetch(getApplication(), headerKeys, played) } catch (e: Exception) { JLog.w("Joey64Warm", "pipeline records: $e") }
            com.joeysretro.joey64.video.PipelineWarmup.kick(getApplication(), md5s)
        }
        // Settings can suspend. A different scan or network callback can start a job meanwhile.
        val s = settings.settings.first()
        val running = art?.isActive == true
        if (!coverStartAllowed(automatic, android.os.SystemClock.elapsedRealtime(), artRetryAt, running)) {
            if (newGames && running) artAgain = true
            return
        }
        artAgain = false
        if (!s.downloadBoxArt) return
        // First run: not before the data folder is answered, so a reinstall onto a folder with covers, chosen pictures
        // and No box art takes them from there instead of looking every game up again (RG477M 2026-12-07: the run
        // started at the ROMs folder pick and downloaded all four). The answer starts it ([init]).
        if (!s.setupDone && !s.dataAsked) return
        art = viewModelScope.launch {
            var got = 0
            val started = android.os.SystemClock.elapsedRealtime()
            _artPaused.value = false
            _artWaits.value = false
            artChoice = settings.settings.first().bigDownloads
            // No network at all: said at once, not after the first lookup's timeouts; an answer clears it.
            _artOffline.value = !hasNetwork()
            // The player's own pictures come before any download.
            if (OwnArt.toLook(settings.settings.first().artFolder)) lookAtOwnArt()
            val outcome = try {
                // One ScreenScraper request at a time (no user account): room covers wait for this run.
                screenScraperOne.withLock { boxArt.fetch(maxWidth = if (settings.settings.first().boxArtLow) BoxArt.LOW_WIDTH else BoxArt.HIGH_WIDTH,
                    onProgress = { done, total -> _art.value = Progress(done, total, started) },
                    onNoAnswer = { _artOffline.value = it },
                    may = { artMay() }) {
                // Covers appear as they come, a few at a time.
                if (++got % 4 == 0) { _all.value = db.libraryGames(); com.joeysretro.joey64.launcher.boxart.CoverImages.changed() }
            } }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // A full disk (setArt's SQLiteFullException) or the like: the run stops as if ScreenScraper were busy and
                // the launcher stays up (code audit 3, p3 L9).
                JLog.w(TAG, "box art: the run stopped" + "\n" + Log.getStackTraceString(e))
                BoxArt.Outcome.Done(got, 0, 1, busy = true)
            } finally {
                _art.value = null
            }
            _artPaused.value = outcome is BoxArt.Outcome.Done && outcome.busy
            artRetryAt = if (_artPaused.value) android.os.SystemClock.elapsedRealtime() + ART_BUSY_WAIT_MS else 0L
            _artOffline.value = outcome is BoxArt.Outcome.Offline
            _artWaits.value = outcome is BoxArt.Outcome.Waits
            _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
            if (got > 0) com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
            waitingForNetwork = outcome is BoxArt.Outcome.Offline
            if (outcome is BoxArt.Outcome.Done && !_artPaused.value) fetchInfo()
            if (outcome is BoxArt.Outcome.Offline) {
                val prefs = getApplication<Application>().getSharedPreferences("box_art", android.content.Context.MODE_PRIVATE)
                if (newGames || !prefs.getBoolean("offline_shown", false)) {
                    prefs.edit().putBoolean("offline_shown", true).apply()
                    _offline.value = true
                }
            }
            // Wi-Fi came back while the run was ending: nothing else would start it again.
            if (outcome is BoxArt.Outcome.Waits && artMay()) {
                val self = coroutineContext[Job]
                viewModelScope.launch { self?.join(); fetchArt(newGames = false) }
            }
            // Games added during the run: look them up now, unless ScreenScraper said stop (busy, quota) or there's no
            // network (the network callback tries again then).
            if (artAgain && outcome is BoxArt.Outcome.Done && !_artPaused.value) {
                val self = coroutineContext[Job]
                viewModelScope.launch { self?.join(); fetchArt(newGames = true) }
            }
        }
    }

    private fun artMay() = !BigDownloads.waits(artChoice, BigDownloads.limited(getApplication()))

    private var infoJob: Job? = null

    /**
     * Year, developer and genre (Details) for games whose covers were already here, quietly and one at a time: the lock is
     * let go between games, so covers and room covers never wait for this.
     */
    private fun fetchInfo() {
        if (infoJob?.isActive == true) return
        infoJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val todo = boxArt.infoToLookUp()
                var n = 0
                for (g in todo) {
                    if (!settings.settings.first().downloadBoxArt) break
                    if (!screenScraperOne.withLock { boxArt.lookUpInfo(g) }) break
                    n++
                }
                if (todo.isNotEmpty()) JLog.i(TAG, "game info: $n of ${todo.size} games looked up")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                JLog.w(TAG, "game info: the run stopped" + "\n" + Log.getStackTraceString(e))
            }
        }
    }

    fun offlineSeen() { _offline.value = false }

    private val _art = MutableStateFlow<Progress?>(null)
    /** Covers downloading (2026-11-07: "Getting box art" over the grid), null when not. */
    val artProgress: StateFlow<Progress?> = _art
    private val _artPaused = MutableStateFlow(false)
    /** ScreenScraper stopped answering (busy, closed or today's limit): "Box art paused" until the next run. */
    val artPaused: StateFlow<Boolean> = _artPaused
    private val _artOffline = MutableStateFlow(false)
    /**
     * No answer from the internet: "Box art paused" with why, in place of a progress line stuck at "0 of 79" (Flip
     * release pass 2026-11-12), while the run waits to try again and after it gives up, until a run gets an answer.
     */
    val artOffline: StateFlow<Boolean> = _artOffline
    /** Covers left for Wi-Fi ([BigDownloads]): the library says so, and the run goes on by itself there. */
    val artWaits: StateFlow<Boolean> get() = _artWaits

    /** Debug builds (SHOW boxart-reset): look every downloaded and not-found cover up again. */
    /** Debug builds only (SHOW art-line / art-busy / art-offline / art-off): the box art line with made-up state, nothing
     * fetched: 51 of 1228 started 68 s ago (about 27 min left), ScreenScraper busy, no internet, or none (5e checks). */
    fun debugArtLine(what: String) {
        _art.value = if (what == "art-line") Progress(51, 1228, android.os.SystemClock.elapsedRealtime() - 68_000) else null
        _artPaused.value = what == "art-busy"
        _artOffline.value = what == "art-offline"
        _artWaits.value = what == "art-waits"
    }

    private var tidy: kotlinx.coroutines.Job? = null

    /** Covers as they are in the data folder now, and those still in Joey64's own storage to it. Only while the library is up. */
    private fun tidyCovers() {
        val app = getApplication<Application>()
        val before = tidy
        tidy = viewModelScope.launch(Dispatchers.IO) {
            before?.cancelAndJoin()
            val store = Covers.store(app)
            if (store.refresh()) com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
            // The card with the box art folder is in again.
            if (OwnArt.back(app)) lookAtOwnArt()
            store.settle { isActive }
            if (!Covers.lost(app)) return@launch
            val names = store.names() ?: return@launch
            val n = db.forgetLostArt { md5, custom -> (if (custom) Cover.custom(md5) else Cover.downloaded(md5)).name.let { it in names || store.has(it) } }
            Covers.lostDone(app)
            JLog.i(TAG, "box art: $n covers weren't in the new data folder, they're looked up again")
            if (n > 0) { _all.value = db.libraryGames(); withContext(Dispatchers.Main) { fetchArt(newGames = false, automatic = false) } }
        }
    }

    /** The player's own box art folder as it is now, matched to the library. */
    suspend fun lookAtOwnArt() {
        if (OwnArt.state == null) return
        try {
            if (OwnArt.look(getApplication(), db)) com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { JLog.w(TAG, "own box art: $e") }
        _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
    }

    /** What the picked folder [tree] has for the games in [roms] (first setup); null when it can't be read. */
    suspend fun previewArt(tree: Uri, roms: List<FolderLook>): OwnArt.Look? = try { OwnArt.preview(getApplication(), tree, roms.flatMap { it.files }) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { JLog.w(TAG, "own box art: $e"); null }

    /** [tree] is the box art folder from now on; Download box art goes off. False: Android gives no lasting access to it. [look]: match it now. */
    suspend fun useArtFolder(tree: Uri, look: Boolean = true): Boolean {
        val app = getApplication<Application>()
        if (!withContext(Dispatchers.IO) { RomFolders.tryKeep(app, tree) }) { folderWasRefused(); return false }
        val old = settings.settings.first().artFolder
        settings.setArtFolder(tree.toString())
        if (old != tree.toString()) withContext(Dispatchers.IO) { OwnArt.set(app, tree.toString()) }
        if (old != null && old != tree.toString()) RomFolders.releaseIfUnused(app, old, readOnly = true)
        if (look) lookAtOwnArt()
        return true
    }

    /** No box art folder any more: Download box art is as it was before it, and covers come back that way. */
    suspend fun stopArtFolder() {
        val app = getApplication<Application>()
        val old = settings.settings.first().artFolder ?: return
        settings.setArtFolder(null)
        withContext(Dispatchers.IO) { OwnArt.set(app, null) }
        com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
        RomFolders.releaseIfUnused(app, old, readOnly = true)
        fetchArt(newGames = false, automatic = false)
    }

    /** The games the box art folder has no picture for, with the name one needs. */
    suspend fun withoutOwnArt() = OwnArt.without(db)

    fun debugResetArt() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { db.debugForgetArt() }
            fetchArt(newGames = false, automatic = false)
        }
    }

    /** [game]'s cover, null when it shows none (a title tile). */
    fun cover(game: LibraryGame): Cover? = when (game.art) {
        com.joeysretro.joey64.launcher.data.ArtKind.Custom -> Cover.custom(game.md5)
        com.joeysretro.joey64.launcher.data.ArtKind.Hidden -> null
        com.joeysretro.joey64.launcher.data.ArtKind.Downloaded -> OwnArt.cover(game.md5) ?: Cover.downloaded(game.md5)
        else -> OwnArt.cover(game.md5)
    }

    suspend fun details(game: LibraryGame): com.joeysretro.joey64.launcher.data.GameDetails? = withContext(Dispatchers.IO) { db.details(game.id) }

    /** The downloaded cover is still there, so Downloaded art can be chosen. */
    fun hasDownloaded(game: LibraryGame) = boxArt.has(Cover.downloaded(game.md5))

    /** Change box art: Downloaded art (one deleted from the data folder is downloaded again) or No box art. */
    suspend fun chooseArt(game: LibraryGame, kind: com.joeysretro.joey64.launcher.data.ArtKind) {
        // The folder's picture steps aside for a downloaded one asked for here.
        if (kind == com.joeysretro.joey64.launcher.data.ArtKind.Downloaded && OwnArt.picture(game.md5) != null) OwnArt.use(getApplication(), game.md5, own = false)
        val again = kind == com.joeysretro.joey64.launcher.data.ArtKind.Downloaded && !hasDownloaded(game) && settings.settings.first().downloadBoxArt
        withContext(Dispatchers.IO) {
            if (again) db.forgetArt(game.id) else db.chooseArt(game.id, kind)
            // Away from a chosen picture: there's no way back to it but picking it again, so it goes, here and in the
            // data folder, or a new install on the folder would bring it back as the game's cover.
            if (kind != com.joeysretro.joey64.launcher.data.ArtKind.Custom) boxArt.dropCustom(game.md5)
        }
        _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
        if (again) fetchArt(newGames = false, automatic = false)
    }

    /** Box art, From your folder: its picture again, in place of a chosen one, a downloaded one or none. */
    suspend fun chooseOwnArt(game: LibraryGame): Boolean {
        // The last scan and the cached tile can both predate removal of the card.
        val folder = OwnArt.state ?: return false
        val readable = withContext(Dispatchers.IO) {
            folder.canChoose(game.md5) { picture ->
                com.joeysretro.joey64.launcher.boxart.CoverImages.canDecode { OwnArt.open(getApplication(), picture) }
            }
        }
        if (!readable || OwnArt.state !== folder) return false
        OwnArt.use(getApplication(), game.md5, own = true)
        withContext(Dispatchers.IO) { db.forgetArt(game.id); boxArt.dropCustom(game.md5) }
        com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
        _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
        return true
    }

    /** Change box art › Choose image: [image] (a picked document) becomes the game's cover. */
    suspend fun chooseImage(game: LibraryGame, image: Uri): Boolean = chooseImage(game.id, game.md5, game.title, image)

    /** As above, for a row of Games without a picture. */
    suspend fun chooseImage(game: com.joeysretro.joey64.launcher.data.ShownFile, image: Uri): Boolean {
        val id = withContext(Dispatchers.IO) { db.artOfGames(setOf(game.md5)).firstOrNull()?.gameId } ?: return false
        return chooseImage(id, game.md5, game.title, image)
    }

    private suspend fun chooseImage(id: Long, md5: String, title: String, image: Uri): Boolean {
        val ok = withContext(Dispatchers.IO) {
            try { boxArt.saveCustom(md5, image); db.chooseArt(id, com.joeysretro.joey64.launcher.data.ArtKind.Custom); true }
            catch (e: Exception) { JLog.w(TAG, "can't use that image for $title" + "\n" + Log.getStackTraceString(e)); false }
        }
        if (ok) {
            // Picking another custom picture can leave the entire library row unchanged.
            com.joeysretro.joey64.launcher.boxart.CoverImages.changed()
            _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
        }
        return ok
    }

    // Play time (Details): from the launcher starting a game to the launcher being back in front.
    // Counted in uptime, which stops while the device sleeps, so a game left paused with the
    // screen off doesn't count. Kept in prefs: the launcher's process can be gone by then.
    private val plays get() = getApplication<Application>().getSharedPreferences("plays", android.content.Context.MODE_PRIVATE)

    private fun started(game: LibraryGame) {
        plays.edit().putLong("game", game.id).putLong("uptime", android.os.SystemClock.uptimeMillis())
            .putLong("wall", System.currentTimeMillis()).putString("md5", game.md5).apply()
    }

    // The start [hiddenBehindGame] already moved (its uptime), so it moves once (LauncherActivity and the grid both call it).
    private var movedPlay = -1L

    /**
     * The launcher went behind a game it started: the game takes its place as played now ([_playing]) while the library
     * is hidden, and its id is returned. The play's real end and length are written on return ([resumed]).
     */
    fun hiddenBehindGame(): Long? {
        tidy?.cancel()
        val p = plays
        if (!p.contains("game")) return null
        val up = p.getLong("uptime", 0)
        val id = p.getLong("game", 0)
        if (up != movedPlay) { movedPlay = up; _playing.value = id to System.currentTimeMillis() }
        return id
    }

    /**
     * The play of [id] is written ([games], the library as read after it) or won't be (null: a restart lost its length):
     * [_playing] lets go of it, so a play under a second or never written doesn't stay first (audit 2026-12-06).
     */
    private fun playWritten(id: Long, games: List<LibraryGame>?) {
        if (games != null) _all.value = games
        _playing.update { if (it?.first == id) null else it }
    }

    /** [l] as the library shows it with the game just started counted as played ([_playing]). */
    fun withPlaying(l: List<LibraryGame>): List<LibraryGame> = withPlay(l, _playing.value)

    // ---- Continue and the recovery state (plan, Phase 3) ---------------------------------------------

    /**
     * A recovery state left by a game that didn't quit cleanly, and how long before the close it was written.
     * [leftAt] > 0: the game was closed in the background, this is when it was left (and saved).
     */
    data class RecoveryOffer(val game: LibraryGame, val minutesBefore: Int, val saveName: String = "", val savedAt: Long = 0L, val leftAt: Long = 0L)
    private val _recovery = MutableStateFlow<RecoveryOffer?>(null)
    /** "Joey64 closed while you were playing" (problem screen, 2026-11-05), or "<game> was closed in the background". */
    val recovery: StateFlow<RecoveryOffer?> = _recovery

    /** Looks again for a recovery state; each time the launcher comes to the front. */
    private fun checkStates(afterGame: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            // The library is in front before the game has finished closing.
            if (afterGame) for (i in 0 until 60) { if (!com.joeysretro.joey64.MainActivity.gameRunning) break; kotlinx.coroutines.delay(250) }
            // A clean quit's recovery state goes as the game screen closes or, with a quit save, once that is in: looked for sooner, it read as a crash.
            if (afterGame) withContext(Dispatchers.Main) { }
            GameStates.awaitWrites(null, GameStates.WRITE_WAIT_MS)
            if (com.joeysretro.joey64.MainActivity.gameRunning) return@launch
            var waits = false
            // A crash can flush SRAM even with recovery states disabled. Check working copies on IO
            // before deciding whether there is a recovery card to show.
            try { com.joeysretro.joey64.launcher.storage.SrmSync.pushAll(app).also { waits = !it } } catch (e: Exception) { waits = true; JLog.e(TAG, "recovery: can't push the saves: $e") }
            // Shared with RetroArch: what was played there since comes in, once this play's own saves are out.
            com.joeysretro.joey64.launcher.storage.RetroArchShare.check(app)
            // Quit saves the data folder couldn't take: it may be back while this process lived on.
            GameStates.commitAllLater(app)
            val lost = dataLostNow()
            val ask = dataAsk.now(lost != null, afterGame, waits || (lost != null && GameStates.waiting(app).isNotEmpty()))
            try { checkRecovery(app) } finally {
                // One before a game is that start's own question: it stays.
                _dataLost.update { up -> if (up?.game != null) up else if (ask) lost else if (lost == null) null else up }
                if (lost != null) JLog.w(TAG, "the data folder can't be reached (${lost.why})${if (ask) ", saying so" else ""}")
            }
        }
    }

    private fun checkRecovery(app: Application) {
            // One of a game that isn't in the library (a frontend started it, or its folder was removed) can't be started from
            // here: it waits for the next start from outside, which asks (MainActivity.checkOutsideStart).
            val (r, game) = GameStates.Recovery.toOffer(GameStates.Recovery.all(app)) { db.gameWithFile(it, GameStates::saveNameOf) }
                ?: run { _recovery.value = null; return }
            _recovery.value = RecoveryOffer(game, RecoveryClose.minutesBefore(app, r.saveName, r.playedFrom), r.saveName, r.savedAt,
                if (r.closedInBackground) r.savedAt else 0L)
            InputTrace.mark("recovery card up for ${game.title} (Continue focused)")
    }

    // ---- The data folder can't be reached ------------------------------------------------------------

    /**
     * [path]: "Internal storage › Joey64". [game], [name] and [intent]: a game about to start with no save of its own in
     * Joey64. Not a data class: an answer that comes late is for the popup it was asked from and no other.
     */
    class DataLost(val why: DataFolderLost.Why, val path: String, val tree: String, val game: LibraryGame? = null, val name: String = "", val intent: Intent? = null) {
        fun before(game: LibraryGame?, name: String, intent: Intent?) = DataLost(why, path, tree, game, name, intent)
    }
    private val _dataLost = MutableStateFlow<DataLost?>(null)
    /** The Can't reach your data folder popup, or null. */
    val dataLost: StateFlow<DataLost?> = _dataLost
    private val dataAsk = DataFolderLost.Ask()
    /** The popup whose Try again or Choose the folder again is at work. */
    private var dataBusy: DataLost? = null
    private var dataJob: Job? = null
    /** It is a picked folder's move: a second pick meanwhile waits for nothing and changes nothing. */
    private var dataMoving = false

    /** Blocks: off the main thread. */
    private fun dataLostNow(): DataLost? {
        val app = getApplication<Application>()
        val tree = com.joeysretro.joey64.launcher.storage.DataFolders.treeUri(app) ?: return null
        val why = DataFolderLost.now(app, tree) ?: return null
        return DataLost(why, DataFolderLost.path(app, com.joeysretro.joey64.launcher.text.ContextWords(app), tree), tree)
    }

    /** True when [game] would start without a save that may be in the folder: the popup asks, and [intent] waits for its answer. */
    private suspend fun askBeforeGame(game: LibraryGame, intent: Intent, read: com.joeysretro.joey64.GameRead): Boolean {
        val lost = withContext(Dispatchers.IO) {
            val app = getApplication<Application>()
            val lost = dataLostNow() ?: return@withContext null
            val name = intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_SOURCE_NAME)?.let(GameStates::saveNameOf) ?: return@withContext null
            val sync = com.joeysretro.joey64.launcher.storage.SrmSync
            val files = sync.names(name).map { java.io.File(sync.workDir(app), it).length() }
            lost.takeIf { DataFolderLost.startsWithout(files, name in GameStates.waiting(app)) }
        } ?: return false
        JLog.w(TAG, "${game.title}: the data folder can't be reached (${lost.why}) and Joey64 has no save of it: asking")
        val s = settings.settings.first()
        read.check()
        _dataLost.value = lost.before(game, com.joeysretro.joey64.launcher.library.LibraryArrange.title(game, s.nameStyle, s.tidyNames), intent)
        return true
    }

    /** B: in the library as Not now; before a game it doesn't start. */
    fun dataLostClosed() { _dataLost.value = null }

    /** The last button: Not now, or Play anyway. */
    fun dataLostCarryOn(start: (Intent) -> Unit) {
        val ask = _dataLost.value ?: return
        _dataLost.value = null
        if (ask.game != null && ask.intent != null) { JLog.i(TAG, "${ask.game.title}: played anyway"); startAfter(ask, start) }
    }

    /** Try again: what waits goes in when the folder is back, and a game that waited starts; else the popup stays, with today's reason. */
    fun dataLostTryAgain(start: (Intent) -> Unit) = dataLostWork { ask ->
        val lost = withContext(Dispatchers.IO) { dataLostNow() }
        if (lost != null) { JLog.i(TAG, "the data folder still can't be reached (${lost.why})"); dataStill(ask, lost); return@dataLostWork }
        withContext(Dispatchers.IO) { com.joeysretro.joey64.launcher.storage.DataFolderMove.sendWaiting(getApplication()) }
        dataBack(ask, start)
    }

    /** Choose the folder again: as Settings › Saves › Data folder; a pick that can't be used leaves the popup up. */
    fun dataLostChosen(uri: Uri, start: (Intent) -> Unit) = dataLostWork(picked = true) { ask ->
        val move = com.joeysretro.joey64.launcher.storage.DataFolderMove
        if (!move.start(getApplication(), uri.toString())) return@dataLostWork
        move.state.first { it is com.joeysretro.joey64.launcher.storage.DataFolderMove.State.Done }
        val outcome = move.take()?.outcome
        val lost = withContext(Dispatchers.IO) { dataLostNow() }
        JLog.i(TAG, "data folder chosen again: ${outcome?.javaClass?.simpleName}, ${lost?.why ?: "reached"}")
        if (lost != null) dataStill(ask, lost) else dataBack(ask, start)
    }

    /** [picked]: a folder just chosen goes ahead of a Try again still waiting on the old one, whose answer no longer counts. */
    private fun dataLostWork(picked: Boolean = false, work: suspend (DataLost) -> Unit) {
        val ask = _dataLost.value ?: return
        if (dataBusy === ask) { if (picked && !dataMoving) dataJob?.cancel() else return }
        dataBusy = ask; dataMoving = picked
        viewModelScope.launch {
            // Set in here: the work can be over before launch returns.
            val mine = coroutineContext[Job]
            dataJob = mine
            try { work(ask) } finally { if (dataJob === mine) { dataBusy = null; dataJob = null } }
        }
    }

    private fun dataStill(ask: DataLost, lost: DataLost) {
        if (_dataLost.value === ask) _dataLost.value = lost.before(ask.game, ask.name, ask.intent)
    }

    private fun dataBack(ask: DataLost, start: (Intent) -> Unit) {
        JLog.i(TAG, "the data folder is back: ${ask.path}")
        // Closed or played anyway meanwhile, or another game's question is up: nothing starts from here.
        if (_dataLost.value !== ask) return
        _dataLost.value = null
        if (ask.game != null && ask.intent != null) startAfter(ask, start)
    }

    private fun startAfter(ask: DataLost, start: (Intent) -> Unit) {
        val game = ask.game ?: return; val intent = ask.intent ?: return
        viewModelScope.launch { if (!askForBios(game, intent)) go(game, intent, start) }
    }

    /**
     * The recovery popup's answer: Continue (true) starts the game from the recovery state; Delete it (false) drops
     * it; Not now and B (null) keep it on the Saves page and don't ask about that one again.
     */
    fun recoveryAnswered(carryOn: Boolean?, start: (Intent) -> Unit) {
        val offer = _recovery.value ?: return
        _recovery.value = null
        if (carryOn == true) { playWith(offer.game, com.joeysretro.joey64.MainActivity.STATE_RECOVERY, false, offer.saveName, start); return }
        viewModelScope.launch(Dispatchers.IO) {
            if (carryOn == null) GameStates.Recovery.notNow(getApplication(), offer.saveName, offer.savedAt)
            else GameStates.Recovery.clear(getApplication(), offer.saveName)
        }
    }

    /** Settings › Saves › Continue on Play is Ask, and [game] has a quit save from [quitAt]. */
    /**
     * Play's "Pick where to start" (E4 2026-11-11, contplay_mock.png): the game's states, Where you quit
     * (Auto) first, then the older quit saves, then the slots, each with its picture.
     */
    data class AskContinue(val game: LibraryGame, val states: List<com.joeysretro.joey64.states.GameStates.SlotFile>,
        /** The row focus lands on: the slot a card over the popup was opened from (null: the first). */
        val focus: Int? = null)
    private val _askContinue = MutableStateFlow<AskContinue?>(null)
    /**
     * A state request to put to the player (StateRequests.check after a session): the popup waits on a design, so
     * nothing shows this yet. [stateAnswered] takes the answer.
     */
    private val _askState = MutableStateFlow<com.joeysretro.joey64.staterequest.StateRequests.Ask?>(null)
    val askState: StateFlow<com.joeysretro.joey64.staterequest.StateRequests.Ask?> = _askState

    /**
     * Debug (SHOW state-ask, state-ask-problem): the popup for the first library game with made-up wanted data and a
     * state path that doesn't exist, so Yes queues nothing (the thank-you note still shows).
     */
    fun debugAskState(problem: Boolean) {
        val g = _all.value?.firstOrNull() ?: return
        val w = if (problem) com.joeysretro.joey64.staterequest.StateRequests.Wanted(g.md5.lowercase(), com.joeysretro.joey64.staterequest.StateRequests.Kind.Problem, "Some players see a black screen in the second level", g.title, "problem")
            else com.joeysretro.joey64.staterequest.StateRequests.Wanted(g.md5.lowercase(), com.joeysretro.joey64.staterequest.StateRequests.Kind.Gameplay, "A save state while playing", g.title, "widescreen")
        _askState.value = com.joeysretro.joey64.staterequest.StateRequests.Ask(w, com.joeysretro.joey64.staterequest.StateRequests.RingEntry("/nonexistent/debug.raw", System.currentTimeMillis(), true, 720))
    }

    fun stateAnswered(answer: com.joeysretro.joey64.staterequest.StateRequests.Answer) {
        val ask = _askState.value ?: return
        _askState.value = null
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val saveName = _all.value?.firstOrNull { it.md5.equals(ask.wanted.md5, ignoreCase = true) }?.let { launcher.saveNameFor(it) }
            if (com.joeysretro.joey64.staterequest.StateRequests.answer(app, ask, answer, saveName)) {
                // "Thanks! The save state is on its way." at the bottom for 3 s (mockup 2026-11-12, screen 6).
                _libraryNote.value = words().let { w -> LibraryNote(w.get(com.joeysretro.joey64.R.string.library_note_save_state), w.get(com.joeysretro.joey64.R.string.library_note_state_thanks)) }
                com.joeysretro.joey64.staterequest.StateUpload.maybeSend(app)
            }
        }
    }

    /** "You quit this game 2 hours ago. Go on from there?" (Saves mockup 2026-11-07, screen 4). */
    val askContinue: StateFlow<AskContinue?> = _askContinue

    /**
     * Play in the library or Search: Settings › Saves › Continue on Play says whether a game with a
     * quit save starts from the beginning (Never), goes on from it (Always) or asks ([askContinue]).
     */
    fun playAsked(game: LibraryGame, start: (Intent) -> Unit) {
        if (game.id in _greyed.value) { askAboutFolderOf(game); return }
        if (starting) return
        viewModelScope.launch {
            val app = getApplication<Application>()
            val opts = withContext(Dispatchers.IO) { com.joeysretro.joey64.saves.SavesStore(app).read() }
            val how = opts.continueOnPlay
            val states = if (how == com.joeysretro.joey64.saves.ContinueOnPlay.Never) emptyList()
                else withContext(Dispatchers.IO) { launcher.saveNameFor(game)?.let { carryOnStates(GameStates(app, it).slotFiles()) }.orEmpty() }
            when {
                // No states at all: Play starts at once (E4 screen 4).
                states.isEmpty() -> play(game, null, start)
                how == com.joeysretro.joey64.saves.ContinueOnPlay.Always -> {
                    val slot = alwaysSlot(states, opts.continueFrom)
                    JLog.i(TAG, "Continue on Play (Always, from ${opts.continueFrom.name}): ${slot?.let { "slot $it" } ?: "no state, fresh"}")
                    when {
                        slot == null -> play(game, null, start)
                        slot == StateSlots.AUTO -> play(game, com.joeysretro.joey64.MainActivity.STATE_AUTO, start)
                        // A manual state with Hardcore wanted asks "Play from this state?" as the popup's pick does.
                        com.joeysretro.joey64.achievements.RaHardcore.wanted(app) -> _askHardcoreState.value = AskHardcoreState(AskContinue(game, states), slot, null)
                        else -> play(game, com.joeysretro.joey64.MainActivity.STATE_SLOT + slot, start)
                    }
                }
                else -> _askContinue.value = AskContinue(game, states)
            }
        }
    }

    /**
     * The popup's answer: a state's slot, [FRESH] (Start fresh; the states stay), or null (B: nothing starts).
     * [always] (Y, Always do this, on Where you quit or Start fresh): Continue on Play becomes Always / Never and the
     * game opens with the line saying so.
     */
    fun continueAnswered(slot: Int?, always: Boolean = false, start: (Intent) -> Unit) {
        val ask = _askContinue.value ?: return
        _askContinue.value = null
        if (slot == null) return
        val app = getApplication<Application>()
        val note = if (always) {
            val store = com.joeysretro.joey64.saves.SavesStore(app)
            val to = if (slot == FRESH) com.joeysretro.joey64.saves.ContinueOnPlay.Never else com.joeysretro.joey64.saves.ContinueOnPlay.Always
            store.save(store.read().alwaysFromPlay(fresh = slot == FRESH))
            JLog.i(TAG, "Continue on Play set to ${to.name} from Play's popup")
            app.getString(if (slot == FRESH) com.joeysretro.joey64.R.string.ingame_playnote_fresh else com.joeysretro.joey64.R.string.ingame_playnote_auto)
        } else null
        val load = when (slot) {
            FRESH -> null
            StateSlots.AUTO -> com.joeysretro.joey64.MainActivity.STATE_AUTO
            else -> com.joeysretro.joey64.MainActivity.STATE_SLOT + slot
        }
        // A slot with Hardcore wanted: "Play from this state?" takes the popup's place (part B mockup 2026-11-16,
        // screen 5). The auto save state is Continue, which starts fresh in Hardcore without asking (2026-11-04).
        if (slot != FRESH && slot != StateSlots.AUTO && com.joeysretro.joey64.achievements.RaHardcore.wanted(app)) {
            _askHardcoreState.value = AskHardcoreState(ask, slot, note)
            return
        }
        play(ask.game, load) { intent -> start(if (note != null) intent.putExtra(com.joeysretro.joey64.MainActivity.EXTRA_PLAY_NOTE, note) else intent) }
    }

    /** "Play from this state?" for Play's state popup: [ask] to go back to on Cancel, the [slot] picked. */
    data class AskHardcoreState(val ask: AskContinue, val slot: Int, val note: String?)
    private val _askHardcoreState = MutableStateFlow<AskHardcoreState?>(null)
    val askHardcoreState: StateFlow<AskHardcoreState?> = _askHardcoreState

    /** The card's answer: Casual loads the slot for this play, Fresh starts from power-on in Hardcore, null goes back. */
    fun hardcoreStateAnswered(how: com.joeysretro.joey64.launcher.screens.HardcoreStart?, start: (Intent) -> Unit) {
        val a = _askHardcoreState.value ?: return
        _askHardcoreState.value = null
        val note = a.note
        val go: (Intent) -> Unit = { intent -> start(if (note != null) intent.putExtra(com.joeysretro.joey64.MainActivity.EXTRA_PLAY_NOTE, note) else intent) }
        when (how) {
            // Cancel: back to the popup, focus on the slot the card came from (popups F2).
            null -> _askContinue.value = a.ask.copy(focus = a.slot)
            com.joeysretro.joey64.launcher.screens.HardcoreStart.Casual ->
                playWith(a.ask.game, com.joeysretro.joey64.MainActivity.STATE_SLOT + a.slot, true, start = go)
            com.joeysretro.joey64.launcher.screens.HardcoreStart.Fresh -> play(a.ask.game, null, start = go)
        }
    }

    // ---- reports (reports mockup, version A, 2026-11-08) ---------------------------------

    private val _askReports = MutableStateFlow(false)
    /** "Help make Joey64 better?": once, when the library first shows (2026-11-11; it was the first time a game
     *  ended). Set at every launcher resume until answered; LibraryScreen shows it only once setup is done. */
    val askReports: StateFlow<Boolean> = _askReports

    /** The question's answer: Send reports (true) or No thanks (false; B too). Never asked again. */
    fun reportsAnswered(on: Boolean) {
        _askReports.value = false
        val app = getApplication<Application>()
        com.joeysretro.joey64.reports.ReportPrefs.setOn(app, on)
        if (on) com.joeysretro.joey64.reports.ReportSender.startCrashDelivery(app)
        JLog.i(TAG, "reports: ${if (on) "on" else "off"} (the library's question)")
    }

    /** Debug builds (SHOW reports-ask / reports-send): the question now; a report now, even if one went today. */
    fun debugAskReports() { _askReports.value = true }
    fun debugSendReports() { viewModelScope.launch { com.joeysretro.joey64.reports.ReportSender.maybeSend(getApplication(), force = true) } }

    /** The launcher is in front again: a game it started has ended. Reports: today's goes now, if it hasn't. */
    fun resumed() {
        loadingCovered()
        tidyCovers()
        val app = getApplication<Application>()
        viewModelScope.launch { com.joeysretro.joey64.reports.ReportSender.maybeSend(app) }
        // State requests: what players said Yes to goes now; a game just played may have something to ask.
        val playedMd5 = plays.getString("md5", null)
        viewModelScope.launch(Dispatchers.IO) { com.joeysretro.joey64.launcher.storage.SaveFormats.run { look(app); carryOn(app) }; com.joeysretro.joey64.sync.SyncCenter.resumed(app) }
        viewModelScope.launch(Dispatchers.IO) {
            // Problems sent from the pause menu without a connection.
            com.joeysretro.joey64.reports.ProblemReports.sendWaiting(app)
            com.joeysretro.joey64.staterequest.StateUpload.maybeSend(app)
            // The wanted list kept (looked at again every 15 minutes, DataFeed) before any play, so a wanted game's first start already gets the
            // ring: it was only read after a play, so the first play after install never had one.
            if (com.joeysretro.joey64.staterequest.StateRequests.asking(app)) com.joeysretro.joey64.staterequest.StateRequests.wanted(app)
            if (playedMd5 != null) _askState.value = com.joeysretro.joey64.staterequest.StateRequests.check(app, playedMd5)
            // Rings no ask will use (answered, off the list, a session that crashed): ~84 MB each (code audit 4, C-M1).
            com.joeysretro.joey64.staterequest.StateRequests.sweep(app)
            // The players' reports' fastest drivers per GPU, looked at again every 15 minutes (DataFeed) (drvspeed mockup 2026-11-15, screen 4)
            com.joeysretro.joey64.GpuOrder.refresh(app)
            // Per-GPU switch changes from joey64-data (GpuSwitches), on the same 15-minute look
            com.joeysretro.joey64.GpuSwitches.refresh(app)
            // Games an interpolation engine can't fill, the same way
            com.joeysretro.joey64.video.InterpList.refresh(app)
        }
        if (!com.joeysretro.joey64.reports.ReportPrefs.asked(app)) _askReports.value = true
        val p = plays
        if (!p.contains("game")) { checkStates(); return }
        val id = p.getLong("game", 0); val up = p.getLong("uptime", 0); val wall = p.getLong("wall", 0)
        p.edit().clear().apply()
        val ms = android.os.SystemClock.uptimeMillis() - up
        // Negative: the device restarted since (uptime begins again), so the length isn't known.
        if (ms <= 0) { playWritten(id, null); checkStates(afterGame = true); return }
        viewModelScope.launch(Dispatchers.IO) {
            db.recordPlay(id, wall, ms / 1000)
            JLog.i(TAG, "played game $id for ${ms / 1000} s")
            // The list takes the play as written (and earlier ones the list hadn't read yet), then drops [_playing]'s.
            playWritten(id, db.libraryGames())
            // After the play is recorded: Continue is the game just played.
            checkStates(afterGame = true)
        }
    }

    /** Settings › Library: how many games each ROM folder (tree URI) holds. */
    suspend fun folderCounts(): Map<String, Int> = withContext(Dispatchers.IO) { db.gamesPerFolder() }

    /** How many games leave the library when [tree] is removed (games another folder has stay). */
    suspend fun gamesOnlyIn(tree: String): Int = withContext(Dispatchers.IO) { db.gamesOnlyIn(tree) }

    /**
     * Settings › Library › Remove: the folder's files leave the library (a read under way stops
     * first, so it can't put them back). The games' own rows (play time, favourites, collections)
     * stay, and the folder's files find them again if it comes back.
     */
    fun removeFolder(tree: String) {
        val reading = scan
        viewModelScope.launch {
            // Waits for the files being read to finish (code audit 3, M2: a cancel alone let them write their rows
            // after the folder's were removed, and its games stayed in the grid for good, never playable).
            reading?.cancelAndJoin()
            _all.value = withContext(Dispatchers.IO) { db.forgetFolder(tree); db.libraryGames() }
        }
    }

    /**
     * The folders the last read covered: a folder added (or removed) is read whatever Look for new games says. Kept in
     * prefs "library_read" once a read ends (settings audit 2026-12-10, L1: in memory only, every new process read
     * every folder, so Only when I ask and Once a day read at each cold start); a read cut off by the process ending
     * isn't kept, so the next start reads again.
     */
    private var readFolders: Set<Uri>? = readPrefs().getStringSet(READ_FOLDERS, null)?.mapTo(HashSet()) { Uri.parse(it) }

    private fun readPrefs() = getApplication<Application>().getSharedPreferences("library_read", android.content.Context.MODE_PRIVATE)

    /**
     * The launcher is in front: reads the folders as Settings › Library › Look for new games says (When
     * Joey64 starts: every time, as before; Once a day: the first time each day; Only when I ask: never),
     * and always when the folders changed since the last read.
     */
    fun autoRefresh(asked: List<Uri>) {
        viewModelScope.launch {
            var folders = asked
            // Folders added or removed while a read runs (first run's Back to ROMs, a folder added mid-read) wait for it
            // and are read after: refresh refuses while one is under way, and the new folder waited for the next resume.
            // After the wait the folders are the settings' as they are then, so an older call can't read a removed one.
            val running = scan?.takeIf { it.isActive }
            if (running != null && readFolders != folders.toSet()) {
                running.join()
                folders = settings.settings.first().romFolders.map { Uri.parse(it) }
                if (folders.isEmpty()) return@launch
            }
            val s = settings.settings.first()
            val today = java.time.LocalDate.now().toEpochDay()
            val changed = readFolders != folders.toSet()
            if (!changed && !LibraryArrange.lookNow(s.lookFor, s.lastLookDay, today)) {
                // No read now, so no run after one: a run that stopped (ScreenScraper busy or out of quota, no network, the
                // launcher closed) carries on here, not at the next read, which Once a day / Only when I ask may leave for
                // days (box-art audit 2026-11-22). After a busy answer it waits [ART_BUSY_WAIT_MS] first.
                if (android.os.SystemClock.elapsedRealtime() >= artRetryAt) fetchArt(newGames = false)
                return@launch
            }
            val daily = s.lookFor == com.joeysretro.joey64.launcher.library.LookFor.Daily
            refresh(folders, automatic = true, dailyDay = today.takeIf { daily })
        }
    }

    private val _looking = MutableStateFlow(false)
    /** A read is under way (Look now's row: "Looking…" until files are being read, then [reading]'s count). */
    val looking: StateFlow<Boolean> = _looking

    private val _lookResult = MutableStateFlow<String?>(null)
    /** Look now's outcome on its row once the read ends: "Up to date", "3 new games", "1 game gone". Null while none. */
    val lookResult: StateFlow<String?> = _lookResult
    fun clearLookResult() { _lookResult.value = null }

    /** Settings › Library › Look now: reads the folders now, and says how it went ([lookResult]). */
    fun lookNow(folders: List<Uri>) {
        _lookResult.value = null
        val before = _all.value?.size
        if (!refresh(folders, automatic = false, everything = true)) return
        val job = scan ?: return
        viewModelScope.launch {
            job.join()
            val n = (_all.value?.size ?: 0) - (before ?: 0)
            val w = words()
            _lookResult.value = when {
                before == null || n == 0 -> w.get(com.joeysretro.joey64.R.string.library_look_up_to_date)
                n > 0 -> w.plural(com.joeysretro.joey64.R.plurals.library_look_new, n, n)
                else -> w.plural(com.joeysretro.joey64.R.plurals.library_look_gone, -n, -n)
            }
        }
    }

    /** Brings the library up to date with [folders]: quick when nothing changed (sizes and dates only). False: one is already under way. */
    fun refresh(folders: List<Uri>): Boolean = refresh(folders, automatic = false)

    private fun refresh(folders: List<Uri>, automatic: Boolean, dailyDay: Long? = null, everything: Boolean = false): Boolean {
        if (scan?.isActive == true || folders.isEmpty()) return false
        readFolders = folders.toSet()
        _looking.value = true
        scan = viewModelScope.launch {
            var newGames = false
            var tally: com.joeysretro.joey64.launcher.library.ReadTally? = null
            // The bytes of the files being read, twice a second: a big one says nothing until its end otherwise.
            val bytes = launch {
                while (true) {
                    kotlinx.coroutines.delay(500)
                    val n = tally?.done ?: continue
                    _reading.update { it?.copy(doneBytes = maxOf(n, it.doneBytes)) }
                }
            }
            try {
                LibraryReads.running.value = true
                // Files of folders that are no ROM folder any more go first (code audit 3, M2): one a removed folder's
                // read left behind, or one from before that fix, would keep its game in the grid with nothing to play.
                val keep = settings.settings.first().romFolders.toSet() + folders.map { it.toString() }
                withContext(Dispatchers.IO) { db.forgetFoldersBut(keep) }.let { if (it > 0) JLog.i(TAG, "library: $it files of folders no longer listed removed") }
                val started = android.os.SystemClock.elapsedRealtime()
                LibraryReads.runScan(dailyDay, { settings.setLastLookDay(it) }) {
                    val result = scanner.scan(folders, everything, { tally = it }) { done, total ->
                        _reading.value = Progress(done, total, started, tally?.done ?: 0, tally?.total ?: 0)
                        // New games appear as they're read, a few at a time.
                        if (done > 0 && (done % 6 == 0 || done == total)) _all.value = db.libraryGames()
                    }
                    newGames = result.read > 0
                    readPrefs().edit().putStringSet(READ_FOLDERS, folders.mapTo(HashSet()) { it.toString() }).apply()
                    result
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A read stopped for a newer one (Try again, a folder picked again) isn't a failure (queue 2026-12-01: Share
                // logs read "library read failed" with a JobCancellationException).
                JLog.i(TAG, "library read stopped for a newer one")
                throw e
            } catch (e: Exception) {
                JLog.w(TAG, "library read failed" + "\n" + Log.getStackTraceString(e))
            } finally {
                bytes.cancel()
                _reading.value = null
                _looking.value = false
                LibraryReads.running.value = false
                _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
            }
            lookAtOwnArt()
            fetchArt(newGames, automatic)
            fetchCheats()
            fetchAchievements(afterScan = true)
            checkQuick()
        }
        return true
    }

    private var checking: Job? = null

    /** After a scan of slow storage: the games it told from pieces of their files, read whole now (LibraryScanner.checkQuick). */
    private fun checkQuick() {
        if (checking?.isActive == true) return
        checking = viewModelScope.launch {
            try {
                if (scanner.checkQuick { starting } > 0) { _all.value = withContext(Dispatchers.IO) { db.libraryGames() }; lookAtOwnArt(); fetchArt(newGames = true) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                JLog.w(TAG, "library check failed: $e")
            }
        }
    }

    private val cheatLists = com.joeysretro.joey64.cheats.CheatLists(app)
    private var cheats: Job? = null

    /** The scan's pass for cheats (plan: "cheats come in the same pass"): every game's lists, when Download cheats is on. */
    private suspend fun fetchCheats() {
        if (cheats?.isActive == true) return
        if (!settings.settings.first().downloadCheats) return
        val keys = _all.value.orEmpty().mapNotNull { g -> com.joeysretro.joey64.cheats.CheatLogic.keys(g.headerKey).takeIf { it.isNotEmpty() } }
        if (keys.isEmpty()) return
        // The pass may have fetched a new index: the Has widescreen / Has 60 fps filters read it again.
        cheats = viewModelScope.launch { cheatLists.prefetch(keys); reloadCollections() }
    }

    private val _cheatsFor = MutableStateFlow<com.joeysretro.joey64.launcher.screens.CheatsGame?>(null)
    /** The game whose Cheats page is open in the library's place (a game's options › Cheats), or null. */
    val cheatsFor: StateFlow<com.joeysretro.joey64.launcher.screens.CheatsGame?> = _cheatsFor

    /**
     * [failed] runs when the game has no readable file. On success the options popup isn't closed by hand: the library
     * leaves for the page and takes the popup with it in the same frame (B1, B2: closing it first showed the bare
     * library for a frame, as the page's StateFlow reaches the screen a frame after the popup's own state).
     */
    fun openCheats(game: LibraryGame, failed: () -> Unit = {}) {
        pageFrom = null
        viewModelScope.launch {
            // Named like the game's save, so the game finds them; a game with no readable file has no save name to file them under.
            val saveName = withContext(Dispatchers.IO) { launcher.saveNameFor(game) } ?: run {
                JLog.e(TAG, "cheats: no readable file for ${game.title}"); failed(); return@launch
            }
            _cheatsFor.value = com.joeysretro.joey64.launcher.screens.CheatsGame(game.shown, saveName,
                com.joeysretro.joey64.cheats.CheatLogic.keys(game.headerKey))
        }
    }

    /** [back]: B on the page (A8: the options open again if they opened it); false when the bar or a game closes it. */
    fun closeCheats(back: Boolean = false) { _cheatsFor.value = null; pageClosed(back) }

    /**
     * A8 (B goes back to where you were): the game and the options row a game's page was opened from, so B on the page
     * opens the options again on that row (Thor 2026-11-12: Game settings' B landed on the tile, the options gone). Set
     * by the options right after they open the page ([openedFromOptions]); every open clears it first, so a page opened
     * another way goes back as before. Only B (the close functions' `back`) hands it on: leaving by the bar doesn't.
     */
    private var pageFrom: Pair<Long, String>? = null
    private var optionsBack: Pair<Long, String>? = null
    fun openedFromOptions(gameId: Long, row: String) { pageFrom = gameId to row }
    /** The game and row to open the options on, once; null when the page wasn't opened from them. */
    fun takeOptionsBack(): Pair<Long, String>? = optionsBack.also { optionsBack = null }
    private fun pageClosed(back: Boolean) { optionsBack = pageFrom.takeIf { back }; pageFrom = null }
    /** Whether B on the open page goes back to the options (the launcher then holds the page's picture, below). */
    fun backGoesToOptions() = pageFrom != null

    /**
     * Run once the options opened again after a page have drawn their window: the launcher keeps the page's last
     * picture over the library until then, so the library doesn't show undimmed between the two (Thor 2026-11-12: 2
     * frames, 17 ms, as in B1 and B2).
     */
    var onOptionsDrawn: (() -> Unit)? = null
    fun optionsDrawn() { onOptionsDrawn?.invoke(); onOptionsDrawn = null }

    /**
     * The options' last values (game id, Game settings' label, Saves' counts): the options opened again after a page
     * start with them, so their rows are there in the first frame and focus lands on its row without a jump.
     */
    internal var optionsLabels: Triple<Long, String?, SavesCounts?>? = null

    private val _gameSettingsFor = MutableStateFlow<com.joeysretro.joey64.launcher.gamesettings.GameRef?>(null)
    /** The game whose Game settings page is open in the library's place (a game's options › Game settings), or null. */
    val gameSettingsFor: StateFlow<com.joeysretro.joey64.launcher.gamesettings.GameRef?> = _gameSettingsFor

    /** [failed] as [openCheats]'s. */
    fun openGameSettings(game: LibraryGame, failed: () -> Unit = {}) {
        pageFrom = null
        viewModelScope.launch {
            // The settings files are named like the game's save, as the game reads them.
            val saveName = withContext(Dispatchers.IO) { launcher.saveNameFor(game) } ?: run {
                JLog.e(TAG, "game settings: no readable file for ${game.title}"); failed(); return@launch
            }
            _gameSettingsFor.value = com.joeysretro.joey64.launcher.gamesettings.GameRef(saveName, game.shown)
        }
    }

    fun closeGameSettings(back: Boolean = false) { _gameSettingsFor.value = null; pageClosed(back) }

    private val _savesFor = MutableStateFlow<com.joeysretro.joey64.launcher.screens.SavesGame?>(null)
    /** The game whose Saves page is open in the library's place (a game's options › Saves, mockup 2026-11-08), or null. */
    val savesFor: StateFlow<com.joeysretro.joey64.launcher.screens.SavesGame?> = _savesFor
    private val _screenshotsFor = MutableStateFlow<com.joeysretro.joey64.launcher.screens.SavesGame?>(null)
    /** The game whose Screenshots page is open in the library's place (a game's options › Screenshots), or null. */
    val screenshotsFor: StateFlow<com.joeysretro.joey64.launcher.screens.SavesGame?> = _screenshotsFor

    private fun openWithSaveName(game: LibraryGame, what: String, to: MutableStateFlow<com.joeysretro.joey64.launcher.screens.SavesGame?>,
                                 failed: () -> Unit) {
        pageFrom = null
        viewModelScope.launch {
            // The files are named after the game's save.
            val saveName = withContext(Dispatchers.IO) { launcher.saveNameFor(game) } ?: run {
                JLog.e(TAG, "$what: no readable file for ${game.title}"); failed(); return@launch
            }
            to.value = com.joeysretro.joey64.launcher.screens.SavesGame(game, saveName)
        }
    }

    fun openSaves(game: LibraryGame, failed: () -> Unit = {}) = openWithSaveName(game, "saves", _savesFor, failed)
    fun closeSaves(back: Boolean = false) { _savesFor.value = null; pageClosed(back) }
    fun openScreenshots(game: LibraryGame, failed: () -> Unit = {}) = openWithSaveName(game, "screenshots", _screenshotsFor, failed)
    fun closeScreenshots(back: Boolean = false) { _screenshotsFor.value = null; pageClosed(back) }
    /** Saves' tab row (paksmenu mockup 2026-11-17, screen 2): 0 Saves, 1 Screenshots, the same game. */
    fun savesTab(tab: Int) {
        val g = _savesFor.value ?: _screenshotsFor.value ?: return
        if (tab == 1) { _savesFor.value = null; _screenshotsFor.value = g } else { _screenshotsFor.value = null; _savesFor.value = g }
    }

    /** The options' Saves and Screenshots values: the game's states ("3 states") and its screenshots; null when it has no readable file. */
    // The options' Saves row ("1 save state · 2 screenshots") is worded in GamePopups (savesLabel).
    data class SavesCounts(val states: Int, val screenshots: Int)

    /** The game's save name (what its saves and settings files are named after); null when it has no readable file. */
    suspend fun saveNameOf(game: LibraryGame): String? = withContext(Dispatchers.IO) { launcher.saveNameFor(game) }

    suspend fun savesCounts(game: LibraryGame): SavesCounts? = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        launcher.saveNameFor(game)?.let { name ->
            SavesCounts(com.joeysretro.joey64.saves.SaveManager(app, name).states().size,
                com.joeysretro.joey64.saves.GameScreenshots(app, name).list().size)
        }
    }

    /** The options' Game settings value: "3 changed" or "Global"; null when the game has no readable file. */
    suspend fun gameSettingsLabel(game: LibraryGame): String? = withContext(Dispatchers.IO) {
        launcher.saveNameFor(game)?.let { com.joeysretro.joey64.launcher.gamesettings.GameSettingsModel(getApplication<Application>()).summary(it).label }
    }

    private val _achievementsFor = MutableStateFlow<com.joeysretro.joey64.launcher.screens.AchievementsGame?>(null)
    /** The game whose Achievements page is open in the library's place (a game's options › Achievements), or null. */
    val achievementsFor: StateFlow<com.joeysretro.joey64.launcher.screens.AchievementsGame?> = _achievementsFor

    fun openAchievements(game: LibraryGame) { pageFrom = null; _achievementsFor.value = com.joeysretro.joey64.launcher.screens.AchievementsGame(game.id, game.shown) }
    fun closeAchievements(back: Boolean = false) { _achievementsFor.value = null; pageClosed(back) }

    /**
     * A 64DD disk's Play with no 64DD BIOS in the data folder's bios/ (2026-11-07); [missed]: the last pick had none.
     * [failedStart]: the disk was started and the core shut down (its region's IPL wasn't there, code audit 2): a pick then
     * counts only when bios/ has the Japan IPL every retail disk starts from; with [development] (a development disk,
     * Mario Artist Paint Studio's 1999 beta) only when it has IPL_DEV.n64 or IPL.n64, and the popup says so (2026-12-08).
     */
    data class NeedsBios(val game: LibraryGame, val intent: Intent, val missed: Boolean = false, val failedStart: Boolean = false, val development: Boolean = false)
    private val _needsBios = MutableStateFlow<NeedsBios?>(null)
    /** "This game needs the 64DD BIOS", or null. */
    val needsBios: StateFlow<NeedsBios?> = _needsBios

    /** The folder picked in [needsBios]'s popup: saved when they hold a 64DD BIOS, and then the game starts. */
    fun biosPicked(folder: Uri, start: (Intent) -> Unit) {
        val ask = _needsBios.value ?: return
        viewModelScope.launch {
            val app = getApplication<Application>()
            val ready = withContext(Dispatchers.IO) {
                try { com.joeysretro.joey64.launcher.storage.BiosImport.importFolder(app, folder) } catch (e: Exception) { JLog.e(TAG, "64DD BIOS: $e") }
                if (ask.development) com.joeysretro.joey64.launcher.storage.BiosImport.readyForDevelopment(app)
                else if (ask.failedStart) com.joeysretro.joey64.launcher.storage.BiosImport.readyForRetail(app)
                else com.joeysretro.joey64.launcher.storage.BiosImport.ready(app)
            }
            if (ready) { _needsBios.value = null; go(ask.game, ask.intent, start) } else _needsBios.value = ask.copy(missed = true)
        }
    }

    fun biosCancelled() { _needsBios.value = null }

    /**
     * Play on an add-on 64DD disk (F-Zero X Expansion Kit, Dezaemon DD) whose cartridge, header game [code], isn't in
     * the library (2026-11-07, popup A); [saveName]: the disk's copy that was started; [missed]: the last folder picked didn't have it.
     */
    data class NeedsCart(val game: LibraryGame, val code: String, val loadState: String?, val saveName: String?, val missed: Boolean = false)
    private val _needsCart = MutableStateFlow<NeedsCart?>(null)
    /** "This disk needs F-Zero X (Japan)", or null. */
    val needsCart: StateFlow<NeedsCart?> = _needsCart

    /** Starts [intent], unless it is a disk whose cartridge isn't in the library: then [needsCart] asks for it. */
    private fun go(game: LibraryGame, intent: Intent, start: (Intent) -> Unit) {
        val code = intent.getStringExtra(GameLauncher.EXTRA_NEEDS_CART)
        if (code != null) {
            JLog.i(TAG, "${game.title} needs the $code cartridge, which isn't in the library: asking for it")
            _needsCart.value = NeedsCart(game, code, intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_LOAD_STATE),
                intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_SOURCE_NAME)?.let(GameStates::saveNameOf))
        } else voiceThen(game, intent, start)
    }

    /**
     * Hey You, Pikachu! with no speech model downloaded yet (vrudl mockup 2026-12-01):
     * card 1 ([Phase.Ask]: Download and play, Play without voice), 2 ([Phase.Downloading], [done] bytes so far) and 5
     * ([Phase.Failed], [why]).
     */
    data class NeedsVoice(
        val game: LibraryGame, val intent: Intent, val model: com.joeysretro.joey64.voice.SpeechModels.Model,
        val phase: Phase = Phase.Ask, val done: Long = 0, val why: String? = null,
    ) { enum class Phase { Ask, Downloading, Failed } }
    private val _needsVoice = MutableStateFlow<NeedsVoice?>(null)
    val needsVoice: StateFlow<NeedsVoice?> = _needsVoice
    private var voiceJob: Job? = null

    /** The failed card's line for [e]; null: an IOException outside the download (the storage, most likely). */
    private fun speechWhy(e: com.joeysretro.joey64.voice.SpeechModels.Failed?): String {
        val w = com.joeysretro.joey64.launcher.text.ContextWords(getApplication<Application>())
        if (e == null) return w.get(com.joeysretro.joey64.R.string.speech_failed_storage)
        return if (e.arg != null) w.get(e.res, e.arg) else w.get(e.res)
    }

    /** Starts the game, unless it listens through the Voice Recognition Unit and its speech model isn't here yet. */
    private fun voiceThen(game: LibraryGame, intent: Intent, start: (Intent) -> Unit) {
        val m = com.joeysretro.joey64.voice.SpeechModels.forCode(game.headerId)
        val app = getApplication<Application>()
        if (m == null || m.md5 == null || com.joeysretro.joey64.voice.SpeechModels.ready(app, m)) { startNow(game, intent, start); return }
        JLog.i(TAG, "${game.title}: no ${m.name} speech model yet, asking")
        _needsVoice.value = NeedsVoice(game, intent, m, done = com.joeysretro.joey64.voice.SpeechModels.partBytes(app, m))
    }

    /** Download and play / Try again: downloads the model (on from a kept part), then the game starts. */
    fun voiceDownload(start: (Intent) -> Unit) {
        val ask = _needsVoice.value ?: return
        if (voiceJob?.isActive == true) return
        _needsVoice.value = ask.copy(phase = NeedsVoice.Phase.Downloading, why = null)
        val before = voiceJob   // cancelled, but maybe still checking or unpacking (audit 0.2.12 app 3)
        voiceJob = viewModelScope.launch {
            before?.join()
            val app = getApplication<Application>()
            val failed = withContext(Dispatchers.IO) {
                try {
                    com.joeysretro.joey64.voice.SpeechModels.download(app, ask.model, { have, _ ->
                        // One atomic step (audit 0.2.12 app minor): a read then a write here, on the I/O thread, could
                        // put back a card Cancel had just closed, showing Downloading.
                        _needsVoice.update { cur -> if (cur != null && cur.phase == NeedsVoice.Phase.Downloading) cur.copy(done = have) else cur }
                    }, { isActive })
                    null
                } catch (e: com.joeysretro.joey64.voice.SpeechModels.Failed) {
                    JLog.w(TAG, "${ask.model.name} speech model: ${e.message}${e.cause?.let { " ($it)" } ?: ""}"); speechWhy(e)
                } catch (e: java.io.IOException) {
                    JLog.e(TAG, "${ask.model.name} speech model: $e"); speechWhy(null)
                }
            }
            if (!isActive) return@launch
            if (failed != null) {
                _needsVoice.value = _needsVoice.value?.copy(phase = NeedsVoice.Phase.Failed, why = failed)
            } else if (com.joeysretro.joey64.voice.SpeechModels.ready(app, ask.model)) {
                _needsVoice.value = null
                startNow(ask.game, ask.intent, start)
            }
        }
    }

    /** Play without voice: the game starts with the unit plugged in; the card comes back at the next Play. */
    fun voiceSkipped(start: (Intent) -> Unit) {
        val ask = _needsVoice.value ?: return
        voiceJob?.cancel()
        _needsVoice.value = null
        JLog.i(TAG, "${ask.game.title}: playing without voice")
        startNow(ask.game, ask.intent, start)
    }

    /** B, or Cancel while downloading: back to the library; what was downloaded is kept for the next try. */
    fun voiceCancelled() {
        voiceJob?.cancel()
        _needsVoice.value = null
    }

    /**
     * Options › Speech model's download (spoff mockup 2026-12-06, shots 2 and 4): today's download card, in the
     * options' place, for [model]; [fresh] = Download again (the old copy stays until the new one is whole). No game
     * starts: done, the card goes back to the options.
     */
    data class SpeechDownload(
        val model: com.joeysretro.joey64.voice.SpeechModels.Model, val fresh: Boolean,
        val phase: NeedsVoice.Phase = NeedsVoice.Phase.Downloading, val done: Long = 0, val why: String? = null,
    )
    private val _speechDownload = MutableStateFlow<SpeechDownload?>(null)
    val speechDownload: StateFlow<SpeechDownload?> = _speechDownload
    private var speechJob: Job? = null

    /** Download / Download again / Try again: [onDone] once the model is ready. */
    fun speechModelDownload(m: com.joeysretro.joey64.voice.SpeechModels.Model, fresh: Boolean, onDone: () -> Unit) {
        if (speechJob?.isActive == true) return
        val app = getApplication<Application>()
        val start = if (fresh) 0L else com.joeysretro.joey64.voice.SpeechModels.partBytes(app, m)
        _speechDownload.value = SpeechDownload(m, fresh, done = start)
        val before = speechJob   // cancelled, but maybe still checking or unpacking
        speechJob = viewModelScope.launch {
            before?.join()
            val failed = withContext(Dispatchers.IO) {
                try {
                    val progress = { have: Long, _: Long ->
                        _speechDownload.update { cur -> if (cur != null && cur.phase == NeedsVoice.Phase.Downloading) cur.copy(done = have) else cur }
                    }
                    if (fresh) com.joeysretro.joey64.voice.SpeechModels.downloadFresh(app, m, progress, { isActive })
                    else com.joeysretro.joey64.voice.SpeechModels.download(app, m, progress, { isActive })
                    null
                } catch (e: com.joeysretro.joey64.voice.SpeechModels.Failed) {
                    JLog.w(TAG, "${m.name} speech model: ${e.message}${e.cause?.let { " ($it)" } ?: ""}"); speechWhy(e)
                } catch (e: java.io.IOException) {
                    JLog.e(TAG, "${m.name} speech model: $e"); speechWhy(null)
                }
            }
            if (!isActive) return@launch
            if (failed != null) _speechDownload.value = _speechDownload.value?.copy(phase = NeedsVoice.Phase.Failed, why = failed)
            else { _speechDownload.value = null; onDone() }
        }
    }

    /** Cancel or B on the download card: what came is kept for the next try. */
    fun speechModelCancelled() {
        speechJob?.cancel()
        _speechDownload.value = null
    }

    /** Remove: the model and any kept part go (off the main thread, after any download of it has stopped). */
    fun speechModelRemove(m: com.joeysretro.joey64.voice.SpeechModels.Model, onDone: () -> Unit) {
        val before = speechJob
        before?.cancel()
        _speechDownload.value = null
        viewModelScope.launch {
            before?.join()
            withContext(Dispatchers.IO) { com.joeysretro.joey64.voice.SpeechModels.remove(getApplication(), m) }
            onDone()
        }
    }

    /** A game ready to go: started, unless it's a TV with no controller connected (then [needsController] asks for one). */
    private fun startNow(game: LibraryGame, intent: Intent, start: (Intent) -> Unit) {
        val app = getApplication<Application>()
        if (com.joeysretro.joey64.launcher.layout.Tv.isTv(app) && !com.joeysretro.joey64.launcher.layout.Tv.controllerConnected(app)) {
            JLog.i(TAG, "${game.title}: a TV with no controller connected, asking for one")
            _needsController.value = NeedsController(game, intent)
        } else { InputTrace.beforeStart(game.title); started(game); leaving = true; start(intent) }
    }

    /** Android TV (mockup 2026-11-09, screen 6): Play on a TV with only the remote. */
    data class NeedsController(val game: LibraryGame, val intent: Intent)
    private val _needsController = MutableStateFlow<NeedsController?>(null)
    val needsController: StateFlow<NeedsController?> = _needsController

    /** Not now (or B): nothing starts. */
    fun controllerCancelled() { _needsController.value = null }

    /** A controller is connected while the question is up: the game starts. */
    fun controllerConnected(start: (Intent) -> Unit) {
        val ask = _needsController.value ?: return
        _needsController.value = null
        JLog.i(TAG, "${ask.game.title}: a controller connected, starting")
        started(ask.game); start(ask.intent)
    }

    /**
     * The folder picked in [needsCart]'s popup: read into the library; when it has the cartridge it stays a ROM folder
     * and the disk starts with it, else it is left out again (its grant released) and the popup says so.
     */
    fun cartPicked(folder: Uri, start: (Intent) -> Unit) {
        val ask = _needsCart.value ?: return
        val tree = folder.toString()
        // After a library read already under way (it may be reading this folder's games too).
        val before = scan
        scan = viewModelScope.launch {
            before?.join()
            val app = getApplication<Application>()
            val listed = tree in settings.settings.first().romFolders
            val intent = withContext(Dispatchers.IO) {
                try {
                    if (!listed) RomFolders.keep(app, folder, write = false)
                    scanner.scan(listOf(folder))
                } catch (e: Exception) { JLog.e(TAG, "can't read the picked folder: $e") }
                // The start itself decides: it opens the cartridge's file, where a library row alone can be stale
                // (2026-11-07: a cartridge moved out of a granted folder still counted as found).
                val found = try { launcher.intentFor(ask.game, ask.loadState, saveName = ask.saveName) } catch (e: Exception) { JLog.e(TAG, "can't start ${ask.game.title}: $e"); null }
                    ?.takeIf { it.getStringExtra(GameLauncher.EXTRA_NEEDS_CART) == null }
                if (found != null) {
                    if (!listed) { settings.addRomFolder(tree); JLog.i(TAG, "ROM folder added for the ${ask.code} cartridge") }
                    found
                } else {
                    if (!listed) {
                        db.forgetFolder(tree)
                        RomFolders.releaseIfUnused(app, tree)
                    }
                    null
                }
            }
            _all.value = withContext(Dispatchers.IO) { db.libraryGames() }
            if (intent != null) {
                _needsCart.value = null; startNow(ask.game, intent, start)
            } else _needsCart.value = ask.copy(missed = true)
        }
    }

    fun cartCancelled() { _needsCart.value = null }

    /** Gets [game] ready and hands [start] its intent. One at a time: a second press while a zip unpacks does nothing. */
    /** [casual]: a state the user chose to play in Casual with Hardcore wanted ("Play from this state?"). */
    fun play(game: LibraryGame, loadState: String? = null, start: (Intent) -> Unit) = playWith(game, loadState, false, start = start)

    /** The loading screen over the library ([com.joeysretro.joey64.launcher.components.LoadingGame]): a start's file is read here from slow storage. */
    data class Loading(val title: String, val progress: com.joeysretro.joey64.launcher.library.Progress?)
    private val _loading = MutableStateFlow<Loading?>(null)
    val loading: StateFlow<Loading?> = _loading
    private var startRead: com.joeysretro.joey64.GameRead? = null
    /** The game's screen is on its way: the loading screen stays until it covers the library. */
    private var leaving = false

    /** Back on the loading screen: the start is given up, the library is there at once. */
    fun loadingBack() {
        startRead?.let { it.cancel(); JLog.i(TAG, "loading screen: Back, the start is given up") }
        _loading.value = null
    }

    /** [GameLauncher.intentFor] off the main thread, with the loading screen when it takes long. Throws [com.joeysretro.joey64.GameRead.Cancelled] after Back. */
    private suspend fun readIntent(game: LibraryGame, loadState: String? = null, saveName: String? = null, read: com.joeysretro.joey64.GameRead = com.joeysretro.joey64.GameRead()): Intent? {
        startRead = read; leaving = false
        val watch = viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(250)
                if (read.slow() || (_loading.value != null && !read.cancelled)) {
                    if (_loading.value == null) JLog.i(TAG, "loading screen: up for ${game.title}")
                    _loading.value = Loading(game.shown, read.progress())
                }
            }
        }
        try {
            return read.on(Dispatchers.IO) { launcher.intentFor(game, loadState, read, saveName) }
        } finally {
            watch.cancel()
            startRead = null
        }
    }

    /** After a start that had [readIntent]: the loading screen goes, at once when nothing started, else as the library is covered ([loadingCovered]). */
    private fun loadingOver() {
        val up = _loading.value ?: return
        if (!leaving) { _loading.value = null; return }
        viewModelScope.launch { kotlinx.coroutines.delay(3_000); _loading.compareAndSet(up, null) }
    }

    fun loadingCovered() { if (startRead == null) _loading.value = null }

    /** [saveName]: the copy whose save goes by that name, when the game has more than one. */
    fun playWith(game: LibraryGame, loadState: String?, casual: Boolean, saveName: String? = null, start: (Intent) -> Unit) {
        if (game.id in _greyed.value) { askAboutFolderOf(game); return }
        if (starting) return
        starting = true
        val read = com.joeysretro.joey64.GameRead()
        viewModelScope.launch {
            try {
                val intent = readIntent(game, loadState, saveName, read)
                    ?.apply { if (casual) putExtra(com.joeysretro.joey64.MainActivity.EXTRA_CASUAL_STATE, true) }
                if (intent != null) {
                    // The loading screen is still up while these look: Back gives the start up until the game goes.
                    startRead = read
                    val played = startedAs(game, intent)
                    if (!askBeforeGame(played, intent, read) && !askForBios(game, intent, read)) { read.check(); go(played, intent, start) }
                } else {
                    // Said (a damaged zip known by its directory's checksum is in the library, and only unpacking finds out)
                    JLog.w(TAG, "no readable file for ${game.title}")
                    netStartFailed(game)
                }
            } catch (e: com.joeysretro.joey64.GameRead.Cancelled) {
                JLog.i(TAG, "${game.title}: not started")
            } finally {
                starting = false
                if (startRead === read) startRead = null
                loadingOver()
            }
        }
    }

    /** True when [intent] starts a 64DD disk and there's no BIOS for it: the popup asks. */
    private suspend fun askForBios(game: LibraryGame, intent: Intent, read: com.joeysretro.joey64.GameRead? = null): Boolean {
        val app = getApplication<Application>()
        if (!intent.getBooleanExtra(GameLauncher.EXTRA_IS_DISK, false) ||
            withContext(Dispatchers.IO) { com.joeysretro.joey64.launcher.storage.BiosImport.ready(app) }) return false
        read?.check()
        JLog.i(TAG, "${game.title} is a 64DD disk and there's no 64DD BIOS: asking for it")
        _needsBios.value = NeedsBios(game, intent)
        return true
    }

    /** The game [intent] starts: [game], unless its file turned out to be another ROM (LibraryScanner.checkBeforePlay), whose play it is. */
    private suspend fun startedAs(game: LibraryGame, intent: Intent): LibraryGame {
        val md5 = intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_MD5) ?: return game
        if (md5.equals(game.md5, ignoreCase = true)) return game
        val games = withContext(Dispatchers.IO) { db.libraryGames() }
        _all.value = games
        return games.firstOrNull { it.md5.equals(md5, ignoreCase = true) } ?: game
    }

    // ---- Problem screens (2026-11-08, scratchpad build_problems2.py / problems2_mock.png) ----------------

    /**
     * Screens 1-2, "<game> won't start" and its Details: [damaged] when the file has a No-Intro name but not that copy's
     * MD5; [folders] the folders it's in ("ROMs", "n64") on [place] ("SD card").
     */
    data class StartFailed(
        val game: LibraryGame, val damaged: Boolean, val file: String, val place: String?, val folders: List<String>,
        val size: Long?, val why: GameStartFailed.Why,
    )

    private val _startFailed = MutableStateFlow<StartFailed?>(null)
    val startFailed: StateFlow<StartFailed?> = _startFailed
    fun startFailedSeen() { _startFailed.value = null; GameStartFailed.showing = null }

    private fun startFailedOf(game: LibraryGame, failed: GameStartFailed.Failed): StartFailed {
        val app = getApplication<Application>()
        val src = failed.intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_SOURCE_URI)
        val row = db.filesOf(game.id).let { files -> files.firstOrNull { it.uri == src } ?: files.firstOrNull() }
        val name = failed.intent.getStringExtra(com.joeysretro.joey64.MainActivity.EXTRA_SOURCE_NAME) ?: row?.name ?: game.title
        val table = com.joeysretro.joey64.launcher.boxart.BoxArtTable.get(app)
        val folders = try { (src ?: row?.uri)?.let { com.joeysretro.joey64.launcher.library.StartProblems.foldersOf(android.provider.DocumentsContract.getDocumentId(it.toUri())) } } catch (e: Exception) { null }
        val place = try { row?.treeUri?.let { FolderNames.of(app, it.toUri()).place } } catch (e: Exception) { null }
        return StartFailed(game,
            damaged = com.joeysretro.joey64.launcher.library.StartProblems.looksDamaged(game.md5, name, table.keys, table.values.toHashSet()),
            file = name, place = place, folders = folders.orEmpty(), size = db.details(game.id)?.romSize,
            why = failed.why ?: GameStartFailed.Why.Refused)
    }

    /**
     * Netplay's library popups (room lost 2026-11-10, OK only; Couldn't reach the room and Your copy doesn't
     * match the host's in Play together v2, 2026-11-06). [file]: this player's copy, for the mismatch's Details.
     */
    /**
     * [game]: this player's game (null: a Netplay join from the page for a game not in the library); [hostName] and
     * [hostGame] when the room said them; [retry]: Try again joins that room again (a Netplay room screen join).
     */
    data class NetEnded(val need: GameStartFailed.Need, val game: LibraryGame?, val file: String, val intent: Intent? = null,
                        val hostName: String? = null, val hostGame: String? = null, val retry: com.joeysretro.joey64.netplay.PlayTogether.Target? = null,
                        /** Couldn't reach a room whose code was typed (else picked from a list). */
                        val fromCode: Boolean = false,
                        /** The host's version of Joey64 when it is another one (empty: 0.2.19 or older). */ val version: String = "")

    private val _netEnded = MutableStateFlow<NetEnded?>(null)
    val netEnded: StateFlow<NetEnded?> = _netEnded
    fun netEndedSeen() { _netEnded.value = null }
    /** A on a room whose host has another version: who has to update, at once; [room] is told that this player couldn't join. */
    fun netOtherVersion(host: String, version: String, room: com.joeysretro.joey64.netplay.PlayTogether.Target? = null) {
        room?.let { com.joeysretro.joey64.netplay.PlayTogether.tellOtherVersion(netplayMe(), it) }
        _netEnded.value = NetEnded(GameStartFailed.Need.NetVersion, null, "", hostName = host.ifEmpty { null }, version = version)
    }
    /** Turned down's Try again: the same join, started again at once. */
    fun netTryAgain(start: (Intent) -> Unit) {
        val n = _netEnded.value ?: return
        _netEnded.value = null
        n.retry?.let { netplayJoin(it); return }
        val intent = n.intent ?: return
        val game = n.game ?: return
        JLog.i(TAG, "${game.title}: netplay, trying to join again")
        startNow(game, intent, start)
    }

    // ---- Netplay (v2 2026-11-06; netplay5 and netplay6 mockups 2026-11-10) ----

    private val _netplayFor = MutableStateFlow<LibraryGame?>(null)
    /** The game whose Netplay popup is open (a game's options › Netplay), or null. */
    val netplayFor: StateFlow<LibraryGame?> = _netplayFor
    /** The game of the room this device hosts or joined, for its start. */
    private var netplayGame: LibraryGame? = null
    private var netplayLooking = 0

    /** While the Netplay page or popup is open: this Wi-Fi's rooms and the public list. */
    fun netplayLook(on: Boolean) {
        if (on) {
            if (netplayLooking++ == 0) { com.joeysretro.joey64.netplay.PlayTogether.browse(getApplication()); com.joeysretro.joey64.netplay.RoomList.watch() }
        } else if (netplayLooking > 0 && --netplayLooking == 0) {
            com.joeysretro.joey64.netplay.PlayTogether.stopBrowsing(); com.joeysretro.joey64.netplay.RoomList.unwatch()
        }
    }

    /** Android 17's local network permission was just granted: the Wi-Fi room search starts again if it runs. */
    fun netplayLanGranted() {
        if (netplayLooking > 0) { com.joeysretro.joey64.netplay.PlayTogether.stopBrowsing(); com.joeysretro.joey64.netplay.PlayTogether.browse(getApplication()) }
    }

    /** Whether the local network permission was asked for already (once per install). */
    fun netplayLanAsked(): Boolean = netPrefs().getBoolean("lan_asked", false)
    fun netplayLanAskedNow() { netPrefs().edit().putBoolean("lan_asked", true).apply() }

    /** [fromOptions]: opened from the game's options, so B on it opens them again on the Netplay row (A8). */
    fun openNetplay(game: LibraryGame, fromOptions: Boolean = false) { _netplayFor.value = game; netplayFromOptions = fromOptions }
    /** [back]: B (not a room starting), which goes back to the options the popup was opened from. */
    fun closeNetplay(back: Boolean = false) {
        val game = _netplayFor.value
        _netplayFor.value = null
        if (back && netplayFromOptions && game != null) _optionsAgain.value = game.id to "netplay"
        netplayFromOptions = false
    }
    private var netplayFromOptions = false
    private val _optionsAgain = MutableStateFlow<Pair<Long, String>?>(null)
    /**
     * A popup over the library that B closes back to the game's options, on its row (A8 2026-11-12, Thor: B on a game's
     * Netplay closed everything): the game and the row; the library opens the options and calls [optionsAgainSeen].
     */
    val optionsAgain: StateFlow<Pair<Long, String>?> = _optionsAgain
    fun optionsAgainSeen() { _optionsAgain.value = null }

    /**
     * This player in a room: the name set in Netplay › Your name (feedback1 screens 8-9), else the
     * RetroAchievements name when signed in, else the device's own name; the model under it.
     */
    fun netplayMe(): com.joeysretro.joey64.netplay.PlayTogether.Me {
        val own = netPrefs().getString("name", null)?.takeIf { it.isNotBlank() }
        return com.joeysretro.joey64.netplay.PlayTogether.Me(own ?: netplayDefaultName(), deviceModel())
    }

    /** The name used until Your name is set: the RetroAchievements name, else the device's name. */
    fun netplayDefaultName(): String {
        val app = getApplication<Application>()
        val ra = com.joeysretro.joey64.achievements.RaBridge.account.value?.display?.takeIf { it.isNotBlank() }
        val named = try { android.provider.Settings.Global.getString(app.contentResolver, "device_name") } catch (e: Exception) { null }
        return ra ?: named?.takeIf { it.isNotBlank() } ?: deviceModel()
    }

    /** Your name; null goes back to [netplayDefaultName]. */
    fun setNetplayName(name: String?) {
        netPrefs().edit().apply { if (name.isNullOrBlank()) remove("name") else putString("name", name.take(16)) }.apply()
    }

    private fun netPrefs() = getApplication<Application>().getSharedPreferences("netplay", android.content.Context.MODE_PRIVATE)
    private fun deviceModel(): String {
        val m = android.os.Build.MODEL.orEmpty(); val maker = android.os.Build.MANUFACTURER.orEmpty()
        return if (m.startsWith(maker, ignoreCase = true) || maker.isBlank()) m else "$maker $m"
    }

    /** The library's game with [md5], or null. */
    fun gameByMd5(md5: String): LibraryGame? = _all.value?.firstOrNull { it.md5.equals(md5, ignoreCase = true) }

    private fun netGame(g: LibraryGame) = com.joeysretro.joey64.netplay.PlayTogether.Game(g.title, g.md5.lowercase(), g.title, netPlaces(g))

    /** A room's places: the game's most players (n64-players.tsv), 2-4; 4 when the game isn't known. */
    fun netPlaces(g: LibraryGame): Int = (playersOf(g) ?: 4).coerceIn(2, 4)

    /** The same for a room's game by its MD5: 4 when it isn't in this library. */
    fun netPlaces(md5: String): Int = _all.value?.firstOrNull { it.md5.equals(md5, true) }?.let { netPlaces(it) } ?: 4

    /** Host a room for [game]: false when no room port could be opened. */
    fun netplayHost(game: LibraryGame): Boolean {
        netplayGame = game
        return com.joeysretro.joey64.netplay.PlayTogether.host(getApplication(), netplayMe(), netGame(game))
    }

    fun netplayJoin(target: com.joeysretro.joey64.netplay.PlayTogether.Target) {
        netplayGame = null
        val mine = _netplayFor.value
        com.joeysretro.joey64.netplay.PlayTogether.join(netplayMe(), target, mine?.let { netGame(it) } ?: com.joeysretro.joey64.netplay.PlayTogether.Game("", "", "")) { md5 ->
            gameByMd5(md5)?.also { netplayGame = it }?.let { netGame(it) }
        }
    }

    /** Join by code's Start: false when the code isn't right (its check doesn't add up). */
    fun netplayJoinCode(code: String): Boolean {
        if (com.joeysretro.joey64.netplay.RoomCode.decode(code) == null) return false
        viewModelScope.launch {
            val t = withContext(Dispatchers.IO) { com.joeysretro.joey64.netplay.PlayTogether.targetForCode(code) } ?: return@launch
            netplayJoin(t.copy(fromCode = true))
        }
        return true
    }

    /** The most players [game] takes (the 4 players filter's table), or null when it isn't known. */
    fun playersOf(game: LibraryGame): Int? = _facts.value?.let { com.joeysretro.joey64.launcher.library.LibraryViews.playersOf(game, it) }

    /** A game Netplay can't host: one known to take only 1 player (2026-11-10). */
    fun onePlayerOnly(game: LibraryGame) = playersOf(game) == 1

    private val _roomCovers = MutableStateFlow<Map<String, Cover>>(emptyMap())
    /** Covers for rooms of games not in this library, by MD5 ([lookUpRoomCover]). */
    val roomCovers: StateFlow<Map<String, Cover>> = _roomCovers
    private val roomRequests = RoomCoverRequests(screenScraperOne)

    /**
     * The cover of a room's game this library doesn't have (2026-11-10: greyed covers as drawn), looked up by its
     * MD5 once per launcher run when Download box art is on; kept apart from the library's covers (boxart/rooms).
     */
    fun lookUpRoomCover(md5: String, title: String) {
        val key = md5.lowercase()
        // It names the cover's file: only an MD5 (code audit 3, p3 L6).
        if (!com.joeysretro.joey64.netplay.LobbyLines.isMd5(key) || key in _roomCovers.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val kept = boxArt.roomCoverFile(key)
            val f = if (kept.exists()) kept else try {
                roomRequests.once(key, width = {
                    val s = settings.settings.first()
                    if (!s.downloadBoxArt) null else if (s.boxArtLow) BoxArt.LOW_WIDTH else BoxArt.HIGH_WIDTH
                }) { width -> boxArt.roomCover(key, title, width) } ?: return@launch
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // As the box-art run: the room goes without a cover, the launcher stays up (code audit 3, p3 L9).
                JLog.w(TAG, "room cover for $key" + "\n" + Log.getStackTraceString(e)); return@launch
            }
            _roomCovers.update { it + (key to Cover("rooms/$key.jpg", f)) }
        }
    }

    /** Start the game (the host): this device's game starts hosting the room's server; the others follow once it's open. */
    fun netplayStartHosted(start: (Intent) -> Unit) {
        val game = netplayGame ?: return
        viewModelScope.launch {
            // The file first, before the joiners are told (code audit 4, E2-M2: the room closed, nothing was said and the
            // joiners waited 30 s): one that can't be read keeps the room open under "<game> won't start".
            val intent = try { readIntent(game) } catch (e: com.joeysretro.joey64.GameRead.Cancelled) { return@launch } ?: run {
                loadingOver()
                JLog.w(TAG, "no readable file for ${game.title}: the room stays open")
                netStartFailed(game); return@launch
            }
            loadingOver() // the room's own popup carries on
            if (otherRom(game, intent)) return@launch
            val hs = com.joeysretro.joey64.netplay.PlayTogether.startGame() ?: return@launch
            _netplayFor.value = null
            intent.putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_HOST, hs.serve)
                .putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_JOIN, hs.join)
                .putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_NAME, hs.name)
                .putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_KEYS, hs.keys)
            JLog.i(TAG, "${game.title}: Netplay, hosting (${hs.serve})")
            startNow(game, intent, start)
        }
    }

    /** The room's [game] turned out to be another ROM on this device ([startedAs]): it can't play with the others' copies. */
    private suspend fun otherRom(game: LibraryGame, intent: Intent): Boolean {
        val now = startedAs(game, intent)
        if (now.md5.equals(game.md5, ignoreCase = true)) return false
        JLog.w(TAG, "${game.title}: this copy is another ROM than the room's (${now.md5}, not ${game.md5}): not starting")
        netStartFailed(now)
        return true
    }

    /** "<game> won't start" (problem screens 1-2) for a start whose file couldn't be read. */
    private suspend fun netStartFailed(game: LibraryGame) {
        val f = withContext(Dispatchers.IO) {
            startFailedOf(game, GameStartFailed.Failed(GameStartFailed.Need.Rom, Intent(), if (launcher.full) GameStartFailed.Why.NoRoom else GameStartFailed.Why.Unreadable))
        }
        _startFailed.value = f
    }

    /** The host said go (the joiner): this device's game joins the room. */
    fun netplayGo(go: com.joeysretro.joey64.netplay.PlayTogether.Go, start: (Intent) -> Unit) {
        com.joeysretro.joey64.netplay.PlayTogether.goTaken()
        val game = gameByMd5(go.md5) ?: run { JLog.w(TAG, "netplay go: no game with that MD5 in the library"); return }
        _netplayFor.value = null
        viewModelScope.launch {
            // Said, not dropped (code audit 4, E2-M2). The host's game still waits for this player: the room has no
            // "not coming" message yet.
            val intent = try { readIntent(game) } catch (e: com.joeysretro.joey64.GameRead.Cancelled) { return@launch } ?: run {
                loadingOver()
                JLog.w(TAG, "no readable file for ${game.title}: not joining")
                netStartFailed(game); return@launch
            }
            loadingOver()
            if (otherRom(game, intent)) return@launch
            intent.putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_JOIN, go.join)
                .putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_NAME, go.name)
            go.key?.let { intent.putExtra(com.joeysretro.joey64.MainActivity.EXTRA_NETPLAY_KEY, it) }
            JLog.i(TAG, "${game.title}: Netplay, joining (${go.join})")
            startNow(game, intent, start)
        }
    }

    /** Debug (SHOW --es what net-lost|net-closed|net-unreach|net-mismatch): the popup for the first game in the library. */
    /** Debug builds (SHOW net-room): Your room for the first game, without hosting ([PlayTogether.debugRoom]). */
    fun debugRoom(turned: com.joeysretro.joey64.netplay.PlayTogether.Turned? = null) {
        val g = _all.value?.firstOrNull() ?: return
        com.joeysretro.joey64.netplay.PlayTogether.debugRoom(netGame(g), turned)
    }

    fun debugNetEnded(what: String) {
        val need = when (what) { "net-lost" -> GameStartFailed.Need.NetLost; "net-closed" -> GameStartFailed.Need.NetHostClosed; "net-unreach" -> GameStartFailed.Need.NetUnreachable; "net-full" -> GameStartFailed.Need.NetTurnedDown; else -> GameStartFailed.Need.NetMismatch }
        val game = _all.value?.firstOrNull() ?: return
        _netEnded.value = NetEnded(need, game, game.title + ".z64")
    }

    private val _folderRefused = MutableStateFlow(false)
    /** The Couldn't add this folder popup: Android gave no lasting access to a picked ROM folder, so it wasn't added. */
    val folderRefused: StateFlow<Boolean> = _folderRefused
    fun folderWasRefused() { _folderRefused.value = true }
    fun folderRefusedSeen() { _folderRefused.value = false }

    /** Screen 3: a ROM folder that can't be reached ([path]: "SD card › ROMs › n64"). */
    data class LostFolder(val tree: String, val path: String)

    private val _lostFolder = MutableStateFlow<LostFolder?>(null)
    /** The Can't reach your ROMs folder popup, or null. */
    val lostFolder: StateFlow<LostFolder?> = _lostFolder
    private val _greyed = MutableStateFlow<Set<Long>>(emptySet())
    /** Games whose every file is in a folder that can't be reached: greyed in the grid, A asks about their folder. */
    val greyed: StateFlow<Set<Long>> = _greyed
    /** Asked once when the library opens (this model lives as long as the launcher); A on a greyed game asks again. */
    private var lostAsked = false

    private fun lostOf(tree: String): LostFolder {
        val app = getApplication<Application>()
        val path = try { FolderNames.of(app, tree.toUri()).let { (listOf(it.place) + it.folders).joinToString(" › ") } } catch (e: Exception) { app.getString(com.joeysretro.joey64.R.string.problem_lost_your_roms_folder) }
        return LostFolder(tree, path)
    }

    /** Which folders can be read now; greys the games only in the others, and asks about the first once. */
    fun checkFolders(folders: List<Uri>) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val lost = withContext(Dispatchers.IO) { folders.filter { !RomFolders.readableNow(app, it) }.map { it.toString() }.toSet() } +
                (debugLost?.takeIf { d -> folders.any { it.toString() == d } }?.let { setOf(it) } ?: emptySet())
            _greyed.value = if (lost.isEmpty()) emptySet() else withContext(Dispatchers.IO) { db.gamesOnlyInAny(lost) }
            if (lost.isEmpty()) { _lostFolder.value = null; return@launch }
            JLog.w(TAG, "${lost.size} ROM folder(s) can't be reached, ${_greyed.value.size} games greyed")
            if (!lostAsked) { lostAsked = true; _lostFolder.value = lostOf(lost.first()) }
        }
    }

    /** Debug builds (SHOW --es what lost-folder): the first ROM folder counts as one that can't be reached. */
    private var debugLost: String? = null
    private var debugFolders: List<Uri> = emptyList()

    fun debugLostFolder(on: Boolean) {
        viewModelScope.launch {
            val folders = settings.settings.first().romFolders.sorted().map { it.toUri() }
            debugLost = if (on) folders.firstOrNull()?.toString() else null
            if (on) lostAsked = false
            checkFolders(folders)
        }
    }

    /** A on a greyed game: asks about its folder again. */
    private fun askAboutFolderOf(game: LibraryGame) {
        viewModelScope.launch {
            val tree = withContext(Dispatchers.IO) { db.filesOf(game.id).firstOrNull()?.treeUri } ?: return@launch
            _lostFolder.value = lostOf(tree)
        }
    }

    fun lostNotNow() { _lostFolder.value = null }

    /** Try again: reads the folder again when it's back (its games come back); else the popup stays. */
    fun lostTryAgain(folders: List<Uri>) {
        val ask = _lostFolder.value ?: return
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (ask.tree == debugLost) debugLost = null
            if (!withContext(Dispatchers.IO) { RomFolders.readableNow(app, ask.tree.toUri()) }) {
                JLog.i(TAG, "ROM folder still can't be reached: ${ask.path}"); return@launch
            }
            JLog.i(TAG, "ROM folder back: ${ask.path}")
            _lostFolder.value = null
            checkFolders(folders)
            scan?.cancel()
            refresh(folders)
        }
    }

    /**
     * Choose the folder again: the same folder gets its permission back and is read again; another folder with N64 games
     * takes the lost one's place in the list (its games' rows stay and find their files again). A pick without games, or
     * no pick, leaves the popup up.
     */
    fun lostChosen(uri: Uri, folders: List<Uri>) {
        val ask = _lostFolder.value ?: return
        viewModelScope.launch {
            val app = getApplication<Application>()
            if (uri.toString() == ask.tree) {
                try { RomFolders.keep(app, uri, write = false) } catch (e: SecurityException) { JLog.w(TAG, "can't keep $uri: $e") }
                lostTryAgain(folders)
                return@launch
            }
            val look = try { look(uri) } catch (e: Exception) { JLog.e(TAG, "can't look in $uri: $e"); null }
            if (look == null || look.roms == 0) { JLog.i(TAG, "Choose the folder again: no N64 games in $uri"); return@launch }
            if (!RomFolders.tryKeep(app, uri)) { folderWasRefused(); return@launch }
            settings.addRomFolder(uri.toString())
            settings.removeRomFolder(ask.tree)
            withContext(Dispatchers.IO) { db.forgetFolder(ask.tree) }
            RomFolders.releaseIfUnused(app, ask.tree)
            JLog.i(TAG, "ROM folder ${ask.path} replaced by a picked one with ${look.roms} games")
            _lostFolder.value = null
            _greyed.value = emptySet()
        }
    }

    /** Lists a picked folder (names and sizes only, no reading), for the Found screen. */
    suspend fun look(tree: Uri): FolderLook = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val t0 = android.os.SystemClock.elapsedRealtime()
        // Match the actual scanner when a provider exposes only some children.
        // A partial walk with no games cannot establish that the folder is empty.
        val kept = HashSet<String>()
        val skips = RomFolders.Skips()
        val files = RomFolders.scan(app.contentResolver, tree, kept, skips)
        // Names alone count any zip; a few bytes of each say which are N64 games, 6 at a time.
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        val roms = try {
            val n64 = files.map { f ->
                pool.submit<Boolean> {
                    try {
                        // By bytes too: a zip or 7z renamed .z64 (report 278, 2026-11-30)
                        // One open: the kind from the buffered stream's first bytes, given back for RomCheck (audit 0.2.11).
                        val input = app.contentResolver.openInputStream(f.uri) ?: return@submit false
                        val seven = input.buffered().use { s ->
                            if (ArchiveReader.kindOf(f.name, s) == ArchiveReader.Kind.SEVEN_Z) true
                            else return@submit RomCheck.isN64(f.name, s, { app.contentResolver.openChannel(f.uri) }, { app.contentResolver.openInputStream(f.uri) })
                        }
                        seven && app.contentResolver.withChannel(f.uri) { RomCheck.isN64In7z(it) }
                    } catch (e: Exception) { false }
                    // A 7z packed with more memory than the app may have: only that file isn't a game, the folder's others are.
                    catch (e: OutOfMemoryError) { JLog.w(TAG, "look: not enough memory to look in ${f.name}"); false }
                }
            }
            files.filterIndexed { i, _ -> n64[i].get() }
        } finally {
            pool.shutdown()
        }
        if (roms.isEmpty() && (skips.incompleteTree || kept.isNotEmpty()))
            throw java.io.IOException("could not check every ROM folder")
        JLog.i(TAG, "look: ${roms.size} of ${files.size} files are N64 games, ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        val name = FolderNames.of(app, tree)
        // The N64 folder the scan went into, when there is one ("ROMs" picked, "n64" inside).
        val subs = roms.filter { it.path.size > 1 }.map { it.path.first() }.distinct()
        FolderLook(tree, roms.size, name.place, name.folders + (if (roms.isNotEmpty() && subs.size == 1 && roms.all { it.path.size > 1 }) subs else emptyList()), roms.map { it.path })
    }

    private companion object {
        const val TAG = "Joey64Library"
        const val READ_FOLDERS = "folders"
        const val KEY_VIEW = "library_view"
        const val KEY_FOCUS = "library_focus"
        const val KEY_SCROLL = "library_scroll"
        const val KEY_SCROLL_OFFSET = "library_scroll_offset"
        /** After ScreenScraper said busy (closed, too many, today's quota), launcher resumes wait this long to try again. */
        const val ART_BUSY_WAIT_MS = 30 * 60_000L
    }
}

/** The netplay ends the library says (LibraryModel.netEnded). */
private val NET_ENDS = setOf(GameStartFailed.Need.NetLost, GameStartFailed.Need.NetUnreachable, GameStartFailed.Need.NetMismatch, GameStartFailed.Need.NetTurnedDown,
    GameStartFailed.Need.NetHostClosed)

/** Start fresh in Play's popup ([LibraryModel.continueAnswered]). */
const val FRESH = -1

/** The popup's order (E4): Where you quit (Auto), the older quit saves (newest first), then the slots; empty ones left out. */
/**
 * Continue on Play = Always: the slot Settings › Saves › Continue from picks among [states], or null (start fresh).
 * Auto: the auto save state. Manual: the newest state the player saved, never an auto save state.
 */
internal fun alwaysSlot(states: List<com.joeysretro.joey64.states.GameStates.SlotFile>, from: com.joeysretro.joey64.saves.ContinueFrom): Int? = when (from) {
    com.joeysretro.joey64.saves.ContinueFrom.Auto -> states.firstOrNull { it.slot == com.joeysretro.joey64.states.StateSlots.AUTO && it.savedAt != null }?.slot
    com.joeysretro.joey64.saves.ContinueFrom.Manual -> states.filter { !com.joeysretro.joey64.states.StateSlots.isAuto(it.slot) && it.savedAt != null }
        .maxByOrNull { it.savedAt!! }?.slot
}

internal fun carryOnStates(files: List<com.joeysretro.joey64.states.GameStates.SlotFile>): List<com.joeysretro.joey64.states.GameStates.SlotFile> {
    val have = files.filter { it.savedAt != null }
    val auto = have.filter { it.slot == com.joeysretro.joey64.states.StateSlots.AUTO }
    val older = have.filter { it.slot != com.joeysretro.joey64.states.StateSlots.AUTO && com.joeysretro.joey64.states.StateSlots.isAuto(it.slot) }
        .sortedBy { com.joeysretro.joey64.states.StateSlots.autoNumber(it.slot) }
    val slots = have.filter { !com.joeysretro.joey64.states.StateSlots.isAuto(it.slot) }.sortedBy { it.slot }
    return auto + older + slots
}
