package com.joeysretro.joey64.launcher.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
import com.joeysretro.joey64.launcher.components.InfoChip
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyOption
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.RowTag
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
 * Game settings (mockup 2026-11-07: scratchpad build_gameset.py), one page per game.
 * Left, This game: Video, Audio and Controls with how many rows the game has of its own; All of it:
 * Reset to All games, Copy to another game. Right: every row it changed, with what All games uses;
 * A opens that row. Video and Audio open Settings' tabs set to the game (only those two tabs), Controls
 * the Controls page; B comes back here. Opened from the library (a game's options, [GameSettingsScreen])
 * and from the pause menu ([InGameGameSettings]). The Picture and Texture pack panels (2026-11-05)
 * join This game when they're built.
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
    GameSettingsContent(game, inGame = false, sink = sink, onHints = onHints)
}

/** Game settings over the paused game (mockup screen 9): the same page without the rail. B on the page goes back to the pause menu. */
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
            VideoPanel(game.saveName, at[0], onVideoChanged, onCalibrate = { panel = "hdr" }, start = at.getOrNull(1)) { back = AT + at[0]; panel = null }
        }
        else if (row == "crop") CropPanel(game.saveName) { back = row; panel = null }
        else if (row == "hdr" || row == "hdrcal") HdrCalibration(onPicked = {
            val store = com.joeysretro.joey64.video.VideoStore(context)
            if (!store.forGame(game.saveName).on(com.joeysretro.joey64.video.VideoKey.Hdr))
                store.saveGame(game.saveName, (store.game(game.saveName) ?: emptyMap()) + (com.joeysretro.joey64.video.VideoKey.Hdr to "on"))
        }) { back = row; panel = null }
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
            startView = back?.let { GsView.Tabs(GamePart.Video, it) } ?: GsView.Page, onPicturePanel = { panel = it }, videoRows = videoRows)
    }
}

/** A panel that is one of Video's own rows ([VideoPanel]), "live:filt" or "live:filt:ss" (the panel's row to start on); a start at a row with its popup or panel closed. */
private const val LIVE = "live:"
internal const val AT = "at:"

private sealed interface GsView {
    data object Page : GsView
    /** Settings' Video or Audio tab set to the game; [start] is the changed row to open at. */
    data class Tabs(val part: GamePart, val start: String?) : GsView
    /** Controls set to the game at [tab] ([ControlsPlace]), on [row] when a changed row was opened. */
    data class Controls(val tab: Int, val row: String? = null, val at: ControlsPlace? = null) : GsView
}

private sealed interface GsPopup {
    data object Reset : GsPopup
    data object Copy : GsPopup
    data object PickGame : GsPopup
    data class Replace(val to: String, val title: String) : GsPopup
}

/** The name in sentences: "Banjo-Kazooie" for "Banjo-Kazooie (USA)". */
private fun shortTitle(t: String) = com.joeysretro.joey64.launcher.library.LibraryArrange.untagged(t)

