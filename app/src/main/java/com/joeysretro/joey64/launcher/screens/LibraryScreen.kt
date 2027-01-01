package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.FRESH
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.setValue
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import com.joeysretro.joey64.launcher.boxart.rememberCover
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PromptText
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.MarqueeAnimationMode
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.launcher.LibraryModel
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.FocusLanding
import com.joeysretro.joey64.launcher.components.landFocus
import com.joeysretro.joey64.launcher.components.revealWholeOnFocus
import com.joeysretro.joey64.launcher.components.coverSelection
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.ProgressLine
import com.joeysretro.joey64.launcher.components.pressable
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.layout.LocalScreenLayout
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * The library grid (library design, 2026-11-04): every game in the picked ROM folders,
 * box-art tiles in as many columns as the screen shape gives (4 at 16:9). A game without a cover
 * (none found, or not downloaded yet) shows its name on a plain tile, as the mockups draw it. A plays.
 * Focus starts on the first game and comes back to the one you played.
 *
 * Start (or a long-press) opens the focused game's options ([GamePopups]: Play, Details, Add to
 * collection). Above the grid, the Filter button (Phase 5, 2026-11-04) names what's shown
 * and is blue when it isn't All games; A opens [ShowPopup]. Y opens Search ([onSearch]).
 */
