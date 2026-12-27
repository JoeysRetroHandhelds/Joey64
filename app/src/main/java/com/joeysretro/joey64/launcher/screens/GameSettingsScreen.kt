package com.joeysretro.joey64.launcher.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.R
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import com.joeysretro.joey64.launcher.gamesettings.GamePart
import com.joeysretro.joey64.launcher.gamesettings.GameRef
import com.joeysretro.joey64.launcher.gamesettings.GameSettingsModel
import com.joeysretro.joey64.launcher.gamesettings.GameSummary
import com.joeysretro.joey64.launcher.gamesettings.TOUCH_CHANGE
import com.joeysretro.joey64.launcher.theme.JoeyTheme

/**
 * Game settings, one page per game: Settings' Video, Emulation and Audio tabs and Controls, set to the game, and Changed,
 * the list of what it has of its own. Each tab starts with Settings for, the game or Global; what is the same for every
 * game only shows on Global. Opened from a game's options ([GameSettingsScreen]) and from the pause menu
 * ([InGameGameSettings]); B closes an open page, then goes back there.
 */
@Composable
fun GameSettingsScreen(game: GameRef, onHints: (List<Hint>) -> Unit, onClose: () -> Unit) {
    val sink = remember { ControlsSink() }
    BackHandler { if (!sink.onBack()) onClose() }
    DisposableEffect(Unit) {
        val handler: (Control) -> Boolean = { sink.onControl(it) }
        ControlBus.push(handler)
        onDispose { ControlBus.pop(handler) }
    }
    GameSettingsContent(game, inGame = false, sink = sink, onHints = onHints, onClose = onClose)
}