@Composable
private fun GameSettingsContent(game: GameRef, inGame: Boolean, sink: ControlsSink, onHints: (List<Hint>) -> Unit,
                                startView: GsView = GsView.Page, onPicturePanel: ((String) -> Unit)? = null, videoRows: Set<String> = emptySet()) {
    val context = LocalContext.current
    val model = remember { GameSettingsModel(context) }
    var view by remember { mutableStateOf(startView) }
    var popup by remember { mutableStateOf<GsPopup?>(null) }
    var version by remember { mutableIntStateOf(0) }
    // "Copied to <game>" at the bottom for 3 s (2026-11-12, like the library's notes).
    var copied by remember { mutableStateOf<String?>(null) }
    copied?.let { LaunchedEffect(it) { kotlinx.coroutines.delay(3_000L); copied = null } }
    // The page's row with focus, kept so B from a part lands back on it: "Video", "Audio", "Controls", "reset", "copy", "ch<i>".
    var focused by remember { mutableStateOf(GamePart.Video.name) }
    val inner = remember(view) { ControlsSink() }
    var tabControl by remember { mutableStateOf<((Control) -> Boolean)?>(null) }
    // Settings search on a game's tabs (setsearch mockup 2026-12-06): Y searches the rows a game can have its own
    // of, Use global is on X; a result opens its tab with focus on the row.
    var searching by remember { mutableStateOf(false) }
    val words = com.joeysretro.joey64.launcher.text.rememberWords()
    // Focus is inside a tab row's choices, where the hints have no Y: Y doesn't search there (release audit 0.2.13, M4).
    var tabsInsideChoices by remember { mutableStateOf(false) }
    val seek = remember { com.joeysretro.joey64.launcher.components.RowSeek() }
    /** The page a changed row is on; null: on its tab. */
    fun pageOf(v: GsView) = (v as? GsView.Tabs)?.let { if (it.part == GamePart.Emulation) emuPage(com.joeysretro.joey64.emulation.EmuKey.entries.firstOrNull { k -> k.name == it.start })
        else if (it.part == GamePart.Video) videoPage(it.start) else null }
    // Back from a panel over the game: the page was open before it.
    val pages = remember { PageState(pageOf(startView), byHand = (startView as? GsView.Tabs)?.start?.startsWith(AT) == true) }
    LaunchedEffect(seek.lit) { if (seek.lit != null) { kotlinx.coroutines.delay(1200); seek.lit = null } }
    LaunchedEffect(seek.label) { if (seek.label != null) { kotlinx.coroutines.delay(1500); seek.label = null } }
    val landing = LocalFocusLanding.current
    // Each view lands focus on its first row, except a tab opened from the tab row, which keeps focus there.
    var tabsFocused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!(view is GsView.Tabs && tabsFocused)) landing?.arm() }
    // Armed with the change, not after it (B1): armed only once the new view had composed, the old row was gone a frame
    // with nothing to land on, so focus fell to the top bar's Library for that frame.
    fun show(next: GsView) {
        if (!(next is GsView.Tabs && tabsFocused)) landing?.arm()
        view = next; pages.go(pageOf(next))
    }

    sink.onControl = { ctl ->
        when (val v = view) {
            GsView.Page -> false
            is GsView.Tabs -> when (ctl) {
                // L2 / R2 as on Settings and Controls (2026-11-13).
                Control.TabPrev, Control.TabNext, Control.PagePrev, Control.PageNext -> {
                    val i = TAB_PARTS.indexOf(v.part) + if (ctl == Control.TabNext || ctl == Control.PageNext) 1 else TAB_PARTS.size - 1
                    show(GsView.Tabs(TAB_PARTS[i % TAB_PARTS.size], null)); true
                }
                Control.Search -> { if (!tabsInsideChoices) searching = true; true }
                Control.Extra -> tabControl?.invoke(Control.Search) ?: false
                else -> tabControl?.invoke(ctl) ?: false
            }
            is GsView.Controls -> { inner.onControl(ctl); true }
        }
    }
    sink.onBack = {
        when (view) {
            GsView.Page -> false
            is GsView.Tabs -> { if (pages.page != null && pages.byHand) { landing?.arm(); pages.close() } else { show(GsView.Page); version++ }; true }
            is GsView.Controls -> { if (!inner.onBack()) { show(GsView.Page); version++ }; true }
        }
    }

    Box(Modifier.fillMaxSize()) {
    when (val v = view) {
        GsView.Page -> {
            val summary = remember(version) { model.summary(game.saveName) }
            GamePage(game, summary, inGame, "res" in videoRows, focused, onFocused = { focused = it }, onHints = onHints,
                onOpen = { part, row ->
                    show(when (part) {
                        GamePart.Controls -> if (row?.startsWith(TOUCH_CHANGE) == true) GsView.Controls(ControlsPlace.TOUCH, row.removePrefix(TOUCH_CHANGE))
                            else GsView.Controls(row?.removePrefix("p")?.toIntOrNull() ?: 0)
                        else -> GsView.Tabs(part, row)
                    })
                },
                onReset = { popup = GsPopup.Reset }, onCopy = { popup = GsPopup.Copy })
            GamePopupsFor(game, summary, model, popup, onPopup = { popup = it }, onChanged = { version++ }, onCopied = { copied = it })
        }
        is GsView.Tabs -> androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalRowSeek provides seek) {
            GameTabs(game, v, onHints, { tabControl = it }, onPicturePanel, videoRows, { tabsFocused = it }, { tabsInsideChoices = it }, inGame,
                PageNav(pages.page, pages.from, close = { pages.close() }) { landing?.arm(); tabsFocused = false; pages.open(it) }) { show(GsView.Tabs(it, null)) }
        }
        is GsView.Controls -> androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalRowSeek provides seek) {
            Column(Modifier.fillMaxSize()) {
                GameControlsPage(game.saveName, game.title, v.at ?: ControlsPlace(v.tab), v.row, inner, onHints, inGame, onSearch = { searching = true })
            }
        }
    }
    if (searching) SettingsSearchPopup(onDismiss = { searching = false }, gameSave = game.saveName) { row ->
        searching = false
        val (label, also) = SettingsSearch.landsOn(words, row, game = true, continueFrom = true)
        seek.seek(label, also)
        val at = row.controls
        if (at != null) {
            if (view is GsView.Controls) inner.goTo(at) else view = GsView.Controls(at.tab.coerceAtLeast(0), at = ControlsPlace(at.tab.coerceAtLeast(0), at.hotkeys))
            return@SettingsSearchPopup
        }
        val part = when (row.tab) { SettingsTab.Emulation -> GamePart.Emulation; SettingsTab.Audio -> GamePart.Audio; else -> GamePart.Video }
        val now = view
        if (now !is GsView.Tabs || now.part != part) view = GsView.Tabs(part, null)
        if (row.page != pages.page) pages.go(row.page, hand = true)
    }
    copied?.let { title ->
        com.joeysretro.joey64.launcher.components.JoeyToast(com.joeysretro.joey64.R.drawable.ic_circle_check, stringResource(R.string.game_options_game_settings),
            stringResource(R.string.game_settings_copied_to, com.joeysretro.joey64.launcher.components.gameName(title)), "",
            Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 12.dp))
    }
    }
}