@Composable
fun LibraryScreen(model: LibraryModel, updateAsking: Boolean = false, onFzAgain: () -> Unit = {}, onSearch: () -> Unit) {
    // Settings › Library's order, regions and one version per game (2026-11-08); hidden games left out.
    val games by model.shown.collectAsStateWithLifecycle()
    val reading by model.reading.collectAsStateWithLifecycle()
    val readingLong by model.readingLong.collectAsStateWithLifecycle()
    val art by model.artProgress.collectAsStateWithLifecycle()
    val artPaused by model.artPaused.collectAsStateWithLifecycle()
    val artOffline by model.artOffline.collectAsStateWithLifecycle()
    val artWaits by model.artWaits.collectAsStateWithLifecycle()
    val view by model.view.collectAsStateWithLifecycle()
    val facts by model.facts.collectAsStateWithLifecycle()
    val landing = LocalFocusLanding.current
    val context = LocalContext.current
    // On opening, and after picking what to show: focus lands on the first game. Back from a game's page or a game,
    // on the game you left from (GamesGrid's keepPlace).
    LaunchedEffect(view) { landing?.arm() }
    // The offline note and the lost ROM folder come up on a return to the launcher: they wait until no card is open
    // (F2 audit 10, 2026-11-12), then stay up until answered. One at a time, too: the second waits for the first.
    val popupHost = com.joeysretro.joey64.launcher.components.LocalPopupHost.current
    val cardsOpen = popupHost?.entries?.size ?: 0
    val offline = model.offline.collectAsStateWithLifecycle().value
    val lost = model.lostFolder.collectAsStateWithLifecycle().value
    var offlineUp by remember { mutableStateOf(false) }
    var lostUp by remember { mutableStateOf(false) }
    // The data folder's: at once before a game, which was just asked for; else after the others.
    val dataLost = model.dataLost.collectAsStateWithLifecycle().value
    var dataUp by remember { mutableStateOf(false) }
    val recovering = model.recovery.collectAsStateWithLifecycle().value != null
    LaunchedEffect(offline, lost, cardsOpen, dataLost, recovering) {
        if (!offline) offlineUp = false
        if (lost == null) lostUp = false
        if (dataLost == null) dataUp = false
        else if (dataLost.game != null) dataUp = true
        if (cardsOpen == 0 && offline && !offlineUp) offlineUp = true
        else if (cardsOpen == 0 && lost != null && !lostUp && !offlineUp) lostUp = true
        else if (cardsOpen == 0 && dataLost != null && !dataUp && !offlineUp && !lostUp && !recovering) dataUp = true
    }
    if (offline && offlineUp) OfflinePopup(model::offlineSeen)
    model.recovery.collectAsStateWithLifecycle().value?.let { offer ->
        RecoveryPopup(offer.game.shown, offer.minutesBefore, offer.leftAt) { carryOn -> model.recoveryAnswered(carryOn) { context.startActivity(it) } }
    }
    model.askContinue.collectAsStateWithLifecycle().value?.let { ask ->
        CarryOnPopup(ask, model) { slot, always -> model.continueAnswered(slot, always) { context.startActivity(it) } }
    }
    model.askHardcoreState.collectAsStateWithLifecycle().value?.let { a ->
        val at = a.ask.states.firstOrNull { it.slot == a.slot }?.savedAt
        PlayFromStateCard(com.joeysretro.joey64.states.StateSlots.label(com.joeysretro.joey64.launcher.text.rememberWords(), a.slot) +
            (at?.let { androidx.compose.ui.res.stringResource(R.string.common_separator) + com.joeysretro.joey64.launcher.ingame.SlotDates.withTime(com.joeysretro.joey64.launcher.text.rememberWords(), it, System.currentTimeMillis()) } ?: "")) { how ->
            model.hardcoreStateAnswered(how) { context.startActivity(it) }
        }
    }
    // Reports, asked once (reports mockup 2026-11-08, screen 5) when the library first shows (2026-11-11);
    // never over another question: it waits for the updater, the offline note, a lost folder, recovery and Continue.
    val askingSomething = model.recovery.collectAsStateWithLifecycle().value != null || model.askContinue.collectAsStateWithLifecycle().value != null ||
        model.askHardcoreState.collectAsStateWithLifecycle().value != null ||
        updateAsking || model.offline.collectAsStateWithLifecycle().value || model.lostFolder.collectAsStateWithLifecycle().value != null || dataLost != null
    if (model.askReports.collectAsStateWithLifecycle().value && !askingSomething) AskReportsPopup(model::reportsAnswered)
    // A save state of a game on the wanted list (mockup 2026-11-12): after reports' question, never over another.
    val askState = model.askState.collectAsStateWithLifecycle().value
    if (askState != null && !askingSomething && !model.askReports.collectAsStateWithLifecycle().value)
        StateRequestPopup(askState, model, model::stateAnswered)
    // Once, for an install whose last FZ import ran before FZ's flat layout was read (fzagain mockup 2026-11-30):
    // after reports' question and the state request, never over another.
    var fzAgainAt by remember { mutableStateOf(com.joeysretro.joey64.launcher.FzImportModel.askAgainAt(context)) }
    fzAgainAt?.let { at ->
        if (askState == null && !askingSomething && !model.askReports.collectAsStateWithLifecycle().value)
            FzAgainPopup(at) { go ->
                com.joeysretro.joey64.launcher.FzImportModel.againAnswered(context, go)
                fzAgainAt = null
                if (go) onFzAgain()
            }
    }
    // The place the saves are kept in sync at stopped taking the sign-in: said once.
    val syncNow = com.joeysretro.joey64.sync.SyncCenter.now.collectAsStateWithLifecycle().value
    var syncAsk by remember(syncNow.denied) { mutableStateOf(com.joeysretro.joey64.sync.SyncCenter.tellDenied(context)) }
    if (syncAsk && askState == null && fzAgainAt == null && !askingSomething && !model.askReports.collectAsStateWithLifecycle().value) SyncSignInPopup { syncAsk = false }
    var certAsk by remember(syncNow.changed) { mutableStateOf(com.joeysretro.joey64.sync.SyncCenter.tellChanged(context)) }
    if (certAsk && !syncAsk && askState == null && fzAgainAt == null && !askingSomething && !model.askReports.collectAsStateWithLifecycle().value) SyncCertPopup { certAsk = false }
    // Saves shared with RetroArch that both apps changed since the last look; never over another question.
    val share = com.joeysretro.joey64.launcher.storage.RetroArchShare.state.collectAsStateWithLifecycle().value
    if (askState == null && !askingSomething && !model.askReports.collectAsStateWithLifecycle().value && fzAgainAt == null) GameSavesAsk(share)
    NeedsBiosPopup(model) { context.startActivity(it) }
    NeedsCartPopup(model) { context.startActivity(it) }
    NeedsVoicePopup(model) { context.startActivity(it) }
    StartFailedPopup(model)
    NetEndedPopup(model)
    if (lostUp) LostFolderPopup(model)
    if (dataUp) DataLostPopup(model)
    var showing by remember { mutableStateOf(false) }
    if (showing) ShowPopup(model) { showing = false }
    var sorting by remember { mutableStateOf(false) }
    if (sorting) LibrarySortPopup { sorting = false }
    val sortBy = remember { com.joeysretro.joey64.launcher.settings.SettingsStore(context) }.settings
        .collectAsStateWithLifecycle(initialValue = com.joeysretro.joey64.launcher.settings.lastSettings).value?.sortBy
    // A new sort starts the grid at the top: it kept the old scroll, so after Name the games A to C were above it
    // (Thor 2026-11-12, p23). Kept on the model, so a sort changed in Settings › Library counts too; the first value
    // the app sees doesn't (coming back to the Library keeps its place).
    LaunchedEffect(sortBy) {
        if (sortBy == null) return@LaunchedEffect
        if (model.gridSort != null && model.gridSort != sortBy) model.libraryToTop()
        model.gridSort = sortBy
    }
    // The Search chip: B on a Search opened from it lands back on it through the page's landing (LauncherActivity
    // arms it); otherwise on the tile Y was pressed on. Read once as the Library comes back.
    val chipBack = remember { model.searchFromChip.also { model.searchFromChip = false } }
    var searchChipFocused by remember { mutableStateOf(false) }
    // Coming into the grid (Down from a chip): the game last focused there, else the first game in view (Google's
    // "Restore focus" page: focusRestorer with a fallback). 2026-11-12: after a new sort, Down from Sort landed
    // on the second game, the one under the chip, because the remembered game had moved and there was no fallback.
    val gridTop = remember { FocusRequester() }

    // Reading and box art follow each other closely: the line and its popup wait a second before they go, so the one
    // becomes the other. Focus on it (or in its popup) goes to Search first.
    val workNow = com.joeysretro.joey64.launcher.library.LibraryWork.of(reading, readingLong, art, when {
        artOffline -> com.joeysretro.joey64.launcher.library.ArtPause.Offline
        artWaits -> com.joeysretro.joey64.launcher.library.ArtPause.Limited
        artPaused -> com.joeysretro.joey64.launcher.library.ArtPause.Busy
        else -> null
    })
    var workKept by remember { mutableStateOf(workNow) }
    val work = workNow ?: workKept
    var workOpen by remember { mutableStateOf(false) }
    var workFocused by remember { mutableStateOf(false) }
    val searchChip = remember { FocusRequester() }
    var chipsEnd by remember { mutableStateOf(0) }
    var chipsTall by remember { mutableStateOf(0) }
    androidx.compose.runtime.SideEffect { if (workNow != null) workKept = workNow }
    LaunchedEffect(workNow == null) {
        if (workNow != null || workKept == null) return@LaunchedEffect
        kotlinx.coroutines.delay(1_000)
        if (workOpen || workFocused) {
            workOpen = false
            runCatching { searchChip.requestFocus() }
        }
        workKept = null
    }
    // A screen reader hears a pause as it starts, and the open details' new title. Announced, not a live region: that
    // would read every count.
    val workView = androidx.compose.ui.platform.LocalView.current
    var workSaid by remember { mutableStateOf(work) }
    LaunchedEffect((work as? com.joeysretro.joey64.launcher.library.LibraryWork.Paused)?.why, (work as? com.joeysretro.joey64.launcher.library.LibraryWork.Running)?.label) {
        val say = com.joeysretro.joey64.launcher.library.LibraryWork.said(workSaid, work, workOpen)
        workSaid = work
        @Suppress("DEPRECATION")
        if (say.isNotEmpty()) workView.announceForAccessibility(say.joinToString(". ") { context.getString(it) })
    }
    if (workOpen && work != null) com.joeysretro.joey64.launcher.components.WorkPopup(work) { workOpen = false }

    val c = JoeyTheme.colors
    val all = games ?: return
    Column(Modifier.fillMaxSize()) {
        if (all.isEmpty()) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(if (reading != null) stringResource(R.string.library_reading) else stringResource(R.string.library_no_games),
                    style = JoeyTheme.type.heading, color = c.text)
                reading?.let { ProgressLine(it.oneInMegabytes(), Modifier.padding(top = 20.dp)) }
            }
            return
        }
        // The page can go (L1 / R1) with the chip focused: the hint row mustn't keep its hints then.
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { model.chipFocused.value = false; model.searchChipFocused.value = false; model.workFocused.value = false } }
        // The filter chip, and at the end of its line what the Library is busy with (2026-12-31, B): reading, box art
        // or why it waits. The covers stay where they are when it comes and goes.
        // 6 dp under the chips is outside the grid, so covers scrolled up stop there instead of running into the chips
        // (2026-11-26, Odin 3 Portal); the grid keeps 8 dp (the focus ring), so the first row sits where it did.
        Box(Modifier.fillMaxWidth().padding(start = JoeyTheme.spacing.margin, end = JoeyTheme.spacing.margin, top = 12.dp, bottom = 3.dp)) {
        com.joeysretro.joey64.launcher.components.WrapChips(Modifier.fillMaxWidth(), keep = if (work != null) com.joeysretro.joey64.launcher.components.WORK_ROOM else 0.dp,
            onFirstEnd = { end, tall -> chipsEnd = end; chipsTall = tall }) {
            com.joeysretro.joey64.launcher.components.PageChip(viewLabel(view),
                on = view != com.joeysretro.joey64.launcher.library.LibraryView.All,
                onFocused = { model.chipFocused.value = it }) { showing = true }
            // Sort, its own chip by the filter (as drawn 2026-11-12, sortchip_mock.png): what the library is
            // sorted by; A opens Settings › Library's Sort by popup (one setting, both places).
            com.joeysretro.joey64.launcher.components.PageChip(stringResource(R.string.sort_chip, stringResource(sortLabel(sortBy ?: com.joeysretro.joey64.launcher.library.SortBy.Name))),
                onFocused = { model.chipFocused.value = it }) { sorting = true }
            // Search sits by the filter on every screen, not on the bar (2026-11-12; it was portrait's only, as
            // the bottom bar holds five), and Y opens it from anywhere on the Library. B on Search comes back here.
            com.joeysretro.joey64.launcher.components.PageChip(stringResource(R.string.library_search_chip),
                modifier = Modifier.initialFocus(chipBack).focusRequester(searchChip),
                onFocused = { searchChipFocused = it; model.searchChipFocused.value = it }) { model.searchFromChip = true; onSearch() }
        }
        work?.let { w ->
            // Right from Search reaches it; Up from a cover goes to Search, as before.
            com.joeysretro.joey64.launcher.components.WorkLine(w, Modifier.align(Alignment.TopEnd)
                .workPlace(chipsEnd, chipsTall)
                .onFocusChanged { workFocused = it.hasFocus; model.workFocused.value = it.hasFocus }
                .focusProperties { onEnter = { if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Up) searchChip.requestFocus() } }
                .focusGroup()) { workOpen = true }
        }
        }
        val f = facts
        val hiddenGames by model.hidden.collectAsStateWithLifecycle()
        val list = remember(all, view, f, hiddenGames) {
            when {
                view == com.joeysretro.joey64.launcher.library.LibraryView.Hidden -> hiddenGames.sortedBy { it.shown.lowercase() }
                f == null -> all
                else -> com.joeysretro.joey64.launcher.library.LibraryViews.show(all, view, f)
            }
        }
        // Taking the last game out of a collection from its own options empties the view: the grid
        // stays composed (empty), so the popup it holds stays up and B steps back through it.
        if (list.isEmpty()) Text(stringResource(R.string.library_empty_view), style = JoeyTheme.type.note, color = c.textDim,
            modifier = Modifier.padding(start = JoeyTheme.spacing.margin, top = 20.dp))
        // A new view starts at its first game.
        // The hint row says what the focused tile plays (mockup 2A, 2026-11-11).
        androidx.compose.runtime.key(view) {
            GamesGrid(list, model, { model.searchFromChip = searchChipFocused; onSearch() }, land = !chipBack, keepPlace = true, onFocusGame = { if (!it) model.focusedTile.value = null },
                firstTile = gridTop, firstTileInView = true,
                onFocused = { model.focusedTile.value = it })
        }
    }
}

