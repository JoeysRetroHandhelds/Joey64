package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import com.joeysretro.joey64.launcher.components.TwoColumns
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.core.net.toUri
import androidx.compose.foundation.horizontalScroll
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import com.joeysretro.joey64.launcher.components.tabScroll
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.InfoRow
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PageChip
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.components.rowSelection
import com.joeysretro.joey64.launcher.components.rowTextColor
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.launcher.update.AppUpdates
import com.joeysretro.joey64.launcher.update.UpdateModel
import com.joeysretro.joey64.launcher.update.UpdateModel.RowState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.joeysretro.joey64.JLog
import androidx.annotation.StringRes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords

/** The Settings tabs, in their order. */
enum class SettingsTab(@StringRes val label: Int, /** The panel's help while the tab row has focus (2026-11-12, F5). */ @StringRes val help: Int) {
    General(R.string.settings_tab_general, R.string.settings_tab_general_help),
    Video(R.string.settings_tab_video, R.string.settings_tab_video_help),
    Emulation(R.string.settings_tab_emulation, R.string.settings_tab_emulation_help),
    Audio(R.string.settings_tab_audio, R.string.settings_tab_audio_help),
    Saves(R.string.settings_tab_saves, R.string.settings_tab_saves_help),
    Library(R.string.settings_tab_library, R.string.settings_tab_library_help),
    RetroAchievements(R.string.settings_tab_ra, R.string.settings_tab_ra_help),
}

/** The tabs whose settings a game can have its own of: Settings for is their first row. */
private val PER_GAME = setOf(SettingsTab.Video, SettingsTab.Emulation, SettingsTab.Audio)

/** The tab row's line after a tab's help, as Controls' tab row says it. */
internal val TAB_ROW_HELP = R.string.settings_tab_row_help
/** The Settings for row's help in the panel. */
internal val CHIP_HELP = R.string.settings_chip_help

/**
 * Settings: seven tabs with the rows people use, and pages inside them ([SettingsPage]) for the rest. L2 / R2 (or a tap)
 * move between the tabs; a page keeps the tab row with its name under it, and Back goes to the row it was opened from.
 * Video, Emulation and Audio start with Settings for: every game (Global) or one.
 */