/** Game settings over the paused game: the same page without the rail. */
@Composable
fun InGameGameSettings(game: GameRef, onPictureChanged: () -> Unit = {}, videoRows: Set<String> = emptySet(),
                       onVideoChanged: (com.joeysretro.joey64.video.VideoKey?) -> Unit = {}, onClose: () -> Unit) {
    val sink = remember { ControlsSink() }
    var hints by remember { mutableStateOf(emptyList<Hint>()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // Video's Shader, Sides or Overlay row: the Picture panel over the game instead of this page; back on its row.
    var panel by remember { mutableStateOf<String?>(null) }
    var back by remember { mutableStateOf<String?>(null) }
    panel?.let { row ->
        if (row.startsWith(LIVE)) row.removePrefix(LIVE).split(':').let { at ->
            VideoPanel(game.saveName, at[0], onVideoChanged, onCalibrate = { allGames -> panel = if (allGames) "hdr:all" else "hdr" }, start = at.getOrNull(1)) { back = AT + at[0]; panel = null }
        }
        else if (row == "crop") CropPanel(game.saveName) { back = row; panel = null }
        else if (row == "hdr" || row == "hdr:all" || row == "hdrcal") HdrCalibration(onPicked = {
            val store = com.joeysretro.joey64.video.VideoStore(context)
            // Turned on where it was picked: Global's list, else this game's own.
            if (row == "hdr:all") store.saveAll(store.all() + (com.joeysretro.joey64.video.VideoKey.Hdr to "on"))
            else if (!store.forGame(game.saveName).on(com.joeysretro.joey64.video.VideoKey.Hdr))
                store.saveGame(game.saveName, (store.game(game.saveName) ?: emptyMap()) + (com.joeysretro.joey64.video.VideoKey.Hdr to "on"))
        }) { back = row.removeSuffix(":all"); panel = null }
        else if (row == "tex") TexPanel(game.saveName) { back = row; panel = null }
        else PicturePanel(game.saveName, row, onPictureChanged) { back = row; panel = null }
        return
    }
    JoeyDialog(
        onDismiss = onClose,
        hints = hints,
        fullScreen = true,
        interceptBack = { sink.onBack() },
        onPadButton = { code -> com.joeysretro.joey64.launcher.controls.Controls.intentFor(code)?.let { sink.onControl(it) } },
    ) {
        GameSettingsContent(game, inGame = true, sink = sink, onHints = { hints = it },
            startRow = back, onPicturePanel = { panel = it }, videoRows = videoRows, onClose = onClose)
    }
}

/** A panel that is one of Video's own rows ([VideoPanel]), "live:filt" or "live:filt:ss" (the panel's row to start on); a start at a row with its popup or panel closed. */
private const val LIVE = "live:"
internal const val AT = "at:"

/** The tabs, in their order; [part]: the settings a tab holds, null for the list of changes. */
private enum class GsTab(@StringRes val label: Int, val part: GamePart?, @StringRes val help: Int) {
    Video(R.string.settings_tab_video, GamePart.Video, R.string.game_settings_tab_video_help),
    Emulation(R.string.settings_tab_emulation, GamePart.Emulation, R.string.game_settings_tab_emulation_help),
    Audio(R.string.settings_tab_audio, GamePart.Audio, R.string.game_settings_tab_audio_help),
    Controls(R.string.rail_controls, GamePart.Controls, R.string.game_settings_tab_controls_help),
    Changed(R.string.game_settings_tab_changed, null, R.string.game_settings_tab_changed_help)
}

private sealed interface GsPopup {
    data object For : GsPopup
    data object Reset : GsPopup
    data object Copy : GsPopup
    data object PickGame : GsPopup
    data class Replace(val to: String, val title: String) : GsPopup
}

/** The name in sentences: "Banjo-Kazooie" for "Banjo-Kazooie (USA)". */
private fun shortTitle(t: String) = com.joeysretro.joey64.launcher.library.LibraryArrange.untagged(t)

@Composable
private fun GameSettingsContent(game: GameRef, inGame: Boolean, sink: ControlsSink, onHints: (List<Hint>) -> Unit,
                                /** Back from a panel over the game: Video's row it was opened from. */ startRow: String? = null,
                                onPicturePanel: ((String) -> Unit)? = null, videoRows: Set<String> = emptySet(), onClose: () -> Unit) {
    val context = LocalContext.current
    val s = JoeyTheme.spacing
    val model = remember { GameSettingsModel(context) }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val name = com.joeysretro.joey64.launcher.components.gameName(game.title)
    var tab by remember { mutableStateOf(GsTab.Video) }
    // The row a tab opens on: a changed one, or the one a panel over the game was opened from.
    var start by remember { mutableStateOf(startRow) }
    // Settings for: every game instead of this one.
    var global by remember { mutableStateOf(false) }
    val target = game.saveName.takeIf { !global }
    /** The page a tab's row is on; null: on the tab itself. */
    fun pageOf(t: GsTab, row: String?) = when (t) {
        GsTab.Video -> videoPage(row)
        GsTab.Emulation -> emuPage(com.joeysretro.joey64.emulation.EmuKey.entries.firstOrNull { it.name == row })
        else -> null
    }
    val pages = remember { PageState(pageOf(GsTab.Video, startRow)) }
    // Controls' open page, a player's or Touch's ([ControlsPlace]), and the one just left, whose row takes the focus.
    var controls by remember { mutableStateOf<Int?>(null) }
    var controlsFrom by remember { mutableStateOf<Int?>(null) }
    var popup by remember { mutableStateOf<GsPopup?>(null) }
    var version by remember { mutableIntStateOf(0) }
    // "Copied to <game>" at the bottom for 3 s (2026-11-12, like the library's notes).
    var copied by remember { mutableStateOf<String?>(null) }
    copied?.let { LaunchedEffect(it) { kotlinx.coroutines.delay(3_000L); copied = null } }
    val inner = remember(controls, global) { ControlsSink() }
    var tabControl by remember { mutableStateOf<((Control) -> Boolean)?>(null) }
    var searching by remember { mutableStateOf(false) }
    val seek = remember { com.joeysretro.joey64.launcher.components.RowSeek() }
    LaunchedEffect(seek.lit) { if (seek.lit != null) { kotlinx.coroutines.delay(1200); seek.lit = null } }
    LaunchedEffect(seek.label) { if (seek.label != null) { kotlinx.coroutines.delay(1500); seek.label = null } }
    val landing = LocalFocusLanding.current
    // The tab row has focus: its own hints and help, and a tab opened from it keeps the focus there.
    var onTabs by remember { mutableStateOf(false) }
    var focusedTab by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { landing?.arm() }

    // Armed with the change, not after it (B1): armed only once the new view had composed, the old row was gone a frame
    // with nothing to land on, so focus fell to the top bar's Library for that frame.
    fun show(to: GsTab, row: String? = null) {
        if (!onTabs) landing?.arm()
        tab = to; start = row; controls = null; controlsFrom = null; pages.go(pageOf(to, row))
        if (to != GsTab.Video && to != GsTab.Emulation && to != GsTab.Audio) tabControl = null
    }
    fun openControls(page: Int) { landing?.arm(); onTabs = false; controls = page }
    fun closePage() {
        landing?.arm()
        if (controls != null) { controlsFrom = controls; controls = null; version++ } else pages.close()
    }
    /** To a changed row: its tab, the page it is on, the row. */
    fun goTo(ch: com.joeysretro.joey64.launcher.gamesettings.GameChange) {
        global = false; onTabs = false
        if (ch.part != GamePart.Controls) return show(GsTab.entries.first { it.part == ch.part }, ch.row)
        show(GsTab.Controls)
        controls = if (ch.row.startsWith(TOUCH_CHANGE)) ControlsPlace.TOUCH else ch.row.removePrefix("p").toIntOrNull() ?: 0
        ch.label?.let { seek.seek(it) }
    }

    var pageHints by remember { mutableStateOf(emptyList<Hint>()) }
    // Focus is inside a row's choices, where the hints have no Y: Y doesn't search there (release audit 0.2.13, M4).
    val inChoices = !onTabs && insideChoices(words, pageHints)
    LaunchedEffect(onTabs, pageHints, words) {
        onHints(if (onTabs) listOf(Hint("A", words.get(R.string.hint_open)), Hint("B", words.get(R.string.hint_back)))
            else if (tab == GsTab.Changed || controls != null) pageHints else withSearchHint(words, pageHints))
    }

    sink.onControl = { ctl ->
        when (ctl) {
            // L2 / R2 as on Settings and Controls (2026-11-13).
            Control.TabPrev, Control.PagePrev -> { show(GsTab.entries[(tab.ordinal + GsTab.entries.size - 1) % GsTab.entries.size]); true }
            Control.TabNext, Control.PageNext -> { show(GsTab.entries[(tab.ordinal + 1) % GsTab.entries.size]); true }
            else -> when {
                controls != null -> { inner.onControl(ctl); true }
                ctl == Control.Search -> { if (!inChoices && tab != GsTab.Changed) searching = true; true }
                ctl == Control.Extra -> inChoices || tabControl?.invoke(Control.Search) ?: false
                else -> tabControl?.invoke(ctl) ?: false
            }
        }
    }
    sink.onBack = {
        when {
            controls != null -> { if (!inner.onBack()) closePage(); true }
            pages.page != null -> { closePage(); true }
            else -> false
        }
    }

    val summary = remember(version, tab, controls) { model.summary(game.saveName) }
    fun pickFor(i: Int) { if ((i == 1) != global) { landing?.arm(); start = null; controlsFrom = null; global = i == 1 } }
    val globalWord = stringResource(R.string.settings_global)
    val forGame = ForGame(if (global) globalWord else name, !global, com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(R.string.settings_for),
        stringResource(if (global) R.string.game_settings_for_global_help else R.string.game_settings_for_game_help, name),
        listOf(name, globalWord).mapIndexed { i, w -> com.joeysretro.joey64.launcher.components.PanelChoice(w, on = (i == 1) == global) }) { pickFor(it) }) { popup = GsPopup.For }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(top = 6.dp, bottom = 8.dp)) {
        Column(Modifier.padding(horizontal = s.margin)) {
            PageCrumb(stringResource(if (inGame) R.string.hotkeys_action_pause_menu else R.string.rail_library), stringResource(R.string.game_options_game_settings), name, onBack = onClose)
            val open = pages.page
            val on = controls
            if (on != null) PageCrumb(stringResource(R.string.rail_controls), controlsPageName(words, on), null) { closePage() }
            else if (open != null) PageCrumb(open, null) { closePage() }
            else SettingsTabs(GsTab.entries.map { stringResource(it.label) }, tab.ordinal, onFocused = { onTabs = it }, onTabFocused = { focusedTab = it }) { show(GsTab.entries[it]) }
        }
        val tabHelp = if (onTabs) GsTab.entries[focusedTab].let { com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(it.label),
                stringResource(R.string.settings_help_and_tab_row, stringResource(it.help), stringResource(TAB_ROW_HELP))) }
            else com.joeysretro.joey64.launcher.components.LocalPanelHelp.current
        val hints: (List<Hint>) -> Unit = { pageHints = it }
        val nav = PageNav(pages.page, pages.from, forGame, close = { pages.close() }) { landing?.arm(); onTabs = false; pages.open(it) }
        val inside = Modifier.weight(1f).padding(horizontal = s.margin)
        androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalPanelHelp provides tabHelp,
            com.joeysretro.joey64.launcher.components.LocalRowSeek provides seek) {
        key(tab, start, global) {
            when (tab) {
                GsTab.Video -> VideoTab(target, hints, { tabControl = it }, inside, start = start, onPicturePanel = onPicturePanel.takeIf { !global },
                    panelRows = if (global) emptySet() else videoRows, onVideoPanel = { onPicturePanel?.invoke(LIVE + it) }, nav = nav)
                GsTab.Emulation -> EmulationTab(target, hints, { tabControl = it }, inside,
                    start = start?.let { r -> com.joeysretro.joey64.emulation.EmuKey.entries.firstOrNull { it.name == r } }, inGame = inGame, nav = nav)
                GsTab.Audio -> AudioTab(target, hints, { tabControl = it }, inside, start = start?.let { r -> AudioKey.entries.firstOrNull { it.name == r } }, nav = nav)
                GsTab.Controls -> {
                    val on = controls
                    if (on == null) ControlsPages(target, nav, controlsFrom, if (global) emptySet() else summary.changes.mapNotNullTo(HashSet()) { ch -> controlsPageOf(ch) }, hints, inside) { openControls(it) }
                    else key(on) { Box(Modifier.weight(1f)) { GameControlsPage(target, game.title, on, inner, hints, inGame, onSearch = { searching = true }) } }
                }
                GsTab.Changed -> ChangedPage(shortTitle(name), summary, hints, inside, onOpen = { goTo(it) }, onReset = { popup = GsPopup.Reset }, onCopy = { popup = GsPopup.Copy })
            }
        }
        }
    }
    GamePopupsFor(game, summary, model, popup, onPopup = { popup = it }, onChanged = { landing?.arm(); version++ }, onCopied = { copied = it })
    if (popup == GsPopup.For) ChoiceList(stringResource(R.string.settings_for), listOf(Triple(name, null, !global), Triple(globalWord, null, global)), { popup = null }) { popup = null; pickFor(it) }
    if (searching) SettingsSearchPopup(onDismiss = { searching = false }, gameSave = target, gameOnly = true) { row ->
        searching = false
        val (label, also) = SettingsSearch.landsOn(words, row, game = !global, continueFrom = true)
        seek.seek(label, also)
        val at = row.controls
        val to = if (at != null) GsTab.Controls else GsTab.entries.firstOrNull { it.name == row.tab?.name } ?: GsTab.Video
        if (at != null) { val on = controls; show(to); controls = if (at.tab == ControlsPlace.PLAYER) on?.takeIf { it < ControlsPlace.TOUCH } ?: 0 else at.tab }
        else { if (to != tab) show(to); if (row.page != pages.page) pages.go(row.page) }
    }
    copied?.let { title ->
        com.joeysretro.joey64.launcher.components.JoeyToast(stringResource(R.string.game_options_game_settings),
            stringResource(R.string.game_settings_copied_to, com.joeysretro.joey64.launcher.components.gameName(title)), "",
            Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 12.dp))
    }
    }
}