/**
 * A grid of games (the library, a view of it, or Search's results): A plays, Start or a
 * long-press opens the game's options, Y [onSearch]. Focus starts on the first game ([keepPlace]: on the one you
 * left from).
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun GamesGrid(list: List<LibraryGame>, model: LibraryModel, onSearch: () -> Unit, firstFocus: Boolean = true,
    /** False: no tile is a landing target (the Library's Search chip takes focus back instead). */
    land: Boolean = true, onFocusGame: (Boolean) -> Unit = {},
    /** Focuses the first tile (Search's Enter: the first result, not the tile under the box). */
    firstTile: androidx.compose.ui.focus.FocusRequester? = null,
    /**
     * [firstTile] on the first tile of the top row in view, not game 0, and it is where focus coming into the grid
     * lands when the game last focused there can't take it (the Library: Down from its chips).
     */
    firstTileInView: Boolean = false,
    /**
     * The library's own grid: it comes back where you left it ([LibraryModel.libraryFocus]), focus on that game and the
     * same scroll, after a game's page or a game put it away. Found on the Odin 3 Portal 2026-11-11: closing Game
     * settings, or quitting a game, focused the first cover.
     */
    keepPlace: Boolean = false,
    /** Without [keepPlace]: the game focus lands on when the landing is armed (Search, back from a game's page). */
    landOn: Long? = null,
    /** A game's tile took focus, or was tapped or long-pressed. */
    onFocused: (Long) -> Unit = {}) {
    val context = LocalContext.current
    // Settings › Library › Covers (mockup 2026-11-08): cover size and names.
    val store = remember { com.joeysretro.joey64.launcher.settings.SettingsStore(context) }
    val look = store.settings.collectAsStateWithLifecycle(initialValue = null).value
    val size = look?.coverSize ?: com.joeysretro.joey64.launcher.library.CoverSize.Medium
    val names = look?.names ?: com.joeysretro.joey64.launcher.library.NamesMode.DEFAULT
    val style = look?.nameStyle ?: com.joeysretro.joey64.launcher.library.NameStyle.Short
    val tidy = look?.tidyNames ?: true
    val greyed by model.greyed.collectAsStateWithLifecycle()
    // Copies that would look alike here get a line under the name: "USA", "USA · v2 · Beta" (mockup A, 2026-11-11).
    val copyWords = com.joeysretro.joey64.launcher.text.rememberWords()
    val copyLines = remember(list, copyWords) { com.joeysretro.joey64.launcher.library.CopyLabels.of(copyWords, list) }
    // keepPlace: the game focus lands on, read as the grid is made (null: the first game, as before).
    val landId = remember(list, landOn) { (if (keepPlace) model.libraryFocus else landOn)?.takeIf { id -> list.any { it.id == id } } }
    val landing = LocalFocusLanding.current
    fun keep(g: LibraryGame) { if (keepPlace) model.libraryFocus = g.id; onFocused(g.id) }
    // The game whose tile has focus, for Start; null while focus is elsewhere.
    var focusedGame by remember { mutableStateOf<LibraryGame?>(null) }
    // B on a game's page opened from its options opens them again on that row (A8); the grid is made again under them.
    val optionsBack = remember { model.takeOptionsBack() }
    // No options to open again: the page picture the launcher holds over the library can go now (A8).
    if (optionsBack == null) androidx.compose.runtime.SideEffect { model.optionsDrawn() }
    var popup by remember { mutableStateOf(optionsBack?.let { it.first to GamePopup.Options }) }
    var backRow by remember { mutableStateOf(optionsBack?.second) }
    // The same for a popup over the library (a game's Netplay): B there opens the options again on its row.
    val optionsAgain by model.optionsAgain.collectAsStateWithLifecycle()
    LaunchedEffect(optionsAgain) { optionsAgain?.let { (id, row) -> popup = id to GamePopup.Options; backRow = row; model.optionsAgainSeen() } }
    // Versions picked another copy for the tile: focus lands on it again when the popup closes.
    var switched by remember { mutableStateOf(false) }
    // A game's popup closed: focus goes back to its tile. The options reopened after B on a game's page sit over a grid
    // made again under them, whose own restore took the first tile (Odin 3 Portal 2026-11-14: back from Super Mario 64's
    // Saves page, closing its options lit AeroGauge).
    var closedOn by remember { mutableStateOf<Long?>(null) }
    // The library's tiles are keyed by their game (its copies' first id), not by the copy they play, so a pick in
    // Versions keeps the tile, and its focus, in place under the popup (keyed by copy, the old tile went and focus fell
    // to the filter chip; Odin 3 2026-11-11). A key already taken (the list and the folds a moment apart) takes the id.
    val versions = if (keepPlace) model.arranged.collectAsStateWithLifecycle().value?.versions else null
    val keys = remember(list, versions) {
        val used = HashSet<Long>()
        list.associate { g -> g.id to (versions?.get(g.id)?.copies?.minOf { it.id }?.takeIf { used.add(it) }?.let { "v$it" } ?: "i${g.id}") }
    }
    val currentFocused by rememberUpdatedState(focusedGame)
    val search by rememberUpdatedState(onSearch)
    // L2 / R2: the previous / next rail entry (letter, month, played part; 2026-12-11, was a page since 2026-11-11); set by the grid.
    val pageBy = remember { arrayOfNulls<(Int) -> Unit>(1) }
    LaunchedEffect(focusedGame != null) { onFocusGame(focusedGame != null) }
    DisposableEffect(Unit) {
        val handler: (Control) -> Boolean = { control ->
            val g = currentFocused
            when {
                control == Control.Options && g != null -> { popup = g.id to GamePopup.Options; true }
                control == Control.Search -> { search(); true }
                control == Control.PageNext || control == Control.PagePrev -> {
                    pageBy[0]?.invoke(if (control == Control.PageNext) 1 else -1); pageBy[0] != null
                }
                else -> false
            }
        }
        ControlBus.setHandler(handler)
        // Held L2 / R2 keep jumping letters (2026-12-11).
        ControlBus.setRepeat(handler) { control -> pageBy[0]?.invoke(if (control == Control.PageNext) 1 else -1) }
        onDispose { ControlBus.clearRepeat(handler); ControlBus.clearHandler(handler) }
    }
    popup?.let { (id, which) ->
        val g = list.firstOrNull { it.id == id } ?: model.games.value?.firstOrNull { it.id == id }
        if (g == null) { popup = null; androidx.compose.runtime.SideEffect { model.optionsDrawn() } }
        else GamePopups(g, which, model,
            onPopup = { next ->
                popup = next?.let { id to it }
                if (next == null) { backRow = null; closedOn = id }
                if (next == null && switched) { switched = false; if (keepPlace) landing?.arm() }
            },
            backRow = backRow,
            onGame = { next ->
                if (next != id) { switched = true; if (keepPlace) model.libraryFocus = next; onFocused(next) }
                popup = next to GamePopup.Options
            }) { model.playAsked(g) { context.startActivity(it) } }
    }
    run {
        // Focus moving to a row half off screen scrolls it fully in with a row gap to spare, so the
        // selected tile and its outline are never the cut-off ones (grid, 2026-11-04).
        // Compose's default stops with the tile flush against the hint row, outline cut.
        val gap = with(LocalDensity.current) { 16.dp.toPx() }
        val cols = com.joeysretro.joey64.launcher.library.LibraryArrange.columns(LocalScreenLayout.current.boxArtColumns, size)
        // keepPlace: the scroll it had (made again after a game's page, the grid started at the top).
        // A game that moved up while away (Recently played puts the game just played first; a game that started the
        // launcher again in a new process) starts the grid at its row, so it isn't drawn at the old scroll first.
        val start = remember {
            if (!keepPlace) 0 to 0
            else model.libraryScroll.let { s ->
                val at = landId?.let { id -> list.indexOfFirst { it.id == id } } ?: -1
                if (at in 0 until s.first) (if (at < cols) 0 else at - at % cols) to 0 else s
            }
        }
        val gridState = rememberLazyGridState(start.first, start.second)
        // [firstTileInView]: the first tile of the top row on screen (game 0 when the grid is at the top).
        var anchorTiles by remember { mutableStateOf(0) }
        val anchor by remember(cols, firstTileInView) { androidx.compose.runtime.derivedStateOf { if (firstTileInView) gridState.firstVisibleItemIndex / cols * cols else 0 } }
        if (keepPlace) LaunchedEffect(gridState) {
            snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }.collect { model.libraryScroll = it }
        }
        // The top row grew in place (its tiles' grey copy line came in with a reload, as box art finished in the 1,231-game
        // test): scrolled down by as much, so what was out of view above stays out of view and the rows below don't move;
        // a row cut off under the filter row was seen once. A row whole at the top (no offset) grows downward as before.
        LaunchedEffect(gridState) {
            var last: Triple<Int, Int, Int>? = null
            snapshotFlow {
                Triple(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset,
                    // The row's height: its tallest tile (a tile without a copy line keeps its own height).
                    gridState.layoutInfo.visibleItemsInfo.let { v -> v.firstOrNull()?.row?.let { r -> v.filter { it.row == r }.maxOf { it.size.height } } } ?: 0)
            }.collect { now ->
                val was = last
                last = now
                if (was != null && was.first == now.first && was.second == now.second && was.second > 0 &&
                    now.third > was.third && !gridState.isScrollInProgress) {
                    gridState.scrollBy((now.third - was.third).toFloat())
                    last = Triple(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, now.third)
                }
            }
        }
        // B on the grid: back to the top as focus goes to the Library's tab on the bar (Back order).
        val toTop by model.toTop.collectAsStateWithLifecycle()
        LaunchedEffect(toTop) { if (toTop > 0) gridState.scrollToItem(0) }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        // Up and Down go by index (the tile [cols] before or after), so the column stays. Compose's own search goes by
        // where tiles are on screen, and with a key held the next row isn't laid out yet: holding Up from the last game
        // landed in another column (2026-11-10). Down from a row with nothing under it goes to the last game.
        var focusedIndex by remember { mutableStateOf(-1) }
        // A page went past a rail entry (its index), with when, so a repeat restarts.
        var flash by remember { mutableStateOf<Pair<Int, Long>?>(null) }
        val listNow by rememberUpdatedState(list)
        // Moving focus to a game by its place in the list (Up, Down, a page, a reorder), the JoeyOS way (docs/input-rewrite.md:
        // no frame waits, no retries): the target is marked and armed, scrolled in if it isn't on screen, and its tile asks
        // for focus itself once it's composed ([landFocus]). It was a scroll-and-wait loop (withFrameNanos) before.
        val move = remember { FocusLanding(armed = false) }
        var moveTo by remember { mutableStateOf<Long?>(null) }
        fun goTo(to: Int, up: Boolean) {
            val games = listNow
            if (to !in games.indices) return
            moveTo = games[to].id
            move.arm()
            if (gridState.layoutInfo.visibleItemsInfo.none { it.index == to }) scope.launch {
                // One row away: scroll by a row, so the grid moves as it does under Compose's own focus search; further
                // (a page, a reorder): put the target's row in view.
                val visible = gridState.layoutInfo.visibleItemsInfo
                val near = visible.isNotEmpty() && (if (up) to >= visible.first().index - cols else to <= visible.last().index + cols)
                val row = visible.firstOrNull()?.size?.height
                if (near && row != null) gridState.scrollBy((if (up) -1f else 1f) * (row + gap))
                else gridState.scrollToItem(if (up) to else maxOf(0, to - cols * maxOf(1, visible.size / cols - 1)))
            }
        }
        // A tile counts as shown only when the whole of it is: back from a game the grid kept its scroll while Recently
        // played moved the game to the first tile, which then sat under the filter chips with focus on it, partly
        // "visible" (2026-11-26; Odin 3 Portal 2026-11-27, 2048 from the fourth row).
        fun wholeOnScreen(index: Int): Boolean {
            val info = gridState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == index } ?: return false
            return item.offset.y >= 0 && item.offset.y + item.size.height <= info.viewportEndOffset - info.afterContentPadding
        }
        /** Puts [index]'s row at the top; the first row scrolls the grid right back to its start. */
        suspend fun showRow(index: Int) = gridState.scrollToItem(if (index < cols) 0 else index - index % cols)
        // Library rail (liblett mockup, then libletall 2026-12-06):
        // the library's own grid, whenever it doesn't fit on one screen, in every sort.
        val plan = remember(list, look?.sortBy, look?.favouritesFirst) {
            LibraryLetters.plan(list, look?.sortBy ?: com.joeysretro.joey64.launcher.library.SortBy.Name, look?.favouritesFirst == true) }
        // Before the grid's first layout it can't say whether it scrolls, so the rail came in a frame late and the covers
        // narrowed under it (2026-12-07, Fold 8). Until then: whether the rows' covers alone (names left out, the
        // whole screen's height) are taller than the screen, so a grid that surely scrolls has the rail from the start.
        val conf = androidx.compose.ui.platform.LocalConfiguration.current
        val marginDp = JoeyTheme.spacing.margin.value
        // What a cover is decoded for: a tile's width in the grid.
        val tileWidth = with(androidx.compose.ui.platform.LocalDensity.current) { ((conf.screenWidthDp - 2 * marginDp - 16f * (cols - 1)) / cols).dp.roundToPx() }
        val surelyScrolls = remember(list.size, cols, conf.screenWidthDp, conf.screenHeightDp, marginDp) {
            val tileW = (conf.screenWidthDp - 2 * marginDp - 16f * (cols - 1)) / cols
            val rows = (list.size + cols - 1) / cols
            tileW > 0 && rows * (tileW / 1.45f + 16f) > conf.screenHeightDp
        }
        val overflows by remember(surelyScrolls) { androidx.compose.runtime.derivedStateOf {
            if (gridState.layoutInfo.viewportSize.height == 0) surelyScrolls
            else gridState.canScrollForward || gridState.canScrollBackward } }
        val showSide = keepPlace && list.isNotEmpty() && overflows && plan.entries.any { it.present }
        // The lit entry: the focused game's while it's on screen (a jump to H lands on the first H game, whose row can
        // start with an F game), else the top row's.
        // Right after a jump or a page past an entry (the flash), that entry: until focus lands, the top row's entry
        // lit for a frame, so L2 / R2 lit the letter before or after the one jumped to (2026-12-11, Odin 3 Portal).
        val litEntry by remember(plan) { androidx.compose.runtime.derivedStateOf {
            flash?.first?.let { return@derivedStateOf it }
            val f = focusedGame?.let { g -> listNow.indexOfFirst { it.id == g.id } }
                ?.takeIf { i -> gridState.layoutInfo.visibleItemsInfo.any { it.index == i } }
            plan.litAt(f ?: gridState.firstVisibleItemIndex) } }
        val centres = remember(plan) { androidx.compose.runtime.mutableStateMapOf<Int, Float>() }
        var railPicked by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(flash) { if (flash != null) { kotlinx.coroutines.delay(500); flash = null } }
        DisposableEffect(Unit) { onDispose { model.letterRailFocused.value = null } }
        fun jump(k: Int, focus: Boolean) {
            val i = plan.entries.getOrNull(k)?.start ?: return
            if (i !in listNow.indices) return
            // The row first, then the landing, one after the other: goTo's own scroll (up = true moves a row up when the
            // target is near) ran beside showRow and the two fought, so H landed on another row's
            // tile (2026-12-06: picking H landed on Earthworm Jim; Odin 2 Portal, H lit F-Zero X).
            // Once showRow is done the letter's first game is placed, and only the landing is left.
            // A first game already laid out (even partly on screen) is only focused, and the landing
            // brings it in: scrolling its row to the top and the landing pulling it back made the
            // grid bounce at every L2 near the end of the list (2026-12-11, Odin 3 Portal).
            if (focus && gridState.layoutInfo.visibleItemsInfo.any { it.index == i }) { moveTo = listNow[i].id; move.arm(); return }
            scope.launch {
                showRow(i)
                if (focus) { moveTo = listNow[i].id; move.arm() }
            }
        }
        androidx.compose.runtime.SideEffect {
            pageBy[0] = { dir ->
                val from = currentFocused?.let { f -> listNow.indexOfFirst { it.id == f.id } } ?: -1
                val k = if (from >= 0 && !move.pending) plan.jumpFrom(from, dir) else -1
                if (k >= 0) {
                    jump(k, true)
                    if (keepPlace) flash = k to System.nanoTime()
                } else if (from >= 0 && !move.pending && plan.entries.none { it.present }) {
                    val perPage = cols * maxOf(1, gridState.layoutInfo.visibleItemsInfo.size / cols)
                    val to = (from + dir * perPage).coerceIn(0, listNow.lastIndex)
                    if (to != from) {
                        goTo(to, dir < 0)
                        if (keepPlace) plan.litAt(to).takeIf { it >= 0 && it != plan.litAt(from) }?.let { flash = it to System.nanoTime() }
                    }
                }
            }
        }
        // The list changed under the focused game (Recently played puts the game just played first, off screen; found on
        // the Odin 3 Portal 2026-11-11 with nothing lit): its row is scrolled back in and it keeps focus.
        // The focused game left the list (its file is gone, hidden, out of this view): its tile went and focus fell to the top
        // bar. The nearest game still here takes it.
        var tilesBefore by remember { mutableStateOf(emptyList<Pair<Long, String>>()) }
        LaunchedEffect(list) {
            val before = tilesBefore
            tilesBefore = list.map { it.id to keys.getValue(it.id) }
            val g = currentFocused ?: return@LaunchedEffect
            val index = listNow.indexOfFirst { it.id == g.id }
            if (index < 0) {
                val key = before.firstOrNull { it.first == g.id }?.second ?: return@LaunchedEffect
                // The same tile with another copy of the game: it kept its focus.
                if (tilesBefore.any { it.second == key }) return@LaunchedEffect
                val next = com.joeysretro.joey64.launcher.library.LibraryArrange.nearestLeft(before.map { it.second }, tilesBefore.map { it.second }, key)
                focusedGame = null; focusedIndex = -1
                if (next >= 0) goTo(next, up = true)
                return@LaunchedEffect
            }
            if (wholeOnScreen(index)) return@LaunchedEffect
            showRow(index)
            goTo(index, up = true)
        }
        // Gone behind a game it started: the game moves to its new place now, and its row is put in view, while the library
        // is hidden, so coming back shows it there at once with the highlight on it (2026-12-06: the highlight went
        // from the old place to the new one).
        if (keepPlace) androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
            val id = model.hiddenBehindGame() ?: return@LifecycleEventEffect
            model.libraryFocus = id
            // Its place in this grid's own list (a view or filter shows part of the library), sorted again with the play;
            // a list not in the sort's order (Hidden, by name) isn't moved by it (audit 2026-12-06).
            val now = listNow
            val by = look?.sortBy ?: com.joeysretro.joey64.launcher.library.SortBy.Name
            val favs = look?.favouritesFirst == true
            if (com.joeysretro.joey64.launcher.library.LibraryArrange.sort(now, by, favs) != now) return@LifecycleEventEffect
            val index = com.joeysretro.joey64.launcher.library.LibraryArrange.sort(model.withPlaying(now), by, favs).indexOfFirst { it.id == id }
            if (index >= 0 && !wholeOnScreen(index)) gridState.requestScrollToItem(if (index < cols) 0 else index - index % cols)
        }
        LaunchedEffect(closedOn) {
            val c = closedOn ?: return@LaunchedEffect
            closedOn = null
            val index = listNow.indexOfFirst { it.id == c }
            if (index < 0) return@LaunchedEffect
            if (!wholeOnScreen(index)) showRow(index)
            if (currentFocused?.id != c) goTo(index, up = true)
        }
        // The game to land on is off screen (the list changed while away: Recently played puts the game just played
        // first): its row is scrolled in, and focus lands on it as it's composed.
        if (landId != null && landing?.pending == true) LaunchedEffect(landId) {
            val laidOut = snapshotFlow { gridState.layoutInfo }.first { it.visibleItemsInfo.isNotEmpty() }
            val index = listNow.indexOfFirst { it.id == landId }
            if (index >= 0 && laidOut.visibleItemsInfo.none { it.index == index }) gridState.scrollToItem(index)
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(gap) { com.joeysretro.joey64.launcher.components.RowGapSpec(gap) }) {
        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.Box(Modifier.weight(1f).fillMaxHeight()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(cols),
            state = gridState,
            contentPadding = PaddingValues(start = JoeyTheme.spacing.margin, end = JoeyTheme.spacing.margin, top = 11.dp, bottom = 14.dp), // 11 dp: a top-row tile's light-mode outline (~10.5 dp) inside the grid's clip
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
                // Not while a landing is pending: the rail's jump asks a tile for focus from outside the grid, and the
                // restorer sent it to the top row's first tile (J landed on F-Zero X, not Jet Force Gemini; Odin 2 Portal
                // 2026-12-06).
                .then(if (move.pending) Modifier else
                    Modifier.focusRestorer(if (firstTileInView && firstTile != null && anchorTiles > 0) firstTile else FocusRequester.Default))
                .focusGroup().onPreviewKeyEvent { event ->
                val k = event.nativeKeyEvent
                val up = k.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP
                if (!up && k.keyCode != android.view.KeyEvent.KEYCODE_DPAD_DOWN) return@onPreviewKeyEvent false
                // From the focused game's place now: a reorder moves it without a new focus event.
                val from = currentFocused?.let { f -> listNow.indexOfFirst { it.id == f.id } } ?: focusedIndex
                val games = listNow
                if (from !in games.indices) return@onPreviewKeyEvent false
                if (up && from < cols) return@onPreviewKeyEvent false   // the top row: up to the filter chip as before
                if (k.action != android.view.KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent true
                // Still landing on the last one (a held key outruns the layout): wait for it, so the column stays.
                if (move.pending) return@onPreviewKeyEvent true
                val to = when {
                    up -> from - cols
                    from + cols < games.size -> from + cols
                    from / cols < (games.size - 1) / cols -> games.size - 1
                    else -> return@onPreviewKeyEvent true   // the last row: stay
                }
                goTo(to, up)
                true
            },
        ) {
            itemsIndexed(list, key = { _, g -> keys[g.id] ?: "i${g.id}" }) { i, g ->
                // The tile plays another copy now (Versions) and still has focus: Start and the hint row follow it.
                var hasFocus by remember { mutableStateOf(false) }
                if (i == anchor && firstTile != null) androidx.compose.runtime.DisposableEffect(Unit) { anchorTiles++; onDispose { anchorTiles-- } }
                LaunchedEffect(g.id) { if (hasFocus && focusedGame?.id != g.id) { focusedGame = g; focusedIndex = i; keep(g) } }
                GameTile(g, model.cover(g), tileWidth, names, com.joeysretro.joey64.launcher.library.LibraryArrange.title(g, style, tidy), greyed = g.id in greyed,
                    copyLine = copyLines[g.id],
                    modifier = Modifier.initialFocus(land && (if (landId != null) g.id == landId else firstFocus && i == 0))
                    .landFocus(move, g.id == moveTo)
                    .then(if (i == anchor && firstTile != null) Modifier.focusRequester(firstTile) else Modifier),
                    onFocus = { on -> hasFocus = on; if (on) { focusedGame = g; focusedIndex = i; keep(g) } else if (focusedGame?.id == g.id) { focusedGame = null; focusedIndex = -1 } },
                    onOptions = { keep(g); popup = g.id to GamePopup.Options }) { keep(g); model.playAsked(g) { context.startActivity(it) } }
            }
        }
        // The big tile: where A on the rail will jump, or the entry a page just went past.
        val big = railPicked ?: flash?.first
        val bigAt = big?.let { centres[it] }
        if (showSide && big != null && bigAt != null) plan.entries.getOrNull(big)?.let {
            BigLetter(it, bigAt, Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 8.dp)) }
        }
        if (showSide) LetterRail(plan, litEntry, centres,
            onFocused = { model.letterRailFocused.value = if (it) plan.hint else null },
            onPicked = { railPicked = it },
            onLeft = {
                // Back to the games: the focused one if it's still on screen, else the top row's last tile.
                val at = currentFocused?.let { f -> listNow.indexOfFirst { it.id == f.id } }?.takeIf { wholeOnScreen(it) }
                    ?: (gridState.firstVisibleItemIndex / cols * cols + cols - 1).coerceAtMost(listNow.lastIndex)
                goTo(at, up = true)
            },
            onJump = { k, focus -> jump(k, focus) })
        }
        }
    }
}