@Composable
fun SettingsScreen(updates: UpdateModel, library: com.joeysretro.joey64.launcher.LibraryModel, onHints: (List<Hint>) -> Unit, onImport: () -> Unit = {}, onFzImport: () -> Unit = {}, startTab: SettingsTab = SettingsTab.entries.first(), startRow: String? = null,
                   /** Video's game chip to start on (save name, title): a texture pack notification tapped. */
                   startTarget: Pair<String, String>? = null,
                   /** A row to land on and light, as a search result does: Controls' Search settings (queue 39). */
                   startSeek: String? = null, startPage: SettingsPage? = null, onClose: () -> Unit) {
    var tab by remember { mutableStateOf(startTab) }
    val pages = remember { PageState(startPage ?: SettingsPage.ImportExport.takeIf { startTab == SettingsTab.Saves && (startRow == "import" || startRow == "fzimport") }, byHand = true) }
    // Settings search (setsearch mockup 2026-12-06): Y opens it on every tab,
    // and the tabs' Reset to default / Use global moved to X. A result opens its tab with focus on the row ([seek]);
    // B there goes back to the tab searched from ([cameFrom]), as the mockup's last screen says.
    var searching by remember { mutableStateOf(false) }
    val seek = remember { com.joeysretro.joey64.launcher.components.RowSeek().also { it.label = startSeek } }
    var cameFrom by remember { mutableStateOf<Pair<SettingsTab, SettingsPage?>?>(null) }
    // The row Y was pressed on: B back from a result lands there, as Controls does (release audit 0.2.13, M3; ee21bff1).
    var searchedFrom by remember { mutableStateOf<String?>(null) }
    // That return isn't lit: only a search result is.
    var returning by remember { mutableStateOf(false) }
    val rowActions = com.joeysretro.joey64.launcher.components.LocalRowActions.current
    var target by remember { mutableStateOf<String?>(startTarget?.first) }
    var targetTitle by remember { mutableStateOf<String?>(startTarget?.second) }
    var controls by remember { mutableStateOf<SearchRow?>(null) }
    // Saves › Storage's page, opened over the tabs; [fromStorage]: its Texture packs row went to Video, B comes back to it.
    var storage by remember { mutableStateOf(false) }
    var fromStorage by remember { mutableStateOf(false) }
    var savesRow by remember { mutableStateOf<String?>(null) }
    val landing = LocalFocusLanding.current
    val words = rememberWords()
    val context = LocalContext.current
    /** To a tab or straight to a page of it; the way back a search result left is dropped. */
    fun go(to: SettingsTab, page: SettingsPage? = null) { cameFrom = null; fromStorage = false; tab = to; pages.go(page) }
    fun pick(row: SearchRow) {
        searching = false
        controls = row.takeIf { it.tab == null }
        val destination = row.tab ?: return
        JLog.i("Joey64Settings", "search: to ${destination.name} › ${row.label}")
        // Off the tabs that show whose settings these are, a result is every game's.
        if (destination in PER_GAME && tab !in PER_GAME) { target = null; targetTitle = null }
        val (label, also) = SettingsSearch.landsOn(words, row, target != null, continueFromShown(context))
        seek.seek(label, also)
        if (destination != tab || row.page != pages.page) { cameFrom = tab to pages.page; fromStorage = false; tab = destination; pages.go(row.page) }
    }
    if (controls != null) {
        ControlsScreen(onHints, onSearchPick = ::pick, start = controls, game = target, gameTitle = targetTitle) {
            controls = null
            searchedFrom?.let { returning = true; seek.seek(it) }
            searchedFrom = null
        }
        return
    }
    if (storage) {
        val packs = stringResource(R.string.video_row_texture_packs)
        StorageScreen(if (fromStorage) com.joeysretro.joey64.saves.StorageUse.Kind.TexturePacks else null, onHints, onTexturePacks = {
            storage = false; fromStorage = true; target = null; targetTitle = null
            seek.seek(packs, emptyList()); cameFrom = SettingsTab.Saves to null; tab = SettingsTab.Video; pages.go(null)
        }, onTab = { storage = false; savesRow = null; landing?.arm(); go(it) }) { storage = false; fromStorage = false; savesRow = "storage" }
        return
    }
    BackHandler {
        val back = cameFrom
        when {
            // A page opened from its row, over a search result's tab or not: back onto that row.
            pages.page != null && pages.byHand -> { landing?.arm(); pages.close() }
            back != null && fromStorage -> { cameFrom = null; tab = SettingsTab.Saves; pages.go(null); storage = true }
            back != null -> {
                cameFrom = null
                val row = searchedFrom
                if (row != null) { returning = true; seek.seek(row) } else landing?.arm()
                searchedFrom = null
                tab = back.first; pages.go(back.second, hand = true)
            }
            pages.page != null -> { landing?.arm(); pages.close() }
            else -> onClose()
        }
    }
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    var gamesPopup by remember { mutableStateOf(0) } // 1 = Video for / Audio for, 2 = Pick a game
    // The open tab's own buttons (Video: Y), offered what Settings doesn't use itself.
    var tabControl by remember { mutableStateOf<((Control) -> Boolean)?>(null) }
    val videoStore = remember { com.joeysretro.joey64.video.VideoStore(context) }
    val audioStore = remember { com.joeysretro.joey64.audio.AudioStore(context) }
    val emuStore = remember { com.joeysretro.joey64.emulation.EmuStore(context) }
    val perGame = tab in PER_GAME
    // Start: Reset tab (mockup B, 2026-11-07), its pages with it; on a page only that page. Library, RetroAchievements and About have nothing to reset.
    // Not while Saves runs a backup, restore or move: the tab is built again after a reset, which would stop it.
    var savesBusy by remember { mutableStateOf(false) }
    val resettable = tab in RESETTABLE && pages.page.let { it == null || pageResets(it, target != null) } && !(tab == SettingsTab.Saves && savesBusy)
    val canReset by androidx.compose.runtime.rememberUpdatedState(resettable)
    var resetAsk by remember { mutableStateOf(false) }
    // Bumped by a reset: the tab is built again and reads its settings anew.
    var resetGen by remember { mutableIntStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    // The tab row has focus: its own hints. The tab's hints are kept for when focus goes back down.
    var onTabs by remember { mutableStateOf(false) }
    var pageHints by remember { mutableStateOf(listOf(Hint("B", words.get(R.string.hint_back)))) }
    LaunchedEffect(onTabs, pageHints, words) { onHints(when {
        onTabs -> listOf(Hint("A", words.get(R.string.hint_open)), Hint("B", words.get(R.string.hint_back)))
        else -> withSearchHint(words, pageHints)
    }) }
    // The row a result went to is lit for a second; a row that isn't there (a TV leaves some out) is given up on.
    LaunchedEffect(seek.lit) { if (seek.lit != null) { if (returning) returning = false else delay(1200); seek.lit = null } }
    LaunchedEffect(seek.label) { if (seek.label != null) { delay(1500); if (seek.label != null) { seek.label = null; returning = false; landing?.arm() } } }
    val setHints: (List<Hint>) -> Unit = { pageHints = it }
    // Each tab lands focus on its first row as it opens (L1 / R1); one opened from the tab row keeps focus there.
    LaunchedEffect(tab) { if (!onTabs && seek.label == null) landing?.arm() }
    // A reset builds the tab again: focus lands on its first row, not the rail.
    LaunchedEffect(resetGen) { if (resetGen > 0) landing?.arm() }
    DisposableEffect(Unit) {
        val handler: (Control) -> Boolean = { ctl ->
            val tabs = SettingsTab.entries
            when (ctl) {
                // Armed here, at the press: by the time LaunchedEffect(tab) runs, the old page's focused row is gone
                // and focus may have fallen onto the tab row, which skipped the landing (outline left on the tabs).
                // L2 / R2 too (2026-11-13): in the launcher L1 / R1 move along the top bar, so they are the tabs' keys.
                Control.TabPrev, Control.PagePrev -> { if (!onTabs) landing?.arm(); go(tabs[(tab.ordinal + tabs.size - 1) % tabs.size]); true }
                Control.TabNext, Control.PageNext -> { if (!onTabs) landing?.arm(); go(tabs[(tab.ordinal + 1) % tabs.size]); true }
                Control.Options -> { if (canReset) resetAsk = true; true }
                // Not inside a row's choices, where the hints have no Y (release audit 0.2.13, M4).
                Control.Search -> { if (!insideChoices(words, pageHints)) { searchedFrom = rowActions?.focused?.title; searching = true }; true }
                // The tabs still read their reset as Control.Search; X is that button now.
                // Not inside a row's choices, as Y: the hints there have no X.
                Control.Extra -> insideChoices(words, pageHints) || tabControl?.invoke(Control.Search) ?: false
                else -> tabControl?.invoke(ctl) ?: false
            }
        }
        ControlBus.push(handler)
        onDispose { ControlBus.pop(handler) }
    }
    val gameName = targetTitle?.let { com.joeysretro.joey64.launcher.components.gameName(it) } ?: target
    val nav = PageNav(pages.page, pages.from, if (perGame) ForGame(gameName ?: stringResource(R.string.settings_global), target != null) { gamesPopup = 1 } else null,
        close = { pages.close() }) { landing?.arm(); onTabs = false; pages.open(it) }
    // The tab row first under the bar: 2 dp + the row's own 6 (room for the focus outline), 8 dp in all (2026-11-12; it was 20).
    Column(Modifier.fillMaxSize().padding(horizontal = s.margin).padding(top = 2.dp, bottom = 8.dp)) {
        var focusedTab by remember { mutableIntStateOf(0) }
        val open = pages.page
        SettingsTabs(SettingsTab.entries.map { stringResource(it.label) }, tab.ordinal, onFocused = { onTabs = it }, onTabFocused = { focusedTab = it }) { go(SettingsTab.entries[it]) }
        if (open != null) PageHeading(stringResource(open.label), gameName.takeIf { perGame })
        val tabHelp = if (onTabs) SettingsTab.entries[focusedTab].let { com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(it.label),
                stringResource(R.string.settings_help_and_tab_row, stringResource(it.help), stringResource(TAB_ROW_HELP))) }
            else com.joeysretro.joey64.launcher.components.LocalPanelHelp.current
        androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalPanelHelp provides tabHelp,
            com.joeysretro.joey64.launcher.components.LocalRowSeek provides seek) {
        key(tab, target, resetGen) {
            if (!perGame && open != SettingsPage.Overlay && open != SettingsPage.Notifications) tabControl = null
            val onHints = setHints
            val hints: (List<Hint>) -> Unit = { onHints(if (resettable) withResetHint(words, it, open != null) else it) }
            when (tab) {
                SettingsTab.General -> when (open) {
                    SettingsPage.Overlay, SettingsPage.Notifications -> key(open) { OnScreenTab(open, hints, { tabControl = it }, Modifier.weight(1f)) }
                    SettingsPage.About -> AboutTab(updates, onHints, Modifier.weight(1f))
                    else -> GeneralTab(updates, nav, hints, Modifier.weight(1f))
                }
                SettingsTab.Video -> VideoTab(target, hints, { tabControl = it }, Modifier.weight(1f), start = if (startTarget != null && startRow == "tex") "tex" else null, nav = nav)
                SettingsTab.Emulation -> EmulationTab(target, hints, { tabControl = it }, Modifier.weight(1f), nav = nav)
                SettingsTab.Audio -> AudioTab(target, hints, { tabControl = it }, Modifier.weight(1f), nav = nav)
                SettingsTab.Saves -> SavesTab(hints, onImport, Modifier.weight(1f),
                    savesRow ?: startRow, onBusy = { savesBusy = it }, onFzImport = onFzImport, onStorage = { fromStorage = false; storage = true }, nav = nav)
                SettingsTab.Library -> LibraryTab(library, onHints, Modifier.weight(1f), nav)
                SettingsTab.RetroAchievements -> RaTab(onHints, Modifier.weight(1f), nav)
            }
        }
        }
    }
    // On Video, Emulation and Audio with a game chosen (release audit 0.2.13, M2): values as they show them for it, and their
    // rows a game can't have its own of left out; the other tabs' rows are listed as ever, and from those tabs every row is.
    if (searching) SettingsSearchPopup(onDismiss = { searching = false }, gameSave = target.takeIf { perGame }, otherTabs = true, onPick = ::pick)
    /** The game picked in Settings for: the tab is built again for it, with focus back on that row. */
    fun chose(save: String?, title: String?) { landing?.arm(); target = save; targetTitle = title; gamesPopup = 0 }
    when (gamesPopup) {
        1 -> if (tab == SettingsTab.Emulation) GamesForPopup(stringResource(R.string.settings_for), stringResource(R.string.settings_games_for_note), target,
            gamesWithOwn = { emuStore.gamesWithOwn() }, changeCount = { emuStore.game(it)?.size ?: 0 },
            what = stringResource(R.string.settings_games_for_what_emulation), onDismiss = { gamesPopup = 0 },
            onPick = ::chose,
            onPickGame = { gamesPopup = 2 }, onRemoved = { emuStore.removeGame(it) })
        else if (tab == SettingsTab.Audio) GamesForPopup(stringResource(R.string.settings_for), stringResource(R.string.settings_games_for_audio_note), target,
            gamesWithOwn = { audioStore.gamesWithOwn() }, changeCount = { audioStore.game(it)?.size ?: 0 },
            what = stringResource(R.string.settings_games_for_what_audio), onDismiss = { gamesPopup = 0 },
            onPick = ::chose,
            onPickGame = { gamesPopup = 2 }, onRemoved = { audioStore.removeGame(it) })
        else GamesForPopup(stringResource(R.string.settings_for), stringResource(R.string.settings_games_for_note), target,
            gamesWithOwn = { videoStore.gamesWithOwn() }, changeCount = { videoStore.game(it)?.size ?: 0 },
            what = stringResource(R.string.settings_games_for_what_video), onDismiss = { gamesPopup = 0 },
            onPick = ::chose,
            onPickGame = { gamesPopup = 2 }, onRemoved = { videoStore.removeGame(it) })
        2 -> PickGamePopup(stringResource(R.string.settings_pick_game_note), { gamesPopup = 1 }, onPick = ::chose)
    }
    if (resetAsk) {
        val close = { resetAsk = false }
        val page = pages.page
        val tabName = stringResource(page?.label ?: tab.label)
        fun done() { resetAsk = false; resetGen++; JLog.i("Joey64Settings", "reset ${page?.let { "page ${it.name}" } ?: "tab ${tab.name}"}${if (target != null) " for a game" else ""}") }
        val game = target
        if (perGame && game != null) {
            // A game picked in the chip: drop its own settings on this tab, as X on it in the chip's list does.
            val name = targetTitle ?: game
            val n = if (page != null) pageChanges(context, page, game) else when (tab) {
                SettingsTab.Video -> videoStore.game(game)?.size ?: 0
                SettingsTab.Emulation -> emuStore.game(game)?.size ?: 0
                else -> audioStore.game(game)?.size ?: 0
            }
            if (n == 0) NothingToResetPopup(stringResource(R.string.settings_reset_game_none_title, name, tabName),
                stringResource(R.string.settings_reset_game_none_text, tabName), close)
            else ResetTabPopup(stringResource(R.string.settings_reset_game_title, name),
                stringResource(R.string.settings_reset_game_text, changesGo(words, n, stringResource(if (page != null) R.string.settings_reset_where_on_this_page else R.string.settings_reset_where_on_this_tab)), tabName),
                stringResource(R.string.settings_reset_keep_its), stringResource(R.string.settings_reset_use_global), close) {
                if (page != null) resetPage(context, page, game) else when (tab) {
                    SettingsTab.Video -> videoStore.removeGame(game)
                    SettingsTab.Emulation -> emuStore.removeGame(game)
                    else -> audioStore.removeGame(game)
                }
                done()
            }
        } else {
            val note = when {
                page == SettingsPage.Overlay || page == SettingsPage.FastForward -> stringResource(R.string.settings_reset_note)
                else -> when (tab) {
                SettingsTab.Video, SettingsTab.Emulation, SettingsTab.Audio -> stringResource(R.string.settings_reset_note_per_game, tabName)
                SettingsTab.General -> stringResource(R.string.settings_reset_note_onscreen)
                SettingsTab.Saves -> stringResource(R.string.settings_reset_note_saves)
                else -> stringResource(R.string.settings_reset_note)
                }
            }
            ResetTabPopup(stringResource(R.string.settings_reset_title, tabName), note, stringResource(R.string.settings_reset_keep_mine),
                stringResource(R.string.settings_reset_to_defaults), close) {
                if (page != null) resetPage(context, page, null) else when (tab) {
                    SettingsTab.General -> {
                        val d = com.joeysretro.joey64.launcher.settings.LauncherSettings()
                        val store = com.joeysretro.joey64.launcher.settings.SettingsStore(context)
                        scope.launch { store.setTheme(d.theme); store.setConsoleColour(d.consoleColour); store.setPopupTheme(d.popupTheme); store.setKeyboard(d.keyboard); store.setBigDownloads(d.bigDownloads) }
                        com.joeysretro.joey64.onscreen.OnScreenStore(context).save(com.joeysretro.joey64.onscreen.OnScreen())
                        resetPopups(context)
                        // Language back to Match system too (every row of the tab); it restarts the launcher's screen
                        if (com.joeysretro.joey64.launcher.text.AppLanguage.chosen(context).isNotEmpty()) {
                            var c: android.content.Context = context
                            while (c !is android.app.Activity && c is android.content.ContextWrapper) c = c.baseContext
                            (c as? android.app.Activity)?.let { com.joeysretro.joey64.launcher.text.AppLanguage.choose(it, "") }
                        }
                    }
                    SettingsTab.Video -> { videoStore.saveAll(emptyMap()); resetHdrNumbers(context) }
                    SettingsTab.Emulation -> {
                        emuStore.saveAll(emptyMap())
                        // Its Speed rows live in hotkeys.json: "every row" means them too (code audit 4, E1-M3).
                        com.joeysretro.joey64.controls.ControlsStore(context).let { it.saveHotkeys(it.hotkeys().withSpeedDefaults()) }
                        // And the two sounds on its Fast-forward and rewind page, which are Audio's.
                        audioStore.saveAll(audioStore.all() - FAST_FORWARD_SOUNDS)
                    }
                    // Not the two sounds on Emulation's page.
                    SettingsTab.Audio -> audioStore.saveAll(audioStore.all().filterKeys { it in FAST_FORWARD_SOUNDS })
                    SettingsTab.Saves -> com.joeysretro.joey64.saves.SavesStore(context).save(com.joeysretro.joey64.saves.SavesOptions())
                    else -> {}
                }
                done()
            }
        }
    }
}