/** The Controls page a change is on. */
private fun controlsPageOf(ch: com.joeysretro.joey64.launcher.gamesettings.GameChange): Int? = when {
    ch.part != GamePart.Controls -> null
    ch.row.startsWith(TOUCH_CHANGE) -> ControlsPlace.TOUCH
    else -> ch.row.removePrefix("p").toIntOrNull()
}

private fun controlsPageName(words: com.joeysretro.joey64.launcher.text.Words, page: Int) =
    if (page == ControlsPlace.TOUCH) words.get(R.string.controls_tab_touch) else words.get(R.string.controls_player_n, page + 1)

/** The Controls tab: a row for each player and Touch. [from]: the page just left; [own]: the pages with the game's own rows. */
@Composable
private fun ControlsPages(target: String?, nav: PageNav, from: Int?, own: Set<Int>, onHints: (List<Hint>) -> Unit, modifier: Modifier, onOpen: (Int) -> Unit) {
    val context = LocalContext.current
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    val pages = remember { ControlsPlace.tabs(com.joeysretro.joey64.launcher.layout.Tv.hasTouch(context)).filter { it <= ControlsPlace.TOUCH } }
    val set = remember(target) { com.joeysretro.joey64.controls.ControlsStore(context).forGame(target) }
    val touch = remember(target) { com.joeysretro.joey64.touch.TouchStore(context).forGame(target) }
    // Null: the Settings for row.
    var focused by remember { mutableStateOf(from) }
    val on = focused
    val info = if (on == null) navPanel(words, nav, PageNav.FOR) { emptyList() }!!
        else com.joeysretro.joey64.launcher.components.PanelInfo(controlsPageName(words, on), stringResource(if (on == ControlsPlace.TOUCH) R.string.game_settings_touch_help else R.string.game_settings_player_help),
            lines = if (on == ControlsPlace.TOUCH) listOf(words.get(R.string.touch_row_show) to words.get(touch.show.label), words.get(R.string.touch_row_opacity) to "${touch.opacity}%",
                    words.get(R.string.touch_row_haptics) to words.get(if (touch.haptics) R.string.common_on else R.string.common_off), words.get(R.string.touch_row_stick) to words.get(touch.stick.label))
                else set.players[on].let { p -> if (p.device == com.joeysretro.joey64.controls.DeviceChoice.None) listOf(words.get(R.string.controls_row_controller) to deviceName(words, p.device))
                    else listOf(words.get(R.string.controls_row_controller) to deviceName(words, p.device), words.get(R.string.controls_row_stick) to words.get(p.stick.label),
                        words.get(R.string.controls_row_dead_zone) to "${p.deadZone}%", words.get(R.string.controls_row_pak) to words.get(p.pak.label)) })
    val hints = if (on == null) navHints(words, PageNav.FOR).orEmpty() else listOf(Hint("A", stringResource(R.string.hint_open)), Hint("B", stringResource(R.string.hint_back)))
    com.joeysretro.joey64.launcher.components.ListPanel(com.joeysretro.joey64.launcher.components.rememberListPanel(), info, hints, onHints, modifier) {
        ForGameRow(nav, if (from == null) PageNav.FOR else "") { focused = null }
        for (p in pages) JoeyRow(controlsPageName(words, p), Modifier.initialFocus(from == p), value = "›", sideways = true, dot = p in own,
            onFocused = { if (it) focused = p }) { onOpen(p) }
    }
}