/**
 * A game's tile: its cover, filling the tile (libretro's are ~1.43:1, the tile 1.45:1, so a sliver
 * is cropped), or without one a plain tile the size and shape of a cover. While a cover loads the
 * tile is plain, so a name doesn't flash up first. Settings › Library › Names (2026-11-08):
 * Only without box art puts [name] on a plain tile, Under the cover puts it under every tile, Off never.
 * [copyLine]: with names under the covers, a game that another tile here shares its name with says which copy it is
 * on a grey line under the name ([com.joeysretro.joey64.launcher.library.CopyLabels], mockup A, 2026-11-11).
 */
@Composable
private fun GameTile(game: LibraryGame, cover: com.joeysretro.joey64.launcher.boxart.Cover?, width: Int, names: com.joeysretro.joey64.launcher.library.NamesMode, name: String,
                     greyed: Boolean = false, copyLine: String? = null, modifier: Modifier = Modifier, onFocus: (Boolean) -> Unit,
                     onOptions: () -> Unit, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    LaunchedEffect(focused) { onFocus(focused) }
    val picture by rememberCover(cover, width)
    val shape = RoundedCornerShape(4.dp)
    // Focus brings only the cover into view, and the name under it is taller than the row gap: the bottom row's
    // names were cut off by the hint row (2026-11-10). The whole tile comes into view instead.
    val described = if (copyLine != null) stringResource(R.string.library_tile_name_copy, name, copyLine) else name
    val unreachable = stringResource(R.string.library_tile_unreachable)
    val finished = stringResource(R.string.library_filter_finished)
    Column(modifier.fillMaxWidth().revealWholeOnFocus()) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.45f)
            .coverSelection(focused)
            .joeyFill(c.chip, shape)
            .pressable(source, onLongClick = onOptions, onClick = onClick)
            // TalkBack (code audit 3, M33): the game's name, picture or not, and why it's greyed.
            .semantics { contentDescription = described; if (greyed) stateDescription = unreachable else if (game.finishedAt != null) stateDescription = finished },
        contentAlignment = Alignment.Center,
    ) {
        val p = picture
        when {
            // Greyed while its ROMs folder can't be reached (problem screens 2026-11-08, screen 3).
            p != null -> Image(p, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(shape),
                alpha = if (greyed) 0.35f else 1f,
                colorFilter = if (greyed) androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }) else null)
            cover == null && names == com.joeysretro.joey64.launcher.library.NamesMode.NoArt ->
                Text(name, style = JoeyTheme.type.tile, color = if (greyed) c.textFaint else c.textSecondary, textAlign = TextAlign.Center,
                    maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp).clearAndSetSemantics { })
        }
        // Finished (mockup 2026-12-26): a tick in the cover's corner.
        if (game.finishedAt != null) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(18.dp).joeyFill(c.gold, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_tick), contentDescription = null, tint = com.joeysretro.joey64.launcher.theme.DarkColors.surface, modifier = Modifier.size(12.dp))
        }
    }
    if (names == com.joeysretro.joey64.launcher.library.NamesMode.Under) {
        // The focused game's name scrolls when it doesn't fit (2026-11-10);
        // the others end in "...".
        Text(name, style = JoeyTheme.type.note, color = if (focused) c.focusedName else if (greyed) c.textFaint else c.textSecondary, maxLines = 1,
            overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = JoeyTheme.spacing.coverNameGap, start = 2.dp, end = 2.dp).clearAndSetSemantics { }
                .then(if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE, animationMode = MarqueeAnimationMode.Immediately,
                    initialDelayMillis = 900, repeatDelayMillis = 1_500) else Modifier))
        // Which copy it is, grey in the label style; it stays grey when focused and scrolls like the name.
        if (copyLine != null) Text(copyLine, style = JoeyTheme.type.label, color = if (greyed) c.textFaint else c.textDim, maxLines = 1,
            overflow = if (focused) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp).clearAndSetSemantics { }
                .then(if (focused) Modifier.basicMarquee(iterations = Int.MAX_VALUE, animationMode = MarqueeAnimationMode.Immediately,
                    initialDelayMillis = 900, repeatDelayMillis = 1_500) else Modifier))
    }
    }
}