/**
 * The page's hints with Settings search's (setsearch mockup screen 1): a row's Reset to default / Use global is
 * on X now, and Y Search settings comes after the first hint. Not while inside a row's choices (its own hints).
 */
internal fun withSearchHint(words: Words, hints: List<Hint>): List<Hint> {
    if (insideChoices(words, hints)) return hints
    val resets = setOf(words.get(R.string.hint_reset_to_default), words.get(R.string.hint_use_global))
    val moved = hints.map { if (it.key == "Y" && it.action in resets) Hint("X", it.action) else it }
    if (moved.any { it.key == "Y" }) return moved
    val at = if (moved.firstOrNull()?.key == "B") 0 else 1
    return moved.take(at) + Hint("Y", words.get(R.string.hint_search_settings)) + moved.drop(at)
}

/** Focus is inside a row's choices (the panel's own hints): no Y Search settings there, shown or pressed. */
internal fun insideChoices(words: Words, hints: List<Hint>): Boolean {
    val toList = words.get(R.string.hint_back_to_the_list)
    return hints.any { it.action == toList }
}

/** The tabs Start resets (mockup B): the ones with settings of their own. */
private val RESETTABLE = setOf(SettingsTab.General, SettingsTab.Video, SettingsTab.Emulation, SettingsTab.Audio, SettingsTab.Saves)