/** The parts that are Settings tabs (Controls has its own page). */
private val TAB_PARTS = listOf(GamePart.Video, GamePart.Emulation, GamePart.Audio)

/** Settings' Video, Emulation and Audio tabs, set to the game: no other tabs, the game's name in the header. */
@Composable
private fun GameTabs(game: GameRef, v: GsView.Tabs, onHints: (List<Hint>) -> Unit, onControl: (((Control) -> Boolean)?) -> Unit,
                     onPicturePanel: ((String) -> Unit)?, videoRows: Set<String>, onTabsFocused: (Boolean) -> Unit, onInsideChoices: (Boolean) -> Unit,
                     inGame: Boolean, nav: PageNav, onTab: (GamePart) -> Unit) {
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    val parts = TAB_PARTS
    Column(Modifier.fillMaxSize().padding(horizontal = s.margin).padding(top = 14.dp, bottom = 8.dp)) {
        if (nav.page == null) com.joeysretro.joey64.launcher.components.PageHeader(stringResource(R.string.rail_settings)) { InfoChip(com.joeysretro.joey64.launcher.components.gameName(game.title), R.drawable.ic_sliders, on = true) }
        // The tab row has focus: its own hints; the tab's come back when focus goes down (2026-11-09, D-pad tabs).
        var onTabs by remember { mutableStateOf(false) }
        val words = com.joeysretro.joey64.launcher.text.rememberWords()
        var pageHints by remember { mutableStateOf(listOf(Hint("B", words.get(R.string.hint_back)))) }
        LaunchedEffect(onTabs, pageHints, words) {
            onHints(if (onTabs) listOf(Hint("A", words.get(R.string.hint_open)), Hint("B", words.get(R.string.hint_back))) else withSearchHint(words, pageHints))
            onInsideChoices(!onTabs && insideChoices(words, pageHints))
        }
        var focusedPart by remember { mutableStateOf(v.part) }
        val landing = LocalFocusLanding.current
        if (nav.page != null) PageCrumb(nav.page, com.joeysretro.joey64.launcher.components.gameName(game.title)) { landing?.arm(); nav.close() }
        else SettingsTabs(parts.map { stringResource(it.label) }, parts.indexOf(v.part), onFocused = { onTabs = it; onTabsFocused(it) },
            onTabFocused = { focusedPart = parts[it] }) { onTab(parts[it]) }
        // The tab row has focus: the panel shows the tab's own help (F5), as Settings' tab row does.
        val tabHelp = if (onTabs) com.joeysretro.joey64.launcher.components.PanelInfo(stringResource(focusedPart.label), stringResource(R.string.settings_help_and_tab_row, stringResource(when (focusedPart) {
            GamePart.Emulation -> R.string.game_settings_tab_emulation_help
            GamePart.Audio -> R.string.game_settings_tab_audio_help
            else -> R.string.game_settings_tab_video_help
        }), stringResource(TAB_ROW_HELP))) else com.joeysretro.joey64.launcher.components.LocalPanelHelp.current
        androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalPanelHelp provides tabHelp) {
        key(v) {
            val onHints: (List<Hint>) -> Unit = { pageHints = it }
            when (v.part) {
                GamePart.Emulation -> EmulationTab(game.saveName, onHints, onControl, Modifier.weight(1f),
                    start = v.start?.let { r -> com.joeysretro.joey64.emulation.EmuKey.entries.firstOrNull { it.name == r } }, inGame = inGame, nav = nav)
                GamePart.Audio -> AudioTab(game.saveName, onHints, onControl, Modifier.weight(1f),
                    start = v.start?.let { r -> AudioKey.entries.firstOrNull { it.name == r } }, nav = nav)
                else -> VideoTab(game.saveName, onHints, onControl, Modifier.weight(1f), start = v.start, onPicturePanel = onPicturePanel,
                    panelRows = videoRows, onVideoPanel = { onPicturePanel?.invoke(LIVE + it) }, nav = nav)
            }
        }
        }
    }
}