/**
 * No connection when covers were due (2026-11-05, scratchpad build_offline.py): once per
 * scan that finds new games and can't connect. Covers then fill in by themselves once online.
 * The text also names cheats; they say so once cheats download (Phase 6).
 */
@Composable
private fun OfflinePopup(onOk: () -> Unit) {
    JoeyDialog(onDismiss = onOk, hints = listOf(Hint("A", stringResource(R.string.hint_ok)), Hint("B", stringResource(R.string.hint_close))), width = 440.dp) {
        Column {
            PopupTitle(stringResource(R.string.library_offline_title))
            PromptText(AnnotatedString(stringResource(R.string.library_offline_text)))
            JoeyOption(stringResource(R.string.common_ok), modifier = Modifier.initialFocus(), onClick = onOk)
        }
    }
}

/**
 * Play on a game with states, Continue on Play on Ask (E4 2026-11-11, scratchpad build_contplay.py /
 * contplay_mock.png): Where you quit (focused), OLDER QUIT SAVES, SLOTS, each with its
 * picture and date, then Start fresh (the cover). The big picture follows focus. A plays, B closes and nothing
 * starts; Y (Always do this, only on Where you quit and Start fresh) sets Continue on Play and starts.
 * [onAnswer]: (slot or [FRESH], always), or (null, false) for B.
 */