/** Saves' Continue from row is there: Continue on Play is on Always. */
internal fun continueFromShown(context: android.content.Context) =
    com.joeysretro.joey64.saves.SavesStore(context).read().continueOnPlay == com.joeysretro.joey64.saves.ContinueOnPlay.Always

/** Audio's settings on Emulation's Fast-forward and rewind page. */
internal val FAST_FORWARD_SOUNDS = setOf(com.joeysretro.joey64.audio.AudioKey.FfSound, com.joeysretro.joey64.audio.AudioKey.KeepPitch)

/**
 * Settings' tab row, also Game settings' Video, Emulation and Audio and a game's achievement sets: L1 / R1 move along
 * it, a tap picks one, and the D-pad reaches it ([TabRow]: Up from the page, ◀ ▶, A opens). [onFocused]: a tab has focus.
 */
@Composable
internal fun SettingsTabs(
    labels: List<String>, on: Int,
    /** A count after each label, dimmer (a game's set tabs: "Bonus 48"). */
    counts: List<Int?> = emptyList(),
    /** Tabs with a dot after the label (a set with an active challenge). */
    dots: Set<Int> = emptySet(),
    onFocused: ((Boolean) -> Unit)? = null,
    /** The tab that has focus, for the panel's help (F5). */
    onTabFocused: ((Int) -> Unit)? = null,
    /** Focuses the tab in use: a chip above the row points its Down here. */
    entry: androidx.compose.ui.focus.FocusRequester? = null,
    /** Where Up from a tab goes (chips above the row that Compose's search passes over). */
    up: androidx.compose.ui.focus.FocusRequester? = null,
    /** Where Down from a tab goes (the chips under Controls' tabs). */
    down: androidx.compose.ui.focus.FocusRequester? = null,
    onTap: (Int) -> Unit,
) {
    val c = JoeyTheme.colors
    // More tabs than the width holds (eight since Library): the row scrolls, keeping the one in use
    // in view, and a label never wraps or shrinks.
    val bring = remember(labels.size) { List(labels.size) { androidx.compose.foundation.relocation.BringIntoViewRequester() } }
    // A tab comes into view with 18 dp to spare each side, so its focus outline shows clear of the row's ends and arrows.
    val sizes = remember(labels.size) { IntArray(labels.size) }
    val spare = with(androidx.compose.ui.platform.LocalDensity.current) { 18.dp.toPx() } // light mode's outline reaches ~10 dp past a tab
    suspend fun show(i: Int) {
        val w = sizes.getOrNull(i) ?: return
        bring[i].bringIntoView(androidx.compose.ui.geometry.Rect(-spare, 0f, w + spare, 1f))
    }
    val scope = rememberCoroutineScope()
    val activeChallenge = stringResource(R.string.settings_tabs_active_challenge)
    // More tabs than fit: an arrow in the page's margin on each side that has more. A tap moves the row along.
    val scroll = rememberScrollState()
    // Again when the row's room changes (the screen turned, another text size).
    LaunchedEffect(on, scroll.viewportSize, scroll.maxValue) { if (on in labels.indices) show(on) }
    @Composable
    fun BoxScope.arrow(back: Boolean) {
        if (if (back) !scroll.canScrollBackward else !scroll.canScrollForward) return
        Text(if (back) "‹" else "›", style = JoeyTheme.type.pageTitle, color = c.value, maxLines = 1, softWrap = false, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.align(if (back) Alignment.CenterStart else Alignment.CenterEnd).offset(x = if (back) (-18).dp else 18.dp).width(18.dp)
                .clearAndSetSemantics { }.focusProperties { canFocus = false }
                .clickable(remember { MutableInteractionSource() }, null) { scope.launch { scroll.animateScrollBy(scroll.viewportSize * if (back) -0.6f else 0.6f) } }
                .padding(vertical = 2.dp))
    }
    // Between swipes show whole tabs. Leave room for the focus outline in the gaps.
    val cut = Modifier.drawWithContent {
        val room = 10.dp.toPx(); val short = 3.dp.toPx()
        var left = if (scroll.canScrollBackward) short else -room
        var right = size.width + if (scroll.canScrollForward) -short else room
        if (!scroll.isScrollInProgress && sizes.all { it > 0 }) {
            val gap = 12.dp.roundToPx()
            var x = -scroll.value
            for (width in sizes) {
                val end = x + width
                if (width < size.width - 2 * spare) {
                    if (x < 0 && end > 0) left = end + gap / 2f
                    if (x < size.width && end > size.width) right = x - gap / 2f
                }
                x = end + gap
            }
        }
        clipRect(left = left, right = right,
            top = -room, bottom = size.height + room) { this@drawWithContent.drawContent() }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
    com.joeysretro.joey64.launcher.components.TabRow(labels.size, on,
        Modifier.fillMaxWidth().then(cut).tabScroll(scroll).padding(top = 6.dp, bottom = 8.dp), onFocused, entry, up, onTap, down) { i, m ->
            val label = labels[i]
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier
                .bringIntoViewRequester(bring[i])
                .onSizeChanged { sizes[i] = it.width }
                .onFocusChanged { if (it.isFocused) { onTabFocused?.invoke(i); scope.launch { show(i) } } }
                .then(m)
                .then(if (i in dots) Modifier.semantics { stateDescription = activeChallenge } else Modifier)
                .then(if (com.joeysretro.joey64.launcher.components.LocalTabFocused.current) Modifier.background(c.buttonPrimary, RoundedCornerShape(6.dp))
                    else if (i == on) Modifier.joeyFill(c.chip, RoundedCornerShape(6.dp)) else Modifier)
                .padding(horizontal = 12.dp, vertical = 4.dp)) {
                val count = counts.getOrNull(i)
                // A focused tab has the button's fill: the button's text colour on it, whatever the theme.
                val onFill = if (com.joeysretro.joey64.launcher.components.LocalTabFocused.current) c.onButtonPrimary else null
                val text = if (count == null) androidx.compose.ui.text.AnnotatedString(label) else androidx.compose.ui.text.buildAnnotatedString {
                    append(label)
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = onFill ?: if (i == on) c.textSecondary else c.textDim, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal))
                    append("  $count")
                    pop()
                }
                Text(text, style = JoeyTheme.type.tab, color = onFill ?: if (i == on) c.text else c.textSecondary, maxLines = 1, softWrap = false)
                if (i in dots) Box(Modifier.padding(start = 6.dp).size(7.dp).background(c.tagChallenge, androidx.compose.foundation.shape.CircleShape))
            }
    }
    arrow(back = true)
    arrow(back = false)
    }
}