/** The Changed tab: what the game has of its own, each row leading to where it is set, and what can be done with all of it. */
@Composable
private fun ChangedPage(name: String, summary: GameSummary, onHints: (List<Hint>) -> Unit, modifier: Modifier,
                        onOpen: (com.joeysretro.joey64.launcher.gamesettings.GameChange) -> Unit, onReset: () -> Unit, onCopy: () -> Unit) {
    val none = summary.total == 0
    // A changed row's place in the list; below it Reset and Copy.
    var focused by remember(none) { mutableIntStateOf(0) }
    val n = summary.changes.size
    val info = when {
        none -> com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(R.string.game_settings_nothing), stringResource(R.string.game_settings_nothing_help, name))
        focused == n -> com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(R.string.game_settings_reset_row), stringResource(R.string.game_settings_reset_help))
        focused > n -> com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(R.string.game_settings_copy_row), stringResource(R.string.game_settings_copy_help))
        else -> summary.changes[focused].let { com.joeysretro.joey64.launcher.components.PanelInfo(it.name, stringResource(R.string.game_settings_change_help, it.value, it.allGames)) }
    }
    val back = Hint("B", stringResource(R.string.hint_back))
    val hints = if (none) listOf(back) else listOf(Hint("A", stringResource(if (focused < n) R.string.hint_open else R.string.hint_select)), back)
    com.joeysretro.joey64.launcher.components.ListPanel(com.joeysretro.joey64.launcher.components.rememberListPanel(), info, hints, onHints, modifier) {
        if (none) JoeyRow(stringResource(R.string.game_settings_nothing), Modifier.initialFocus(), sideways = true) {}
        else {
            SectionLabel(stringResource(R.string.game_settings_changed_for, name))
            summary.changes.forEachIndexed { i, ch ->
                JoeyRow(ch.name, Modifier.initialFocus(i == 0), value = ch.value, detail = stringResource(R.string.game_settings_global_is, ch.allGames), sideways = true,
                    onFocused = { if (it) focused = i }) { onOpen(ch) }
            }
            SectionLabel(stringResource(R.string.game_settings_section_all_of_it))
            JoeyRow(stringResource(R.string.game_settings_reset_row), sideways = true, onFocused = { if (it) focused = n }) { onReset() }
            JoeyRow(stringResource(R.string.game_settings_copy_row), value = "›", sideways = true, onFocused = { if (it) focused = n + 1 }) { onCopy() }
        }
    }
}