@Composable
internal fun CarryOnPopup(ask: LibraryModel.AskContinue, model: LibraryModel, onAnswer: (Int?, Boolean) -> Unit) {
    val cover by com.joeysretro.joey64.launcher.boxart.rememberCover(model.cover(ask.game))
    PickStartPopup(ask.game.shown, ask.states, ask.focus, cover, onAnswer)
}

/**
 * [CarryOnPopup]'s drawing, shared with the game screen (2026-11-30: Continue on Play's Ask asks in Joey64 however
 * the game was started, a start from another launcher too): [title] the game's, [states] as `carryOnStates` gives
 * them, [focus] the row to land on (null: the first), [cover] for Start fresh (null: an empty box).
 */
@Composable
internal fun PickStartPopup(gameTitle: String, states: List<com.joeysretro.joey64.states.GameStates.SlotFile>, focus: Int?,
                            cover: androidx.compose.ui.graphics.ImageBitmap?, onAnswer: (Int?, Boolean) -> Unit) {
    val c = JoeyTheme.colors
    val now = remember { System.currentTimeMillis() }
    val landOn = focus?.takeIf { f -> states.any { it.slot == f } } ?: states.first().slot
    var focused by remember { mutableStateOf(landOn) }
    val pictures = remember(states) {
        states.associate { s -> s.slot to s.picture?.let { p -> com.joeysretro.joey64.states.GameStates.decodePreview(p)?.asImageBitmap() } }
    }
    val canAlways = focused == com.joeysretro.joey64.states.StateSlots.AUTO || focused == FRESH
    val narrow = com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings
    val w = com.joeysretro.joey64.launcher.text.rememberWords()
    fun name(slot: Int) = if (slot == com.joeysretro.joey64.states.StateSlots.AUTO) w.get(R.string.library_start_auto)
        else states.firstOrNull { it.slot == slot }?.label?.name?.ifEmpty { null } ?: com.joeysretro.joey64.states.StateSlots.label(w, slot)
    fun date(at: Long): String {
        val d = com.joeysretro.joey64.launcher.ingame.SlotDates.withTime(w, at, now)
        return if (now - at < 24 * 60 * 60 * 1000L) w.get(R.string.library_start_date_ago, d, quitAgo(at, now, w)) else d
    }
    JoeyDialog(
        onDismiss = { onAnswer(null, false) },
        hints = listOfNotNull(Hint("A", stringResource(R.string.hint_play)), if (canAlways) Hint("Y", stringResource(R.string.hint_always_do_this)) else null, Hint("B", stringResource(R.string.hint_close))),
        width = if (narrow) 440.dp else 760.dp,
        onPadButton = { key -> if (key == android.view.KeyEvent.KEYCODE_BUTTON_Y && canAlways) onAnswer(focused, true) },
    ) {
        Column {
            PopupTitle(com.joeysretro.joey64.launcher.components.gameName(gameTitle), stringResource(R.string.library_start_note))
            Row(Modifier.padding(horizontal = 10.dp).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(if (narrow) 1f else 0.46f).verticalScroll(rememberScrollState())) {
                    var lastGroup = ""
                    for (s in states) {
                        val group = when {
                            s.slot == com.joeysretro.joey64.states.StateSlots.AUTO -> ""
                            com.joeysretro.joey64.states.StateSlots.isAuto(s.slot) -> w.get(R.string.library_start_older_auto)
                            else -> w.get(R.string.library_start_slots)
                        }
                        if (group != lastGroup && group.isNotEmpty()) com.joeysretro.joey64.launcher.components.SectionLabel(group)
                        lastGroup = group
                        CarryOnRow(name(s.slot), date(s.savedAt!!), pictures[s.slot], true,
                            Modifier.initialFocus(s.slot == landOn).onFocusChanged { if (it.hasFocus) focused = s.slot }) { onAnswer(s.slot, false) }
                    }
                    Spacer(Modifier.height(8.dp))
                    CarryOnRow(stringResource(R.string.library_start_fresh), stringResource(R.string.library_start_fresh_detail), null, false,
                        Modifier.onFocusChanged { if (it.hasFocus) focused = FRESH }) { onAnswer(FRESH, false) }
                }
                if (!narrow) Column(Modifier.weight(0.54f)) {
                    val shape = RoundedCornerShape(6.dp)
                    // The picture gets the height the name and two lines under it leave: on a TV (the safe area) the full
                    // 4:3 at the column's width pushed them below the popup (Thor as a TV, 2026-11-12). Kept 4:3; with room
                    // it is the column's width, as before.
                    Box(Modifier.weight(1f, fill = false).aspectRatio(4f / 3f, matchHeightConstraintsFirst = true).clip(shape)
                        .joeyFill(c.chip, shape), contentAlignment = Alignment.Center) {
                        val big = if (focused == FRESH) cover else pictures[focused]
                        if (big != null) Image(big, contentDescription = null,
                            contentScale = if (focused == FRESH) ContentScale.Fit else ContentScale.Crop,
                            modifier = if (focused == FRESH) Modifier.fillMaxSize().padding(24.dp) else Modifier.fillMaxSize())
                    }
                    val at = states.firstOrNull { it.slot == focused }?.savedAt
                    Text(if (focused == FRESH) stringResource(R.string.library_start_fresh) else name(focused), style = JoeyTheme.type.rowBold, color = c.text, modifier = Modifier.padding(top = 8.dp))
                    Text(if (focused == FRESH) stringResource(R.string.library_start_fresh_note) else at?.let(::date).orEmpty(),
                        // Two lines kept for it whichever row has focus, so the popup doesn't grow on Start fresh (Thor 2026-11-12).
                        style = JoeyTheme.type.small, color = c.textDim, minLines = 2, maxLines = 2)
                }
            }
        }
    }
}