/**
 * Settings › General › About: the app and its Version (touch only: seven taps switch testing builds), Core, Renderer and
 * Device; reports, device info and logs; the licence and credits; and what's new in this version when it came through the
 * updater (the Updated toast points here).
 */
@Composable
private fun AboutTab(updates: UpdateModel, onHints: (List<Hint>) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    val landing = LocalFocusLanding.current
    val inputMode = LocalInputModeManager.current
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    val testing by updates.testing.collectAsStateWithLifecycle()
    var focused by remember { mutableStateOf("ver") }
    var copied by remember { mutableStateOf(false) }
    // The popup open over About: "oss" (the licences list), "gpl" (Joey64's licence) or "reports" (Send reports).
    var open by remember { mutableStateOf<String?>(null) }
    var reportsOn by remember { mutableStateOf(com.joeysretro.joey64.reports.ReportPrefs.on(context)) }
    var askStates by remember { mutableStateOf(com.joeysretro.joey64.staterequest.StateRequests.asking(context)) }
    val info = remember { AboutInfo.read(context) }
    val scope = rememberCoroutineScope()
    val logSessions = remember { com.joeysretro.joey64.LogFiles.sessionCount(context) }
    val words = rememberWords()
    val back = Hint("B", stringResource(R.string.hint_back))

    val aboutHints = when (focused) {
        "copy" -> listOf(Hint("A", stringResource(R.string.hint_copy)), back)
        "logs" -> listOf(Hint("A", stringResource(R.string.hint_share)), back)
        "gpl", "oss" -> listOf(Hint("A", stringResource(R.string.hint_read)), back)
        "rep", "ask" -> listOf(Hint("A", stringResource(R.string.hint_change)), back)
        "src" -> listOf(Hint("A", stringResource(R.string.hint_open)), back)
        else -> listOf(back)
    }
    val (aboutTitle, aboutText) = when (focused) {
        "ver" -> stringResource(R.string.about_version) to "Joey64 ${updates.installed} (${updates.installedCode})"
        "core" -> stringResource(R.string.about_core) to stringResource(R.string.about_core_text, info.coreDetail)
        "rdr" -> stringResource(R.string.about_renderer) to stringResource(R.string.about_renderer_text)
        "dev" -> stringResource(R.string.about_device) to info.deviceDetail
        "rep" -> stringResource(R.string.about_row_send_reports) to stringResource(R.string.about_send_reports_text)
        "ask" -> stringResource(R.string.about_row_ask_states) to stringResource(R.string.about_ask_states_text)
        "gpl" -> stringResource(R.string.about_free_software) to stringResource(R.string.about_free_software_text)
        // The core is GPL code we changed, so its source is named too (code audit 3, M25).
        "src" -> stringResource(R.string.about_row_source) to stringResource(R.string.about_source_text, JOEY64_LICENCE.url, info.coreSource)
        "oss" -> stringResource(R.string.about_row_oss) to stringResource(R.string.about_oss_text)
        "art" -> stringResource(R.string.about_box_art) to stringResource(R.string.about_box_art_text)
        "db" -> stringResource(R.string.about_game_list) to stringResource(R.string.about_game_list_text)
        "cht" -> stringResource(R.string.about_cheats) to stringResource(R.string.about_cheats_text)
        "ctl" -> stringResource(R.string.about_controllers) to stringResource(R.string.about_controllers_text)
        "logs" -> stringResource(R.string.about_row_share_logs) to stringResource(R.string.about_share_logs_text)
        else -> stringResource(R.string.about_row_copy) to stringResource(R.string.about_copy_text)
    }
    // One list with the panel beside it (2026-11-11).
    val aboutPanel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    com.joeysretro.joey64.launcher.components.ListPanel(aboutPanel,
        com.joeysretro.joey64.launcher.components.PanelInfo(aboutTitle, aboutText), aboutHints, onHints, modifier) {
        run {
            Row(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.rail_logo), contentDescription = null, modifier = Modifier.size(52.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Joey64", style = JoeyTheme.type.popupTitle, color = c.text)
                    Text(stringResource(R.string.about_tagline), style = JoeyTheme.type.note, color = c.textDim)
                }
            }
            // A tap leaves nothing focused, and Compose won't focus a row in touch mode: back to
            // controller mode, then focus goes to the page's first row.
            VersionRow(updates, testing, onFocused = { focused = "ver" }) { inputMode.requestInputMode(InputMode.Keyboard); landing?.arm() }
            JoeyRow(stringResource(R.string.about_core), value = info.core, sideways = true, onFocused = { if (it) focused = "core" })
            JoeyRow(stringResource(R.string.about_renderer), value = AboutInfo.renderer(context), sideways = true, onFocused = { if (it) focused = "rdr" })
            JoeyRow(stringResource(R.string.about_device), value = info.device, sideways = true, onFocused = { if (it) focused = "dev" })
            SectionLabel(stringResource(R.string.about_section_reports))
            JoeyRow(stringResource(R.string.about_row_send_reports), value = stringResource(if (reportsOn) R.string.common_on else R.string.common_off) + " ›", sideways = true, onFocused = { if (it) focused = "rep" }) { open = "reports" }
            // State requests' way back from Don't ask again (mockup 2026-11-12, screen 4): A switches it.
            JoeyRow(stringResource(R.string.about_row_ask_states), value = stringResource(if (askStates) R.string.common_on else R.string.common_off), sideways = true, onFocused = { if (it) focused = "ask" }) {
                askStates = !askStates
                com.joeysretro.joey64.staterequest.StateRequests.setAsking(context, askStates)
            }
            JoeyRow(stringResource(R.string.about_row_copy), value = if (copied) stringResource(R.string.about_copied) else null, sideways = true, onFocused = { if (it) focused = "copy" }) {
                val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText(words.get(R.string.about_device_info_clip), AboutInfo.report(context, info)))
                copied = true
            }
            // Share logs (2026-11-10: in Settings › About): the kept sessions' logs in one zip, through Android's share sheet.
            JoeyRow(stringResource(R.string.about_row_share_logs), value = pluralStringResource(R.plurals.about_log_sessions, logSessions, logSessions), sideways = true,
                onFocused = { if (it) focused = "logs" }) { shareLogs(context, scope, words) }
            SectionLabel(stringResource(R.string.about_section_licence_credits))
            JoeyRow(stringResource(R.string.about_free_software), value = stringResource(R.string.about_gpl_value), sideways = true, onFocused = { if (it) focused = "gpl" }) { open = "gpl" }
            JoeyRow(stringResource(R.string.about_row_source), value = stringResource(R.string.about_source_value), sideways = true, onFocused = { if (it) focused = "src" }) {
                try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, "https://${JOEY64_LICENCE.url}".toUri())) }
                catch (e: Exception) { /* no browser */ }
            }
            JoeyRow(stringResource(R.string.about_row_oss), value = "${OSS_ENTRIES.size} ›", sideways = true, onFocused = { if (it) focused = "oss" }) { open = "oss" }
            JoeyRow(stringResource(R.string.about_box_art), value = "ScreenScraper", sideways = true, onFocused = { if (it) focused = "art" })
            JoeyRow(stringResource(R.string.about_game_list), value = "No-Intro · libretro", sideways = true, onFocused = { if (it) focused = "db" })
            JoeyRow(stringResource(R.string.about_cheats), value = "Project64 · RMG · FZ · libretro", sideways = true, onFocused = { if (it) focused = "cht" })
            JoeyRow(stringResource(R.string.about_controllers), value = "SDL · RetroArch", sideways = true, onFocused = { if (it) focused = "ctl" })
            // The notes of the release this build came from, kept when the updater downloaded it.
            val notes = remember { AppUpdates.notes(context, updates.installed) }
            if (!notes.isNullOrBlank()) {
                SectionLabel(stringResource(R.string.about_whats_new, updates.installed))
                Text(notes, style = JoeyTheme.type.note, color = c.textSecondary,
                    modifier = Modifier.padding(horizontal = s.rowPadH), maxLines = 8,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
    when (open) {
        "oss" -> OssListPopup { open = null }
        "gpl" -> LicenceTextPopup(JOEY64_LICENCE) { open = null }
        "reports" -> SendReportsPopup(reportsOn, onDismiss = { open = null },
            onSet = { on -> com.joeysretro.joey64.reports.ReportPrefs.setOn(context, on); reportsOn = on; open = null },
            onResetId = { com.joeysretro.joey64.reports.ReportPrefs.newId(context) })
    }
}

/**
 * Zips the kept session logs off the main thread and hands the zip to Android's share sheet. A press while one is being
 * made is ignored: two zipped into the same file at once could share a broken zip (code audit 3, p2 L12).
 */
private var sharingLogs = false

private fun shareLogs(context: Context, scope: kotlinx.coroutines.CoroutineScope, words: Words) {
    if (sharingLogs) return
    sharingLogs = true
    scope.launch {
        try {
            val uri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val zip = com.joeysretro.joey64.LogFiles.zip(context)
                    androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".launch", zip)
                }.getOrNull()
            } ?: return@launch
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/zip")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri).putExtra(android.content.Intent.EXTRA_SUBJECT, words.get(R.string.about_logs_subject))
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            runCatching { context.startActivity(android.content.Intent.createChooser(send, null).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        } finally {
            sharingLogs = false
        }
    }
}