@Composable
private fun GamePage(game: GameRef, summary: GameSummary, inGame: Boolean, resolutionLive: Boolean, focused: String, onFocused: (String) -> Unit,
                     onHints: (List<Hint>) -> Unit, onOpen: (GamePart, String?) -> Unit, onReset: () -> Unit, onCopy: () -> Unit) {
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    val name = shortTitle(com.joeysretro.joey64.launcher.components.gameName(game.title))
    val none = summary.total == 0
    val focusedPart = GamePart.entries.firstOrNull { it.name == focused }
    val (title, text) = when {
        focusedPart != null -> stringResource(focusedPart.label) to stringResource(when (focusedPart) {
            GamePart.Video -> when {
                summary.count(GamePart.Video) == 0 -> R.string.game_settings_video_none
                inGame -> if (resolutionLive) R.string.game_settings_video_in_game_live else R.string.game_settings_video_in_game
                else -> R.string.game_settings_video_own
            }
            GamePart.Emulation -> when {
                summary.count(GamePart.Emulation) == 0 -> R.string.game_settings_emulation_none
                inGame -> R.string.game_settings_emulation_in_game
                else -> R.string.game_settings_emulation_own
            }
            GamePart.Audio -> when {
                summary.count(GamePart.Audio) == 0 -> R.string.game_settings_audio_none
                inGame -> R.string.game_settings_audio_in_game
                else -> R.string.game_settings_audio_own
            }
            GamePart.Controls -> when {
                summary.count(GamePart.Controls) == 0 -> R.string.game_settings_controls_none
                inGame -> R.string.game_settings_controls_in_game
                else -> R.string.game_settings_controls_own
            }
        }, name)
        focused == "reset" -> stringResource(R.string.game_settings_reset_row) to
            (if (none) stringResource(R.string.game_settings_nothing_to_reset, name) else stringResource(R.string.game_settings_reset_help))
        focused == "copy" -> stringResource(R.string.game_settings_copy_row) to
            (if (none) stringResource(R.string.game_settings_nothing_to_copy, name) else stringResource(R.string.game_settings_copy_help))
        else -> summary.changes.getOrNull(focused.removePrefix("ch").toIntOrNull() ?: -1)?.let {
            it.name to stringResource(R.string.game_settings_change_help, it.value, it.allGames)
        } ?: ("" to "")
    }
    // One list with the panel beside it (2026-11-11): a part's row shows what's changed in it.
    val globalLine = stringResource(R.string.game_settings_value_global)
    val info = com.joeysretro.joey64.launcher.components.PanelInfo(title, text,
        lines = focusedPart?.let { p -> summary.changes.filter { it.part == p }.map { it.name to String.format(globalLine, it.value, it.allGames) } } ?: emptyList())
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    Column(Modifier.fillMaxSize().padding(horizontal = s.margin).padding(top = 14.dp, bottom = 8.dp)) {
        com.joeysretro.joey64.launcher.components.PageHeader(stringResource(R.string.game_options_game_settings)) { InfoChip(com.joeysretro.joey64.launcher.components.gameName(game.title), R.drawable.ic_rail_controls) }
        Spacer(Modifier.height(12.dp))
        com.joeysretro.joey64.launcher.components.ListPanel(panel, info, listOf(Hint("A", stringResource(R.string.hint_open)), Hint("B", stringResource(R.string.hint_back))), onHints, Modifier.weight(1f)) {
        run {
            SectionLabel(stringResource(R.string.game_settings_section_this_game))
            for (p in GamePart.entries) {
                JoeyRow(stringResource(p.label), Modifier.initialFocus(focused == p.name), value = stringResource(R.string.game_settings_value_more, summary.partLabel(p)), sideways = true,
                    onFocused = { if (it) onFocused(p.name) }) { onOpen(p, null) }
            }
            SectionLabel(stringResource(R.string.game_settings_section_all_of_it))
            JoeyRow(stringResource(R.string.game_settings_reset_row), Modifier.initialFocus(focused == "reset"), enabled = !none, sideways = true,
                onFocused = { if (it) onFocused("reset") }) { if (!none) onReset() }
            JoeyRow(stringResource(R.string.game_settings_copy_row), Modifier.initialFocus(focused == "copy"), value = "›", enabled = !none, sideways = true,
                onFocused = { if (it) onFocused("copy") }) { if (!none) onCopy() }
            SectionLabel(stringResource(R.string.game_settings_section_changed))
            if (none) Text(stringResource(R.string.game_settings_nothing_yet, name), style = JoeyTheme.type.note, color = c.textDim,
                modifier = Modifier.padding(horizontal = s.rowPadH, vertical = 6.dp))
            summary.changes.forEachIndexed { i, ch ->
                JoeyRow(ch.name, Modifier.initialFocus(focused == "ch$i"), value = ch.value, detail = stringResource(R.string.game_settings_global_is, ch.allGames), sideways = true,
                    onFocused = { if (it) onFocused("ch$i") },
                    leading = { _ -> RowTag(stringResource(ch.part.label), c.textSecondary, c.chip) }) { onOpen(ch.part, ch.row) }
            }
        }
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
        null -> {}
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