/** Reset's question, Copy's parts, the game picker and Replace's question (mockup screens 5-7). */
@Composable
private fun GamePopupsFor(game: GameRef, summary: GameSummary, model: GameSettingsModel, popup: GsPopup?,
                          onPopup: (GsPopup?) -> Unit, onChanged: () -> Unit, onCopied: (String) -> Unit) {
    val own = remember(summary) { GamePart.entries.filter { summary.count(it) > 0 }.toSet() }
    var picked by remember(summary) { mutableStateOf(own) }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    fun rows(n: Int) = words.plural(R.plurals.game_settings_rows, n, n)
    fun label(p: GamePart) = words.get(p.label)
    val and = words.get(R.string.controls_list_and)
    val selectClose = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close)))
    fun copyTo(to: String, title: String) { model.copy(game.saveName, to, picked); onPopup(null); onChanged(); onCopied(title) }
    when (popup) {
        null, GsPopup.For -> {}
        GsPopup.Reset -> JoeyDialog(onDismiss = { onPopup(null) }, hints = selectClose, width = 470.dp) {
            Column {
                PopupTitle(stringResource(R.string.game_settings_reset_title), stringResource(R.string.game_settings_reset_text, com.joeysretro.joey64.launcher.components.gameName(game.title)))
                JoeyOption(stringResource(R.string.game_settings_reset)) { model.reset(game.saveName); onPopup(null); onChanged() }
                JoeyOption(stringResource(R.string.hint_cancel), Modifier.initialFocus()) { onPopup(null) }
            }
        }
        GsPopup.Copy -> JoeyDialog(onDismiss = { onPopup(null) }, hints = selectClose, width = 470.dp) {
            val fromPick = remember { PickReturn.take() }
            Column {
                PopupTitle(stringResource(R.string.game_settings_copy_row), stringResource(R.string.game_settings_copy_text, com.joeysretro.joey64.launcher.components.gameName(game.title)))
                GamePart.entries.forEachIndexed { i, p ->
                    val has = p in own
                    JoeyRow(label(p), if (i == 0 && !fromPick) Modifier.initialFocus() else Modifier,
                        value = stringResource(if (has && p in picked) R.string.common_on else R.string.common_off), enabled = has,
                        detail = if (has) rows(summary.count(p)) else stringResource(R.string.game_settings_nothing_to_copy_part)) {
                        if (has) picked = if (p in picked) picked - p else picked + p
                    }
                }
                PopupDivider()
                JoeyOption(stringResource(R.string.games_for_pick_game), Modifier.initialFocus(fromPick), value = "›", enabled = picked.isNotEmpty()) {
                    if (picked.isNotEmpty()) { PickReturn.armed = true; onPopup(GsPopup.PickGame) } }
            }
        }
        GsPopup.PickGame -> PickGamePopup(stringResource(R.string.game_settings_pick_gets, shortTitle(com.joeysretro.joey64.launcher.components.gameName(game.title)), picked.sortedBy { it.ordinal }.joinToString(and) { label(it) }),
            onDismiss = { onPopup(GsPopup.Copy) }, excludeSave = game.saveName, excludeTitle = game.title) { save, title ->
            when {
                save == game.saveName -> onPopup(GsPopup.Copy)
                model.parts(save).any { it in picked } -> onPopup(GsPopup.Replace(save, title))
                else -> copyTo(save, title)
            }
        }
        is GsPopup.Replace -> {
            val theirs = remember(popup.to) { model.summary(popup.to) }
            val clash = picked.filter { theirs.count(it) > 0 || it in model.parts(popup.to) }.sortedBy { it.ordinal }
            val rest = picked.filter { it !in clash }.sortedBy { it.ordinal }
            val counts = clash.joinToString(and) { words.get(R.string.game_settings_count_part, theirs.count(it).coerceAtLeast(1), label(it)) }
            val rowWord = words.get(if (clash.size == 1 && theirs.count(clash[0]) <= 1) R.string.game_settings_row_word else R.string.game_settings_rows_word)
            JoeyDialog(onDismiss = { onPopup(null) }, hints = selectClose, width = 470.dp) {
                Column {
                    PopupTitle(stringResource(R.string.game_settings_replace_title, popup.title, clash.joinToString(and) { label(it) }),
                        stringResource(R.string.game_settings_replace_text, com.joeysretro.joey64.launcher.components.gameName(popup.title), counts, rowWord, com.joeysretro.joey64.launcher.components.gameName(game.title)) +
                            if (rest.isEmpty()) "" else stringResource(if (rest.size == 1) R.string.game_settings_replace_also_one else R.string.game_settings_replace_also_more,
                                rest.joinToString(and) { label(it) }))
                    // Cancel focused: Replace overwrites another game's own settings (code audit 3, p2 L4), as Reset and Delete focus Keep.
                    JoeyOption(stringResource(R.string.game_settings_replace_and_copy)) { copyTo(popup.to, popup.title) }
                    JoeyOption(stringResource(R.string.hint_cancel), Modifier.initialFocus()) { onPopup(null) }
                }
            }
        }
    }
}