/** Version and build number, a stop for the controller where A does nothing; seven taps switch testing builds on or off (from the third, it counts down). */
@Composable
private fun VersionRow(updates: UpdateModel, testing: Boolean, onFocused: () -> Unit, onTap: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    val base = "${updates.installed} (${updates.installedCode})"
    val left = TAPS - taps
    val value = when {
        taps >= 3 -> pluralStringResource(if (testing) R.plurals.about_version_taps_off else R.plurals.about_version_taps_on, left, base, left)
        testing -> stringResource(R.string.about_version_testing, base)
        else -> base
    }
    InfoRow(stringResource(R.string.about_version), value,
        Modifier.initialFocus().rowSelection(focused, RoundedCornerShape(JoeyTheme.spacing.rowCorner)).focusable(interactionSource = source),
        valueColor = rowTextColor(c, focused, if (taps >= 3 || testing) c.gold else c.value), labelColor = rowTextColor(c, focused, c.text)) {
        val t = SystemClock.elapsedRealtime()
        if (t - lastTap > 3000) taps = 0
        lastTap = t
        onTap()
        taps++
        if (taps >= TAPS) { taps = 0; updates.toggleTesting() }
    }
}

private const val TAPS = 7

@Composable
internal fun CheckValue(row: RowState, lastCheck: Long, now: Long, focused: Boolean) {
    val c = JoeyTheme.colors
    when (row) {
        RowState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(13.dp), color = rowTextColor(c, focused, c.value), strokeWidth = 2.dp)
            Text(stringResource(R.string.about_checking), style = JoeyTheme.type.rowValue, color = rowTextColor(c, focused, c.value), modifier = Modifier.padding(start = 6.dp))
        }
        RowState.UpToDate -> Text(stringResource(R.string.about_up_to_date), style = JoeyTheme.type.rowValue, color = rowTextColor(c, focused, c.good))
        RowState.Failed -> Text(stringResource(R.string.about_couldnt_check), style = JoeyTheme.type.rowValue, color = rowTextColor(c, focused, c.error))
        RowState.Idle -> Text(checkedAgo(rememberWords(), lastCheck, now), style = JoeyTheme.type.rowValue, color = rowTextColor(c, focused, c.value))
    }
}