/** One row of [CarryOnPopup]: the state's small picture, its name and date; Start fresh has no picture ([pictured] false). */
@Composable
private fun CarryOnRow(title: String, detail: String, picture: androidx.compose.ui.graphics.ImageBitmap?, pictured: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    com.joeysretro.joey64.launcher.components.JoeyRow(title, modifier, detail = detail, leading = if (!pictured) null else { _ ->
        Box(Modifier.size(52.dp, 39.dp).clip(RoundedCornerShape(3.dp)).joeyFill(c.chip, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
            if (picture != null) Image(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }, onClick = onClick)
}

/** "2 hours ago", "yesterday" ... for the Ask popup. */
internal fun quitAgo(at: Long, now: Long, w: com.joeysretro.joey64.launcher.text.Words): String {
    val min = ((now - at) / 60_000L).coerceAtLeast(0)
    return when {
        min < 1 -> w.get(R.string.library_ago_under_a_minute)
        min == 1L -> w.get(R.string.library_ago_a_minute)
        min < 60 -> min.toInt().let { w.plural(R.plurals.library_ago_minutes, it, it) }
        min < 120 -> w.get(R.string.library_ago_an_hour)
        min < 24 * 60 -> (min / 60).toInt().let { w.plural(R.plurals.library_ago_hours, it, it) }
        min < 48 * 60 -> w.get(R.string.library_ago_yesterday)
        else -> (min / (24 * 60)).toInt().let { w.plural(R.plurals.library_ago_days, it, it) }
    }
}

/** Sort by's name on the Library's Sort chip. */
@androidx.annotation.StringRes
internal fun sortLabel(s: com.joeysretro.joey64.launcher.library.SortBy): Int = s.label

/**
 * After a game closed without quitting (problem screens, 2026-11-05): carry on from the
 * recovery state, or drop it. [onAnswer] true = Continue, false = Delete it (the state is deleted),
 * null = Not now (B and a tap outside too): the state stays and isn't asked about again until Joey64 is opened the next time.
 * Over the game screen too, before a start from outside Joey64, where Not now starts the game as if there were no such state.
 * A game Android ended in the background was saved when it was left, so nothing was lost: it says when, not how long before.
 */
@Composable
internal fun RecoveryPopup(gameTitle: String, minutesBefore: Int, leftAt: Long, onAnswer: (Boolean?) -> Unit) {
    // Hours from an hour, days from two days (a Flip's state, 2026-12-07, read "7585 minutes before it closed").
    val ago = when (val m = minutesBefore) {
        0 -> stringResource(R.string.library_recovery_less_than_a_minute)
        in 1 until 60 -> pluralStringResource(R.plurals.library_recovery_minutes, m, m)
        in 60 until 48 * 60 -> (m / 60).let { pluralStringResource(R.plurals.library_recovery_hours, it, it) }
        else -> (m / (24 * 60)).let { pluralStringResource(R.plurals.library_recovery_days, it, it) }
    }
    JoeyDialog(onDismiss = { onAnswer(null) }, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.library_recovery_not_now))), width = 440.dp) {
        Column {
            val game = com.joeysretro.joey64.launcher.components.gameName(gameTitle)
            PopupTitle(if (leftAt > 0L) stringResource(R.string.library_recovery_background_title, game) else stringResource(R.string.library_recovery_title))
            // The game's name in bold, wherever the sentence puts it.
            val text = if (leftAt > 0L) backgroundText(leftAt) else stringResource(R.string.library_recovery_text, game, ago)
            val at = text.indexOf(game)
            val bold = JoeyTheme.colors.text
            PromptText(androidx.compose.ui.text.buildAnnotatedString {
                append(text)
                if (at >= 0) addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = bold), at, at + game.length)
            })
            JoeyOption(stringResource(R.string.library_recovery_continue), modifier = Modifier.initialFocus()) { onAnswer(true) }
            JoeyOption(stringResource(R.string.library_recovery_not_now)) { onAnswer(null) }
            JoeyOption(stringResource(R.string.library_recovery_delete)) { onAnswer(false) }
        }
    }
}

/** "It was saved when you left it at 4:54 PM. ...", the time as the device writes it, with the date on another day. */
@Composable
private fun backgroundText(leftAt: Long): String {
    val context = LocalContext.current
    val at = java.util.Date(leftAt)
    val time = android.text.format.DateFormat.getTimeFormat(context).format(at)
    return if (android.text.format.DateUtils.isToday(leftAt)) stringResource(R.string.library_recovery_background_text, time)
        else stringResource(R.string.library_recovery_background_text_date, android.text.format.DateFormat.getMediumDateFormat(context).format(at), time)
}

/** The work line's place: from [end], where the chips do, clear of the last one, to a little past the page's own end. */
private fun Modifier.workPlace(end: Int, tall: Int): Modifier = layout { m, c ->
    val past = com.joeysretro.joey64.launcher.components.WORK_PAST.roundToPx()
    val room = (c.maxWidth + past - end - 12.dp.roundToPx()).coerceAtLeast(0)
    val p = m.measure(androidx.compose.ui.unit.Constraints(maxWidth = room, minHeight = tall, maxHeight = tall))
    layout(p.width, tall) { p.place(past, 0) }
}