private fun checkedAgo(words: Words, last: Long, now: Long): String {
    if (last <= 0) return words.get(R.string.about_not_checked)
    val min = (now - last) / 60_000
    return when {
        min < 1 -> words.get(R.string.about_checked_just_now)
        min == 1L -> words.get(R.string.about_checked_a_minute_ago)
        min < 60 -> words.plural(R.plurals.about_checked_minutes_ago, min.toInt(), min.toInt())
        min < 120 -> words.get(R.string.about_checked_an_hour_ago)
        min < 48 * 60 -> (min / 60).toInt().let { words.plural(R.plurals.about_checked_hours_ago, it, it) }
        else -> (min / (24 * 60)).toInt().let { words.plural(R.plurals.about_checked_days_ago, it, it) }
    }
}

internal fun checkText(words: Words, row: RowState, testing: Boolean, installed: String) = when (row) {
    RowState.Checking -> words.get(R.string.about_check_asking)
    RowState.UpToDate -> if (testing) words.get(R.string.about_check_newest_testing, installed)
        else words.get(R.string.about_check_newest, installed)
    RowState.Failed -> words.get(R.string.about_check_failed)
    RowState.Idle -> if (testing) words.get(R.string.about_check_testing_on)
        else words.get(R.string.about_check_idle)
}

/** What About shows about this build and device. */
internal data class AboutInfo(val core: String, val coreDetail: String, val coreSource: String, val device: String, val deviceDetail: String) {
    companion object {
        fun read(context: Context): AboutInfo {
            val lines = try { context.assets.open("core-version.txt").bufferedReader().readLines() } catch (e: Exception) { emptyList() }
            fun field(k: String) = lines.firstOrNull { it.startsWith("$k:") }?.substringAfter(':')?.trim().orEmpty()
            val commit = field("commit").substringBefore(' ')
            val repo = field("repo").substringAfterLast('/').ifEmpty { "joey64-core" }
            val core = if (commit.isEmpty()) repo else "$repo $commit"
            val branch = field("branch")
            // The bundled core's source: its repo at the commit bundle-core.sh wrote down.
            val coreRepo = "github.com/" + field("repo").ifEmpty { "JoeysRetroHandhelds/joey64-core" }
            val coreSource = if (commit.isEmpty()) coreRepo else "$coreRepo, commit ${commit.take(7)}"
            val soc = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN } else null
            val device = "${name()} · Android ${Build.VERSION.RELEASE}"
            return AboutInfo(
                core = core,
                coreDetail = if (branch.isEmpty()) core else "$core, branch $branch",
                coreSource = coreSource,
                device = device,
                deviceDetail = listOfNotNull(name(), soc, "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})").joinToString(", ") + ".",
            )
        }

        private fun maker() = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }

        /** "AYN Thor", not "AYN AYN Thor": many models already start with the maker's name. */
        private fun name() = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "${maker()} ${Build.MODEL}"

        /** The renderer MainActivity picked at the last game start, or a note that none has run yet. */
        fun renderer(context: Context): String = when (context.getSharedPreferences("device", Context.MODE_PRIVATE).getString("renderer", null)) {
            "parallel" -> "parallel-RDP · Vulkan"
            "gliden64" -> "GLideN64 · OpenGL ES"
            else -> context.getString(R.string.about_renderer_none)
        }

        fun report(context: Context, info: AboutInfo): String = listOf(
            "Joey64 ${AppUpdates.installedVersion(context)} (${AppUpdates.installedCode(context)}), commit ${BuildConfig.GIT_COMMIT}${if (BuildConfig.GIT_DIRTY) " (changed)" else ""}",
            "Core: ${info.coreDetail}",
            "Renderer: ${renderer(context)}",
            "Device: ${info.deviceDetail}",
            "Testing builds: ${if (AppUpdates.testing(context)) "on" else "off"}",
        ).joinToString("\n")
    }
}
