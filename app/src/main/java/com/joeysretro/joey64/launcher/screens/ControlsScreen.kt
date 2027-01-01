package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.PopupRows
import com.joeysretro.joey64.launcher.components.TwoColumns
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.joeysretro.joey64.touch.TouchPreset
import com.joeysretro.joey64.touch.TouchSettings
import com.joeysretro.joey64.touch.PortraitSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.joeysretro.joey64.launcher.components.tabScroll
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.R
import com.joeysretro.joey64.controls.AutoMap
import com.joeysretro.joey64.controls.ControlsEditor
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.DeviceChoice
import com.joeysretro.joey64.controls.FastForwardMode
import com.joeysretro.joey64.controls.Hotkeys
import com.joeysretro.joey64.controls.HotkeyAction
import com.joeysretro.joey64.controls.InputNames
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.PadDevices
import com.joeysretro.joey64.controls.PadInput
import com.joeysretro.joey64.controls.Pak
import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.controls.RumbleOn
import com.joeysretro.joey64.controls.RumbleTo
import com.joeysretro.joey64.controls.PakDb
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.playing
import com.joeysretro.joey64.controls.listed
import com.joeysretro.joey64.controls.QuitTo
import com.joeysretro.joey64.controls.SlowMode
import com.joeysretro.joey64.controls.StickSource
import com.joeysretro.joey64.controls.StickLayout
import com.joeysretro.joey64.controls.Direction
import com.joeysretro.joey64.controls.layout
import com.joeysretro.joey64.controls.layoutRows
import com.joeysretro.joey64.controls.selectLayout
import com.joeysretro.joey64.controls.editDirections
import com.joeysretro.joey64.controls.directions
import com.joeysretro.joey64.controls.withDirection
import com.joeysretro.joey64.launcher.components.ButtonRow
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyButton
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.LocalFocusLanding
import com.joeysretro.joey64.launcher.components.PageChip
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.NumberRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.PopupInfoNote
import com.joeysretro.joey64.launcher.components.PopupWarnNote
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.TabChip
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.joeyFill
import com.joeysretro.joey64.launcher.controls.CaptureInput
import com.joeysretro.joey64.launcher.controls.CaptureSource
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.launcher.controls.ControlBus
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.data.LibraryGame
import com.joeysretro.joey64.launcher.library.GameLauncher
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.states.GameStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Controls (plan, Phase 4; mockups 1-11, 2026-11-06). Tabs: Player 1 to 4, Touch (only with a touchscreen), Hotkeys and
 * New controllers. A player's tab: Settings for (every game or one), the Controller row, then the N64 buttons, the D-pad
 * and C button groups (one row each, A opens the four directions: "Split" when they're not one thing), the stick, its dead
 * zone and the pak, with Auto map, View controller and Profiles over them. Everything is saved as it changes
 * (`files/controls/`, [ControlsStore]).
 *
 * Hosted by the launcher's rail ([ControlsScreen]) and by Game settings ([GameControlsPage]), in the
 * library or over the paused game, set to that game. The host passes the launcher's buttons in
 * through [ControlsSink] (X, Y, L / R) and asks it about B first.
 */
class ControlsSink {
    var onControl: (Control) -> Boolean = { false }
    /** B / Back: true when the page took it (closed a sub-page), false to close the page. */
    var onBack: () -> Boolean = { false }
    /** To a search result's tab and page. */
    var goTo: (ControlsPlace) -> Unit = {}
}

/**
 * Where Controls was when Y opened Search settings (the tab, Hotkeys' page, the focused row's name), so B back from
 * the Settings row it picked lands there again (RP5 nit 2026-12-06: it came back on Controller). [armed] only for that
 * return; opening Controls from the rail starts as before.
 */
class ControlsBack {
    internal var tab = 0
    internal var hotkeys: HotkeyPage? = null
    internal var row: String? = null
    var armed = false
}

/** Where a Controls row is: its [tab] (a player's rows: the player in use) and, on Hotkeys, its [hotkeys] page. */
class ControlsPlace(val tab: Int, val hotkeys: HotkeyPage? = null) {
    companion object {
        const val PLAYER = -1
        const val TOUCH = 4
        const val HOTKEYS = 5
        const val CONNECTING = 6
        /** The tabs there are, in their order. */
        fun tabs(touch: Boolean) = (0..CONNECTING).filter { it != TOUCH || touch }
    }
}

/** A page inside Controls › Hotkeys, with its hotkeys. */
enum class HotkeyPage(@StringRes val label: Int, @StringRes val help: Int, val actions: List<HotkeyAction>) {
    Slots(R.string.hotkeys_page_slots, R.string.hotkeys_page_slots_help,
        listOf(HotkeyAction.NextSlot, HotkeyAction.PrevSlot, HotkeyAction.UndoLoad, HotkeyAction.UndoSave)),
    Speed(R.string.hotkeys_page_speed, R.string.hotkeys_page_speed_help,
        listOf(HotkeyAction.FastForwardHold, HotkeyAction.SlowMotion, HotkeyAction.Pause, HotkeyAction.FrameAdvance)),
    Picture(R.string.hotkeys_page_picture, R.string.hotkeys_page_picture_help,
        listOf(HotkeyAction.VolumeUp, HotkeyAction.VolumeDown, HotkeyAction.Mute, HotkeyAction.UpscaleUp, HotkeyAction.UpscaleDown,
            HotkeyAction.NextShader, HotkeyAction.ShaderToggle, HotkeyAction.HdrToggle, HotkeyAction.TexPackToggle, HotkeyAction.Stats)),
    Other(R.string.hotkeys_page_other, R.string.hotkeys_page_other_help,
        listOf(HotkeyAction.Screenshot, HotkeyAction.Achievements, HotkeyAction.Turbo, HotkeyAction.DPadSwap, HotkeyAction.GameShark, HotkeyAction.Reset));

    val key get() = "hkp:$name"

    companion object {
        /** The hotkeys on the tab itself. */
        val EVERYDAY = listOf(HotkeyAction.PauseMenu, HotkeyAction.Save, HotkeyAction.Load, HotkeyAction.FastForward, HotkeyAction.Rewind, HotkeyAction.Quit)
        fun ofKey(focused: String) = entries.firstOrNull { it.key == focused }
    }
}

/** Controls on the launcher's rail. */
@Composable
fun ControlsScreen(onHints: (List<Hint>) -> Unit, onSearchPick: ((SearchRow) -> Unit)? = null, back: ControlsBack? = null,
                   /** A search result to land on. */
                   start: SearchRow? = null, game: String? = null, gameTitle: String? = null,
                   onClose: () -> Unit) {
    val sink = remember { ControlsSink() }
    BackHandler { if (!sink.onBack()) onClose() }
    DisposableEffect(Unit) {
        val handler: (Control) -> Boolean = { sink.onControl(it); true }
        ControlBus.push(handler)
        onDispose { ControlBus.pop(handler) }
    }
    val landing = LocalFocusLanding.current
    LaunchedEffect(Unit) { landing?.arm() }
    // Y: Search settings (queue 39); a pick opens Settings at that row ([onSearchPick]).
    var searching by remember { mutableStateOf(false) }
    // Back from a Settings search pick: the tab, page and row Y was pressed on ([ControlsBack]), taken once; the row
    // takes focus after the tab's own landing, as a search result does on Settings (not lit: it's a return).
    val returning = remember { back?.takeIf { it.armed }?.also { it.armed = false } }
    val seek = remember { com.joeysretro.joey64.launcher.components.RowSeek().also { it.label = start?.label ?: returning?.row } }
    LaunchedEffect(seek.lit) { if (seek.lit != null) { if (seek.lit != returning?.row) kotlinx.coroutines.delay(1200); seek.lit = null } }
    LaunchedEffect(seek.label) { if (seek.label != null) { kotlinx.coroutines.delay(1500); seek.label = null } }
    androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalRowSeek provides seek) {
        ControlsContent(game = game, gameTitle = gameTitle, inGame = false, sink = sink, onHints = onHints,
            onSearch = onSearchPick?.let { { searching = true } }, back = back, returning = returning, start = start?.controls)
    }
    if (searching) SettingsSearchPopup(onDismiss = { searching = false }, gameSave = game, otherTabs = true) { row ->
        searching = false
        val at = row.controls
        if (at != null) { seek.seek(row.label); sink.goTo(at) } else onSearchPick?.invoke(row)
    }
}

/**
 * One page of Controls inside Game settings, whose tabs and Settings for row it leaves out, under its own name: [at] a
 * player's or Touch's, or from a search Hotkeys' (and its page) or New controllers', set to the game [saveName] or, null, to every game. [inGame]: over the paused game (the pause menu's Game settings), so
 * the touch editor shows the paused frame.
 */
@Composable
fun GameControlsPage(saveName: String?, title: String, at: ControlsPlace, sink: ControlsSink, onHints: (List<Hint>) -> Unit, inGame: Boolean = false,
                     onSearch: (() -> Unit)? = null) =
    ControlsContent(game = saveName, gameTitle = title.takeIf { saveName != null }, inGame = inGame, sink = sink, onHints = onHints, start = at, onSearch = onSearch,
        startRow = when (at.tab) { ControlsPlace.TOUCH -> com.joeysretro.joey64.touch.TouchSettings.ROW_SHOW; ControlsPlace.HOTKEYS -> null; ControlsPlace.CONNECTING -> "cnAsk"; else -> "Controller" }, onePage = true)

private sealed interface Popup {
    data object Controller : Popup
    data object AutoConfirm : Popup
    data class OnePress(val layouts: List<AutoMap.Layout>) : Popup
    /** [back]: the popup to return to once a button is picked (Fast-forward's and Quit game's Button). */
    data class Remap(val target: Target, val back: Popup? = null) : Popup
    /** What presses one N64 button, on a narrow screen (no panel there; multimap mockup B1's card). */
    data class Inputs(val b: N64Button) : Popup
    /** The Hotkeys page's Fast-forward and Quit game rows (popups, 2026-11-07); [row] has focus on return. */
    data class FastForward(val row: String = "button") : Popup
    data object FfMode : Popup
    /** Slow motion and Rewind (Slow motion and Rewind mockup, 2026-11-08), Fast-forward's shape. */
    data class SlowMotion(val row: String = "button") : Popup
    data object SlowModeChoice : Popup
    data class Rewind(val row: String = "button") : Popup
    data object RewindBack : Popup
    data object RewindSteps : Popup
    data class QuitGame(val row: String = "button") : Popup
    /** Any other hotkey row (hotkeys mockup 2026-11-07): Button and Needs the hotkey button. */
    data class Hotkey(val action: HotkeyAction, val row: String = "button") : Popup
    data object QuitTo : Popup
    /** Whose hotkeys the page shows (Buttons and hotkeys per controller, mockup 2026-12-25, screen 5). */
    data object HotkeysFor : Popup
    data object Layout : Popup
    data class Move(val first: Direction, val other: Direction, val input: PadInput) : Popup
    data object Stick : Popup
    /** Stick feel (mockup 2026-11-07); [row] has focus on return from a row's choices. */
    data class StickFeel(val row: String = com.joeysretro.joey64.controls.StickFeel.RANGE) : Popup
    data class FeelChoice(val row: String) : Popup
    data object PakChoice : Popup
    /** Paks mockup 2026-11-08 (scratchpad build_paks2.py): Rumble on, the Transfer Pak setup and its lists. */
    data object RumbleOnChoice : Popup
    data class TransferSetup(val row: String = "game") : Popup
    data object GbGame : Popup
    data object GbSave : Popup
    /** Game Boy folders (Game Boy folder mockup 2026-11-08); B goes back to the list it came from. */
    data class GbFolders(val games: Boolean) : Popup
    data object Games : Popup
    data object PickGame : Popup
    data object Diagram : Popup
    /** Hold for C buttons' choices (stickless mockup 2026-11-13, screen 4). */
    data object CHold : Popup
    /** The C buttons row's choices on a narrow screen, and the question when the N64 stick is on the left stick
     *  (csticks mockup 2026-12-14, screens 1-2). */
    data object CGroup : Popup
    data object CLeftAsk : Popup
    /** Start: Reset tab for the player on screen (mockup B, 2026-11-07). */
    data object ResetPlayer : Popup
    /** Controls extras (mockup 2026-11-08): Tap to hold, Macros, Profiles. */
    data object Tap : Popup
    /** Turbo (mockup 2026-11-08, scratchpad build_turbo.py). */
    data object Turbo : Popup
    data object Macros : Popup
    /** Second N64 controller (two controllers drawing 2026-12-26): the card, a row's choices, controller 2's other buttons. */
    data class Second(val row: String = SecondRows.ON) : Popup
    data class SecondChoice(val row: String) : Popup
    data class SecondMore(val at: N64Button? = null) : Popup
    data object Profiles : Popup
    /** Touch controls (mockup 2026-11-09): a row's choices (Show, Hide when not touched, Stick), the resets, All games ›. */
    data class TouchChoice(val row: String) : Popup
    data object TouchResetLayouts : Popup
    data object TouchResetPage : Popup
    data object TouchGames : Popup
    data object TouchPickGame : Popup
    /** Start: Reset tab on Connecting. */
    data object ResetConnecting : Popup
}

/** What a remap popup sets. */
private sealed interface Target {
    /** [slot]: null replaces everything on [b] with one button (Change); an index replaces that one; [ADD] adds one. */
    data class Button(val b: N64Button, val slot: Int? = null) : Target
    data class Tilt(val d: Direction, val pending: Popup.Move? = null) : Target
    data object HotkeyButton : Target
    data class Hotkey(val action: HotkeyAction) : Target
    /** Hold for C buttons' Press a button… */
    data object CHold : Target
    /** Z of controller 1 ([z] 1) or 2, or another button of controller 2 ([z] 0, [b]); [label]: the row's name. */
    data class Second(val z: Int, val b: N64Button, val label: String) : Target
}

private const val DPAD = "DPad"
/** [Target.Button]'s slot for Add a button. */
private const val ADD = -1

/** An N64 button as Controls names it: "A", "D-pad up", "C left". The letters (and Start) are the N64's own labels. */
internal fun buttonName(words: Words, b: N64Button) = when (b) {
    N64Button.DUp -> words.get(R.string.controls_n64_dpad_up); N64Button.DDown -> words.get(R.string.controls_n64_dpad_down)
    N64Button.DLeft -> words.get(R.string.controls_n64_dpad_left); N64Button.DRight -> words.get(R.string.controls_n64_dpad_right)
    N64Button.CUp -> words.get(R.string.controls_n64_c_up); N64Button.CDown -> words.get(R.string.controls_n64_c_down)
    N64Button.CLeft -> words.get(R.string.controls_n64_c_left); N64Button.CRight -> words.get(R.string.controls_n64_c_right)
    else -> b.label
}

/** A D-pad or C direction's row name ("Up"). */
private fun dirLabel(words: Words, b: N64Button) = words.get(when (b) {
    N64Button.DUp, N64Button.CUp -> R.string.controls_dir_up; N64Button.DDown, N64Button.CDown -> R.string.controls_dir_down
    N64Button.DLeft, N64Button.CLeft -> R.string.controls_dir_left; else -> R.string.controls_dir_right
})
private val DPAD_KEYS = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
private const val CGROUP = "C"

@Composable
private fun ControlsContent(game: String?, gameTitle: String?, inGame: Boolean, sink: ControlsSink, onHints: (List<Hint>) -> Unit, start: ControlsPlace? = null, startRow: String? = null,
                            onSearch: (() -> Unit)? = null, back: ControlsBack? = null, returning: ControlsBack? = null, /** No tabs and no Settings for row. */ onePage: Boolean = false) {
    val context = LocalContext.current
    val words = rememberWords()
    val c = JoeyTheme.colors
    val s = JoeyTheme.spacing
    val store = remember(context) {
        val store = ControlsStore(context)
        if (store.hasAll()) PadDevices.fixStickless(store.all())?.let { store.saveAll(it); JLog.i(TAG, "controls: this device has no sticks, moved to the stickless setup") }
        PadDevices.fixToggleFaceOnce(store) { JLog.i(TAG, it) }
        // ControlsEditor snapshots the store during composition. An effect runs too late for the first visit.
        store.prepareForEditing(PadDevices.firstSet(com.joeysretro.joey64.launcher.layout.Tv.isTv(context)))
        store
    }
    var target by remember { mutableStateOf(game) }
    var targetTitle by remember { mutableStateOf(gameTitle) }
    val editor = remember(target) {
        ControlsEditor(store, target) { setup -> PadDevices.autoSetup(PadDevices.deviceFor(setup.device), setup.device, keep = null) }
    }
    var version by remember { mutableIntStateOf(0) }
    fun edit(block: () -> Unit) { block(); version++ }
    /** The tab in use: Player 1-4, Touch, Hotkeys, New controllers ([ControlsPlace]). */
    var tab by remember { mutableIntStateOf(returning?.tab ?: start?.tab?.coerceAtLeast(0) ?: 0) }
    // The player whose setup is shown; Touch is Player 1's.
    var player by remember { mutableIntStateOf(tab.takeIf { it < ControlsPlace.TOUCH } ?: 0) }
    // No Touch tab without a touchscreen, unless a game's own changed touch row was opened.
    val tabs = remember { ControlsPlace.tabs(com.joeysretro.joey64.launcher.layout.Tv.hasTouch(context) || tab == ControlsPlace.TOUCH) }
    val touchOpen = tab == ControlsPlace.TOUCH
    val hotkeysOpen = tab == ControlsPlace.HOTKEYS
    // The same for every game and player (newpad3 mockup 2026-11-17).
    val connectingOpen = tab == ControlsPlace.CONNECTING
    // Hotkeys' open page: one level, Back goes to its row.
    var hkPage by remember { mutableStateOf(returning?.hotkeys ?: start?.hotkeys) }
    var touchEdit by remember { mutableStateOf<Boolean?>(null) }
    val touchStore = remember { com.joeysretro.joey64.touch.TouchStore(context) }
    var touchVer by remember { mutableIntStateOf(0) }
    val touchNow = remember(target, touchVer) { touchStore.forGame(target) }
    val touchBase = remember(target, touchVer) { if (target == null) com.joeysretro.joey64.touch.TouchSettings() else touchStore.all() }
    val pageSizes = remember(touchNow, androidx.compose.ui.platform.LocalConfiguration.current) {
        val dm = context.resources.displayMetrics
        com.joeysretro.joey64.video.PortraitLayout.sizes(touchNow, dm.widthPixels, dm.heightPixels)
    }
    val displayedSize = touchNow.pageSize.takeIf { it in pageSizes } ?: PortraitSize.Full
    fun setTouch(t: com.joeysretro.joey64.touch.TouchSettings, vararg drop: String) { touchStore.save(target, t, drop.toSet()); touchVer++ }
    val touchOwn = remember(target, touchVer) { target?.let { touchStore.ownRows(it) }.orEmpty() }
    // Renames and deletes made while the layout editor is open, for the layout it saves at Done.
    var macroRenames by remember { mutableStateOf(mapOf<String, String>()) }
    var macroRemoved by remember { mutableStateOf(setOf<String>()) }
    /** A player's macros changed; player 1's Macro buttons follow a rename or delete (code audit 4, D-M3). */
    fun setMacros(p: Int, setup: com.joeysretro.joey64.controls.PlayerSetup, m: List<com.joeysretro.joey64.controls.Macro>) {
        val old = setup.macros.map { it.name }
        edit { editor.set(p, setup.copy(macros = m)) }
        if (p != 0) return
        val new = m.map { it.name }
        if (old.size == new.size) old.zip(new).filter { (a, b) -> a != b }.forEach { (a, b) ->
            macroRenames = macroRenames.mapValues { (_, v) -> if (v == a) b else v } + (a to b) }
        macroRemoved = macroRemoved + ((old.toSet() - new.toSet()) - macroRenames.keys)
        touchStore.macrosChanged(old, new) { save -> store.forGame(save).players[0].macros.map { it.name } }
        touchVer++
    }
    var popup by remember { mutableStateOf<Popup?>(null) }
    var focused by remember { mutableStateOf(startRow ?: hkPage?.let { "hk" + it.actions[0].name } ?: if (hotkeysOpen) "hkFor" else PageNav.FOR) }
    var focusedTab by remember { mutableIntStateOf(0) }
    var connectVer by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(setOf<String>()) }
    fun openTab(n: Int, page: HotkeyPage? = null) {
        val first = page?.let { "hk" + it.actions[0].name } ?: when (n) { ControlsPlace.HOTKEYS -> "hkFor"; ControlsPlace.CONNECTING -> "cnAsk"; else -> PageNav.FOR }
        // From one player to the next focus stays on the row it's on.
        if (focused != "tabs" && (n >= ControlsPlace.TOUCH || tab >= ControlsPlace.TOUCH)) focused = first
        tab = n; hkPage = page; open = emptySet()
        if (n < ControlsPlace.TOUCH) player = n else if (n == ControlsPlace.TOUCH) player = 0
    }
    fun step(by: Int) = openTab(tabs[(tabs.indexOf(tab).coerceAtLeast(0) + by + tabs.size) % tabs.size])
    sink.goTo = { at -> if (at.tab == ControlsPlace.PLAYER) { if (tab >= ControlsPlace.TOUCH) openTab(player) } else openTab(at.tab, at.hotkeys) }
    // Hotkeys opens on the controller that's held (mockup 2026-12-25, screen 4).
    LaunchedEffect(hotkeysOpen) {
        if (hotkeysOpen) edit { editor.showHotkeysOf(com.joeysretro.joey64.controls.LastPad.device()?.let { PadDevices.choiceFor(it, editor.padNames()) } ?: DeviceChoice.BuiltIn) }
    }
    // Devices change while the page is open (a pad connects): read again whenever a popup closes.
    val pads = remember(popup, version) {
        if (PadDevices.samePads(store)) editor.reload()
        PadDevices.pads()
    }

    @Suppress("UNUSED_EXPRESSION") version // edits recompose through it
    val shown = editor.shown
    val setup = remember(shown, player, pads) { shown.listed(PadDevices.twoSticks(shown.players[0].device)).players[player] }
    // Player 1 plays with both controllers: nobody else is Player 2 meanwhile, and only the pak is set here (screen 4).
    val taken2 = setup.device == DeviceChoice.Second
    val dev = remember(setup.device, pads) { PadDevices.deviceFor(setup.device) }
    val face = remember(dev) { faceFor(dev) }
    // The C buttons row's choices (csticks mockup 2026-12-14): 0 Right stick, 1 Left stick, 2 Split (opens the
    // four rows). Left stick while the N64 stick is on the left stick asks first (screen 2).
    fun setCOn(stick: Map<N64Button, PadInput>, moveStick: Boolean) = edit {
        val s0 = N64Button.C.fold(setup) { a, b -> a.with(b, stick.getValue(b)) }.copy(cHold = null)
        editor.set(player, (if (moveStick) s0.copy(stick = StickSource.RightStick) else s0).editDirections())
    }
    fun pickC(i: Int) {
        when (i) {
            0 -> setCOn(PadInput.RIGHT_STICK, false)
            1 -> if (setup.stick == StickSource.LeftStick || setup.stick == StickSource.LeftStickDPad ||
                setup.stick == StickSource.LeftStickTriggers) popup = Popup.CLeftAsk
                else setCOn(PadInput.LEFT_STICK, false)
            else -> { open = open + CGROUP; if (popup == Popup.CGroup) popup = null }
        }
    }
    // A built-in pad in its Xbox position: its face buttons named by its Xbox letters (issue #17). Read when the page draws,
    // not watched: a flip in the device's settings (Retroid Flip, RG477M) shows at the next redraw (the toggle is cached 500 ms).
    val xbox = com.joeysretro.joey64.Controllers.xboxLetters(dev)
    // N64-shaped pads: their C buttons read "C ↑", not "R stick ↑" (5g option A, 2026-11-28).
    val cn = remember(dev) { dev?.let { InputNames.cNames(PadDevices.layouts(it).firstOrNull()) } }
    // No sticks on this device's own pad (stickless mockup 2026-11-13).
    val stickless = remember(dev) { PadDevices.noSticks(dev) }
    val twoSticks = remember(setup.device, dev) { PadDevices.twoSticks(setup.device) }
    val portFree = !shown.players[1].plugged
    fun pickStick(source: StickSource) = edit {
        val next = if (source == StickSource.Split) setup.copy(stick = source, split = setup.directions)
            else setup.copy(stick = source)
        editor.set(player, next.editDirections())
    }
    fun directionName(d: Direction) = if (d.cButton) buttonName(words, d.button).replace("C ", "C-")
        else words.get(stickLabels[d.index])
    val off = setup.device == DeviceChoice.None
    val changed = editor.changed(player)
    // What the rows show: with the triggers on the stick no button has L2 or R2 (they're kept in [setup], so another Stick
    // choice gives them back).
    val played = remember(setup) { setup.played() }
    val triggersTaken = takenByStick(words, setup)

    // Auto pak on a game says which pak it picks.
    var trainGame by remember(target) { mutableStateOf(false) }
    var secondTip by remember(target) { mutableStateOf<com.joeysretro.joey64.controls.SecondPadTip?>(null) }
    var autoPak by remember(target) { mutableStateOf<Pak?>(null) }
    // A game with no Rumble Pak support that uses the Controller Pak: Rumble Pak is greyed (PakDb.resolve).
    var cpOnly by remember(target) { mutableStateOf(false) }
    // The Game Boy games this game's Transfer Pak takes (TransferPakDb); null: any.
    var tpakGroup by remember(target) { mutableStateOf<String?>(null) }
    LaunchedEffect(target) {
        val t = target ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            try {
                val game = LibraryDb.get(context).gameWithFile(t, GameStates::saveNameOf)
                val md5 = game?.md5
                secondTip = com.joeysretro.joey64.controls.SecondPadTip.of(game?.headerId)
                trainGame = com.joeysretro.joey64.controls.TrainController.matches(md5)
                autoPak = PakDb.auto(PakDb.load(context), PakDb.loadTransferAuto(context), md5,
                    PakDb.unlistedRemix(context, md5, game?.headerId, game?.packName))
                cpOnly = PakDb.controllerOnly(PakDb.loadControllerOnly(context), md5)
                tpakGroup = com.joeysretro.joey64.controls.TransferPakDb.groupOf(com.joeysretro.joey64.controls.TransferPakDb.load(context), md5)
            } catch (e: Exception) { JLog.e(TAG, "Auto pak: can't look up $t: $e") }
        }
    }

    // ---- the launcher's buttons ----
    val current by rememberUpdatedState(Triple(focused, player, hotkeysOpen))
    // Y notes where it was pressed ([ControlsBack]) before Search settings opens.
    val rowActions = com.joeysretro.joey64.launcher.components.LocalRowActions.current
    val search by rememberUpdatedState(onSearch?.let { open -> {
        back?.let { it.tab = tab; it.hotkeys = hkPage; it.row = rowActions?.focused?.title }
        open()
    } })
    // The player page's list panel, here so X inside a button's list removes the focused input.
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val touchPage by rememberUpdatedState(touchOpen)
    // A tab change from a row lands on the new tab's first row (as Settings does); from the tab row focus stays there.
    // Without it R2 onto Hotkeys left focus on the top bar (Odin 2 Portal 2026-11-13).
    val tabLanding = LocalFocusLanding.current
    sink.onControl = { control ->
        val (row, p, hk) = current
        // Y opens Search settings and X resets (queue 39, 2026-12-06, as on Settings).
        if (touchPage) when (control) {
            Control.TabPrev, Control.PagePrev -> { if (row != "tabs") tabLanding?.arm(); step(-1); true }
            Control.TabNext, Control.PageNext -> { if (row != "tabs") tabLanding?.arm(); step(1); true }
            Control.Search -> { search?.invoke(); true }
            Control.Extra -> {
                when (row) {
                    "Tap", "Macros" -> if (target != null) edit { resetRow(editor, 0, row) }
                    "tResetLayouts", PageNav.FOR, "tabs", "tChipEdit" -> {}
                    "tPresetLand", "tPresetPort" -> {
                        val vertical = row == "tPresetPort"
                        if (target == null) setTouch(touchNow.withPreset(vertical, touchBase.preset(vertical)))
                        // The preset and the layout are one of a game's own rows: Global's layout comes with its preset.
                        else (if (vertical) TouchSettings.ROW_PORTRAIT else TouchSettings.ROW_LANDSCAPE).let { setTouch(touchNow.rowFrom(it, touchBase), it) }
                    }
                    else -> setTouch(touchNow.rowFrom(row, touchBase), row)
                }
                true
            }
            Control.Options -> { popup = Popup.TouchResetPage; true }
            else -> false
        } else if (connectingOpen) when (control) {
            Control.TabPrev, Control.PagePrev -> { if (row != "tabs") tabLanding?.arm(); step(-1); true }
            Control.TabNext, Control.PageNext -> { if (row != "tabs") tabLanding?.arm(); step(1); true }
            // Its two rows have nothing to clear or reset one by one; Start resets the tab.
            Control.Extra -> true
            Control.Search -> { search?.invoke(); true }
            Control.Options -> { popup = Popup.ResetConnecting; true }
            else -> false
        } else when (control) {
            // L2 / R2 too (2026-11-13): Player 1-4, Touch, Hotkeys and New controllers; in the launcher L1 / R1 move along the top bar.
            Control.TabPrev, Control.PagePrev -> { if (row != "tabs") tabLanding?.arm(); step(-1); true }
            Control.TabNext, Control.PageNext -> { if (row != "tabs") tabLanding?.arm(); step(1); true }
            Control.Extra -> {
                val b = N64Button.entries.firstOrNull { it.name == row }
                if (row == PageNav.FOR || row == "tabs" || row == "hkFor" || HotkeyPage.ofKey(row) != null) Unit
                else if (!hk && b != null && panel.isInside) {
                    // Inside the button's list: X removes the focused input; the last one stays (X on the row clears it).
                    val s = editor.shown.players[p]
                    val i = panel.focusedChoice
                    val list = s.played().inputs(b)
                    if (list.size > 1 && i in list.indices) { edit { editor.set(p, s.withInputs(b, list).withRemoved(b, i)) }; panel.reland() }
                } else if (hk) edit { if (row != "hkButton" && hotkeyAtDefault(editor, row)) clearHotkey(editor, row) else resetHotkey(editor, row) }
                // X on a changed row resets it; on a row already at its default it clears it.
                // Tap to hold and Macros: X is Use All games on a game; on All games they have no default but none.
                else if (row.startsWith("Tilt")) edit {
                    val i = row.last().digitToInt()
                    editor.set(p, setup.withDirection(i, if (target == null) null else editor.all.players[p].directions[i]))
                }
                else if (row in CLEARABLE_ROWS && rowAtDefault(editor, p, row)) edit { clearRow(editor, p, row) }
                else if (!(row in EXTRA_ROWS && target == null)) edit { resetRow(editor, p, row) }
                true
            }
            Control.Search -> { search?.invoke(); true }
            Control.Options -> { if (!hk && editor.shown.players[p].device != DeviceChoice.None) popup = Popup.ResetPlayer; true }
            else -> false
        }
    }
    sink.onBack = {
        hkPage?.let { p -> tabLanding?.arm(); focused = p.key; hkPage = null; true } ?: false
    }

    // ---- hints ----
    /** Whether X would change the touch page's [row]. */
    fun touchChanged(row: String) = when (row) {
        "Tap", "Macros" -> !rowAtDefault(editor, 0, row)
        "tPresetLand", "tPresetPort" -> (row == "tPresetPort").let { vertical ->
            if (target == null) touchNow.withPreset(vertical, touchBase.preset(vertical)) != touchNow
            else (if (vertical) TouchSettings.ROW_PORTRAIT else TouchSettings.ROW_LANDSCAPE).let { it in touchOwn || touchNow.rowFrom(it, touchBase) != touchNow } }
        else -> row in touchOwn || touchNow.rowFrom(row, touchBase) != touchNow
    }
    val backLabel = stringResource(R.string.hint_back)
    val hChange = stringResource(R.string.hint_change)
    val hOpen = stringResource(R.string.hint_open)
    val hResetDefault = stringResource(R.string.hint_reset_to_default)
    val hUseGlobal = stringResource(R.string.hint_use_global)
    val hClear = stringResource(R.string.hint_clear)
    val resetLabel = if (target == null) hResetDefault else hUseGlobal
    // X's word on a row it can clear: Clear once the row has its default, else the reset (queue 39).
    // The reset is offered only when it would change something.
    val atDefault = rowAtDefault(editor, player, focused)
    val xReset = if (atDefault) null else Hint("X", resetLabel)
    val xRow = if (!off && focused in CLEARABLE_ROWS && atDefault) Hint("X", hClear) else xReset
    val xHotkey = when {
        focused == "hkFor" -> null
        focused == "hkButton" -> if (editor.hotkeys.button == KeyEvent.KEYCODE_BUTTON_SELECT) null else Hint("X", hResetDefault)
        hotkeyAtDefault(editor, focused) -> Hint("X", hClear)
        else -> Hint("X", hResetDefault)
    }
    val ctlHints = (when {
            focused == PageNav.FOR -> listOf(Hint("A", hChange), Hint("B", backLabel))
            focused == "tabs" -> listOf(Hint("A", hOpen), Hint("B", backLabel))
            // The list panel adds "▶ Choices" after A.
            connectingOpen -> listOf(Hint("A", hChange), Hint("Start", stringResource(R.string.hint_reset_tab)), Hint("B", backLabel))
            hotkeysOpen && HotkeyPage.ofKey(focused) != null -> listOf(Hint("A", hOpen), Hint("B", backLabel))
            hotkeysOpen -> listOfNotNull(Hint("A", if (focused == "hkFastForward" || focused == "hkQuit") hOpen else hChange), xHotkey,
                Hint("B", backLabel))
            focused.startsWith("chip") -> listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", backLabel))
            focused == "DeadZone" || (focused == "RumbleStrength" && !off) -> listOfNotNull(Hint("◀▶", hChange), xReset,
                Hint("B", backLabel))
            taken2 && focused != "Pak" -> listOf(Hint("B", backLabel))
            focused == "Controller" -> listOf(Hint("A", hChange), Hint("B", backLabel))
            // Pak and Rumble on: nothing for X to clear (paks mockup screen 1's hints).
            (focused == "Pak" && pakOpen(setup, tpakGroup, target)) || (focused == "RumbleOn" && !off) -> listOfNotNull(Hint("A", hChange),
                xReset, Hint("B", backLabel))
            focused == "StickFeel" && !off -> listOfNotNull(Hint("A", hOpen), xReset,
                Hint("B", backLabel))
            off -> listOf(Hint("B", backLabel))
            focused in EXTRA_ROWS -> listOfNotNull(Hint("A", hChange), if (target == null) null else xReset,
                Hint("B", backLabel))
            else -> listOfNotNull(Hint("A", hChange), xRow, Hint("B", backLabel))
        }).let { if (hotkeysOpen || connectingOpen || off) it else withResetHint(words, it) }.let { withControlsSearch(words, it, onSearch != null) }

    val landing = LocalFocusLanding.current
    LaunchedEffect(Unit) { landing?.arm() }

    // "Mario Kart loaded" after a profile loads (mockup 9), for 3 seconds.
    var loaded by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(loaded) { if (loaded != null) { kotlinx.coroutines.delay(3_000L); loaded = null } }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(horizontal = s.margin).padding(top = 2.dp, bottom = 6.dp)) {
        val gameName = targetTitle?.let { com.joeysretro.joey64.launcher.components.gameName(it) } ?: target
        // Settings for, the first row of a player's tab and of Touch.
        val nav = PageNav(null, null, if (onePage) null else ForGame(gameName ?: stringResource(R.string.settings_global), target != null) { popup = if (touchOpen) Popup.TouchGames else Popup.Games }) {}
        // Down from the tabs lands on the chips (it went past them to the list), Up from the list on the first chip, or the
        // one last used (it went to View controller, the chip nearest the list's middle). RG 47G1 2026-12-14.
        val chipsEntry = remember { androidx.compose.ui.focus.FocusRequester() }
        val firstChip = remember { androidx.compose.ui.focus.FocusRequester() }
        /** The buttons under a player's tab and Touch. They scroll sideways like the tabs (PC emulator 2026-12-05: "Profi..."). */
        @Composable
        fun chips(content: @Composable () -> Unit) = com.joeysretro.joey64.launcher.components.OutlineRoom {
            com.joeysretro.joey64.launcher.components.WrapChips(Modifier.padding(top = 4.dp, bottom = 6.dp)
                .focusRequester(chipsEntry).focusRestorer(firstChip).focusGroup(), gap = 12.dp, content = content)
        }
        // A focus stop too (2026-11-09): Up from the chips, ◀ ▶, A picks the tab.
        if (!onePage) SettingsTabs(tabs.map { controlsTabName(words, it) },
                tabs.indexOf(tab), onFocused = { if (it) focused = "tabs" }, onTabFocused = { focusedTab = it }, down = if (connectingOpen || hotkeysOpen) null else chipsEntry) { if (tabs[it] != tab || hkPage != null) openTab(tabs[it]) }
        val heading = hkPage?.let { stringResource(it.label) } ?: if (onePage) controlsTabName(words, tab) else null
        if (heading != null) PageHeading(heading)
        // While a tab has focus the panel is about that tab, as on Settings.
        val tabHelp = if (focused == "tabs" && !onePage) tabs[focusedTab.coerceIn(tabs.indices)].let { t -> com.joeysretro.joey64.launcher.components.PanelInfo(controlsTabName(words, t),
                stringResource(R.string.settings_help_and_tab_row, tabLine(words, t), stringResource(TAB_ROW_HELP))) }
            else com.joeysretro.joey64.launcher.components.LocalPanelHelp.current
        androidx.compose.runtime.CompositionLocalProvider(com.joeysretro.joey64.launcher.components.LocalPanelHelp provides tabHelp) {
        if (touchOpen) {
            // The layout for the way the screen is held now; the rows below have both.
            val upright = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
            chips { PageChip(stringResource(R.string.touch_row_edit_layout), Modifier.focusRequester(firstChip).initialFocus(focused == "tChipEdit"),
                onFocused = { if (it) focused = "tChipEdit" }) { touchEdit = upright } }
            val showSize = remember(target, androidx.compose.ui.platform.LocalConfiguration.current) {
                val enabled = com.joeysretro.joey64.video.VideoStore(context).forGame(target)
                    .on(com.joeysretro.joey64.video.VideoKey.PortraitPage)
                PortraitSize.available(context, enabled)
            }
            TouchControlsPage(touchNow, showSize, displayedSize, shown.players[0], nav, touchOwn,
                editor.changed(0), focused, onFocused = { focused = it },
                onEdit = { touchEdit = it },
                onPopup = { row -> popup = when (row) { "Tap" -> Popup.Tap; "Macros" -> Popup.Macros; "tResetLayouts" -> Popup.TouchResetLayouts
                    else -> Popup.TouchChoice(row) } },
                onSet = { setTouch(it) }, hints = withControlsSearch(words, touchPageHints(focused, target != null, touchChanged(focused), backLabel), onSearch != null), onHints = onHints, modifier = Modifier.weight(1f),
                own = com.joeysretro.joey64.launcher.gamesettings.rememberOwnLine(target == null, version to touchVer, focused) { touch() })
        } else {
            if (trainGame && tab < ControlsPlace.TOUCH) TrainNote(com.joeysretro.joey64.controls.TrainController.available(shown))
            if (connectingOpen) {
                ConnectingPage(words, store, focused, ctlHints, onHints, connectVer) { focused = it }
            } else if (hotkeysOpen) {
                HotkeysPage(editor, version, pads, focused, ctlHints, onHints, hkPage, { p -> landing?.arm(); focused = "hk" + p.actions[0].name; hkPage = p }, onFocused = { focused = it }, onOpen = { popup = it }) { popup = Popup.Remap(it) }
            } else {
            chips {
                PageChip(stringResource(R.string.controls_chip_auto_map), Modifier.focusRequester(firstChip), onFocused = { if (it) focused = "chipAuto" }) { if (!off && !taken2) popup = Popup.AutoConfirm }
                PageChip(stringResource(R.string.controls_chip_view), onFocused = { if (it) focused = "chipView" }) { if (!taken2) popup = Popup.Diagram }
                PageChip(stringResource(R.string.controls_chip_profiles), onFocused = { if (it) focused = "chipProfiles" }) { if (!off && !taken2) popup = Popup.Profiles }
            }
            // One list with the panel beside it (2026-11-11): the focused row's help, and the choices of
            // Stick, Pak and Rumble on.
            // The panel's X words follow the hint bar's: clears at the default, else resets / uses global (RP5 check 2026-12-06).
            val xLine = words.get(if (focused !in CLEARABLE_ROWS || rowAtDefault(editor, player, focused)) R.string.controls_x_clears
                else if (target == null) R.string.controls_x_default else R.string.controls_x_global)
            // A player with no controller keeps the Pak row when a Transfer Pak can plug them in (as on the Paks card).
            val pakRowOn = focused == "Pak" && off && pakOpen(setup, tpakGroup, target)
            val (ctlTitle, ctlHelp0) = controlsRowHelp(words, player, focused, played, face, cn, xbox, off && !pakRowOn, stickless, N64Button.entries.filterTo(HashSet()) { setup.inputs(it) != played.inputs(it) }, wide = panel.isWide, xLine = xLine)
            val ctlHelp = if (focused == "Stick" && !panel.isWide && triggersTaken != null) ctlHelp0 + " " + triggersTaken.first + " " + triggersTaken.second
                else if (pakRowOn) words.get(R.string.paks_no_controller_tpak) + "\n\n" + ctlHelp0
                else if (focused == SECOND && !panel.isWide) listOfNotNull(ctlHelp0, secondTip?.let { words.get(it.title) + ": " + words.get(it.text) }).joinToString(" ") else ctlHelp0
            val focusedButton = N64Button.entries.firstOrNull { it.name == focused }
            val ctlInfo = when {
                focused == PageNav.FOR -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.settings_for), words.get(R.string.controls_help_chip_game))
                taken2 && focused != "Pak" -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.second_pad_p2_title), words.get(R.string.second_pad_p2_help))
                off -> com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp)
                focused == SECOND -> com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp, lines = listOfNotNull(secondTip?.let { words.get(it.title) to words.get(it.text) }))
                focused == "CHold" -> com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp,
                    holdChoices(words, setup, xbox).map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label, it.detail, it.on) }) { i ->
                    if (i == HOLD_PRESS) popup = Popup.Remap(Target.CHold) else edit { editor.set(player, withHold(setup, HOLD_KEYS[i], face).editDirections()) } }
                focused == CGROUP && setup.cHold == null -> com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp,
                    cChoices(words, setup).map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label, it.detail, it.on) }) { i ->
                    pickC(i) }
                focused == "Stick" -> com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp,
                    stickChoices(words, setup, dev).map { com.joeysretro.joey64.launcher.components.PanelChoice(it.label, it.detail, it.on, enabled = it.enabled,
                        detailMaxLines = it.detailMaxLines, isNew = it.isNew) },
                    // X works inside too: on a game it's Use global (screen 1's hints).
                    insideHints = if (target == null) null else { _ -> listOf(Hint("A", words.get(R.string.hint_pick)), Hint("\u25C0", words.get(R.string.hint_back_to_the_list)),
                        Hint("X", hUseGlobal), Hint("B", backLabel)) },
                    // Under the help, so it can't be missed after picking (triggers mockup 2026-12-22, screen 2).
                    top = triggersTaken?.let { t -> { TakenByStickNote(t) } }) { i ->
                    pickStick(StickSource.entries[i]) }
                focused == "RumbleOn" -> {
                    val motor = com.joeysretro.joey64.launcher.layout.Tv.hasVibrator(context)
                    val ons = if (motor) RumbleOn.entries else RumbleOn.entries.filter { it != RumbleOn.Device }
                    com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp,
                        ons.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), words.get(if (!motor && it == RumbleOn.Controller) R.string.controls_rumble_own_motor else it.detail),
                            it == setup.rumbleOn) }) { i -> edit { editor.set(player, setup.copy(rumbleOn = ons[i])) } }
                }
                focusedButton != null -> inputsInfo(words, focusedButton, played, face, cn, xbox, ctlTitle, ctlHelp) { slot ->
                    popup = Popup.Remap(Target.Button(focusedButton, slot)) }
                // Whose the buttons are (mockup 2026-12-25, screen 1).
                focused == "Controller" && setup.device is DeviceChoice.Pad -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.controls_controller_title, player + 1),
                    words.get(R.string.controls_controller_sub, player + 1), top = if (target == null) { { OwnButtonsNote(setup.device.name, pads.any { PadDevices.isBuiltIn(it) }) } } else null)
                else -> com.joeysretro.joey64.launcher.components.PanelInfo(ctlTitle, ctlHelp)
            }
            // Into [row]'s choices beside the list. A tap lands on a row that isn't focused yet while the panel still has the
            // last row's choices (C buttons opened Stick's, 2026-12-22): its own popup opens then.
            fun enterFrom(row: String) = focused == row && panel.enter()
            // A on a button row: Change (one button) beside the panel; on a narrow screen, the button's list.
            fun onButton(b: N64Button) { popup = if (panel.isWide) Popup.Remap(Target.Button(b)) else Popup.Inputs(b) }
            com.joeysretro.joey64.launcher.components.ListPanel(panel, ctlInfo, ctlHints, onHints, Modifier.weight(1f),
                own = com.joeysretro.joey64.launcher.gamesettings.rememberOwnLine(target == null && !off, version to player, focused) { controls(player) }) {
                ForGameRow(nav, focused) { focused = it }
                SectionLabel(stringResource(R.string.controls_section_controller))
                JoeyRow(stringResource(if (target == null) R.string.controls_row_controller else R.string.controls_row_controller_global), Modifier.initialFocus(focused == "Controller"), value = deviceName(words, setup.device) + (if (stickless) stringResource(R.string.controls_no_sticks_suffix) else "") + (if (taken2) "" else "  ›"), sideways = true,
                    onFocused = { if (it) focused = "Controller" }) { if (!taken2) popup = Popup.Controller }
                if (!taken2) {
                SectionLabel(stringResource(R.string.controls_section_buttons))
                for (b in N64Button.BUTTONS) BindingRow(b, b.label, played, face, cn, xbox, off, b.name in changed, { focused = it }, taken = setup.inputs(b) != played.inputs(b)) { onButton(b) }
                SectionLabel(stringResource(R.string.controls_section_dpad_c))
                for ((key, label, dirs) in listOf(Triple(DPAD, words.get(R.string.controls_group_dpad), N64Button.DPAD), Triple(CGROUP, words.get(R.string.controls_row_c_buttons), N64Button.C))) {
                    // The D-pad moves the stick: its row is greyed (stickless mockup 2026-11-13, screen 2).
                    val dpadIsStick = key == DPAD && setup.stick.usesDPad
                    val expanded = key in open && !dpadIsStick
                    val hold = setup.cHold?.takeIf { key == CGROUP }
                    val value = when {
                        dpadIsStick -> words.get(R.string.controls_dpad_moves_stick)
                        hold != null && expanded -> setup.cHoldPlayed()?.let { words.get(R.string.controls_hold_key, InputNames.key(words, it.code, null, xbox)) } ?: words.get(R.string.controls_none)
                        hold != null -> holdSummary(words, setup, xbox)
                        else -> InputNames.group(words, played, dirs, cn) ?: words.get(R.string.controls_split)
                    }
                    JoeyRow(label, value = value + if (expanded) "  ∨" else "  ›", enabled = !off && !dpadIsStick, sideways = true, choices = key == CGROUP && !expanded && hold == null,
                        dot = dirs.any { it.name in changed } || (key == CGROUP && "CHold" in changed),
                        onFocused = { if (it) focused = key }) {
                        // C buttons (csticks mockup 2026-12-14): A opens Right stick / Left stick / Split, Split
                        // opens the four rows; open, A closes them. With Hold for C buttons it opens as before.
                        if (dpadIsStick) Unit
                        else if (key == CGROUP && !expanded && hold == null) { if (!enterFrom(CGROUP)) popup = Popup.CGroup }
                        else open = if (expanded) open - key else open + key
                    }
                    if (expanded && key == CGROUP) JoeyRow(stringResource(R.string.controls_row_c_hold), Modifier.padding(start = 16.dp),
                        value = (setup.cHoldPlayed()?.let { InputNames.key(words, it.code, null, xbox) } ?: stringResource(R.string.controls_none)) + "  ›", enabled = !off, sideways = true,
                        dot = "CHold" in changed, choices = true, onFocused = { if (it) focused = "CHold" }) { if (!enterFrom("CHold")) popup = Popup.CHold }
                    if (expanded) for (b in dirs) BindingRow(b, arrow(b) + " " + dirLabel(words, b), played, face, cn, xbox, off, b.name in changed, { focused = it }, indent = true,
                        prefix = hold?.let { (setup.cHoldPlayed()?.let { k -> InputNames.key(words, k.code, null, xbox) } ?: words.get(R.string.controls_none)) + " + " } ?: "", taken = setup.inputs(b) != played.inputs(b)) {
                        onButton(b)
                    }
                }
                SectionLabel(stringResource(R.string.controls_section_stick))
                val layout = setup.layout().let { if (player != 0 && it == StickLayout.Two) StickLayout.Custom else it }
                JoeyRow(stringResource(R.string.stick_layout), value = stringResource(layout.titleId) + "  ›",
                    enabled = !off, sideways = true, dot = changed.any { it in layoutRows },
                    onFocused = { if (it) focused = "Layout" }) { popup = Popup.Layout }
                JoeyRow(stringResource(R.string.controls_row_stick), value = stringResource(if (player == 0 && setup.second.on && twoSticks && portFree) setup.second.stick1.label else setup.stick.label) + "  ›", enabled = !off, sideways = true,
                    dot = "Stick" in changed,
                    choices = true, onFocused = { if (it) focused = "Stick" }) { if (!enterFrom("Stick")) popup = Popup.Stick }
                if (setup.stick == StickSource.Split && !(player == 0 && setup.second.on && twoSticks && portFree)) {
                    for (i in 0..3) JoeyRow(stringResource(stickLabels[i]), Modifier.padding(start = 16.dp),
                        value = InputNames.of(words, setup.split[i], face, cn, xbox), enabled = !off,
                        dot = "Stick" in changed, onFocused = { if (it) focused = "Tilt$i" }) {
                        popup = Popup.Remap(Target.Tilt(Direction(i)))
                    }
                    Text(stringResource(R.string.stick_split_help), Modifier.padding(horizontal = 12.dp),
                        style = JoeyTheme.type.note, color = JoeyTheme.colors.textDim)
                }
                if (stickless) JoeyRow(stringResource(R.string.controls_row_dead_zone), value = stringResource(R.string.controls_no_stick), enabled = false, sideways = true,
                    dot = "DeadZone" in changed, onFocused = { if (it) focused = "DeadZone" })
                else NumberRow(stringResource(R.string.controls_row_dead_zone), setup.deadZone, PlayerSetup.DEAD_ZONE_RANGE, "${setup.deadZone}%", enabled = !off,
                    dot = "DeadZone" in changed, onFocused = { if (it) focused = "DeadZone" }) { edit { editor.set(player, setup.copy(deadZone = it)) } }
                JoeyRow(stringResource(R.string.controls_row_stick_feel), value = if (stickless) stringResource(R.string.controls_no_stick) else stickFeelValue(words, setup.feel) + "  ›", enabled = !off && !stickless, sideways = true,
                    dot = changed.any { it.startsWith("Feel.") },
                    onFocused = { if (it) focused = "StickFeel" }) { popup = Popup.StickFeel() }
                }
                SectionLabel(stringResource(R.string.controls_section_pak))
                JoeyRow(stringResource(R.string.controls_row_pak), value = (if (setup.pak == Pak.Rumble && cpOnly) stringResource(R.string.paks_no_rumble_here)
                        else if (off && !setup.plugged) stringResource(R.string.controls_none)
                        else pakValue(words, setup.pak, autoPak, setup)) + "  ›", enabled = pakOpen(setup, tpakGroup, target), sideways = true,
                    dot = "Pak" in changed,
                    // A opens the pak popup at once, never the panel's column first (2026-11-17: the column, then a
                    // popup for the Transfer Pak, was two steps for one choice).
                    onFocused = { if (it) focused = "Pak" }) { popup = Popup.PakChoice }
                if (!taken2) {
                // Greyed when the pak can't be a Rumble Pak (paks mockup 2026-11-08, screens 1 and 4a).
                val rumble = !off && when (setup.pak) { Pak.Rumble -> !cpOnly; Pak.Auto -> autoPak == null || autoPak == Pak.Rumble; else -> false }
                JoeyRow(stringResource(R.string.controls_row_rumble_on), value = stringResource(setup.rumbleOn.label) + "  ›", enabled = rumble, sideways = true,
                    dot = "RumbleOn" in changed,
                    choices = true, onFocused = { if (it) focused = "RumbleOn" }) { if (rumble && !enterFrom("RumbleOn")) popup = Popup.RumbleOnChoice }
                val strengthWorks = remember(setup.device, setup.rumbleOn, pads, editor.shown.players.map { it.device }) { rumbleStrengthWorks(context, dev, setup, editor.shown.players) }
                if (!strengthWorks) JoeyRow(stringResource(R.string.controls_row_rumble_strength), value = stringResource(R.string.controls_full_only), enabled = rumble, sideways = true,
                    dot = "RumbleStrength" in changed, onFocused = { if (it) focused = "RumbleStrength" })
                else NumberRow(stringResource(R.string.controls_row_rumble_strength), setup.rumbleStrength, PlayerSetup.RUMBLE_RANGE, "${setup.rumbleStrength}%", enabled = rumble,
                    dot = "RumbleStrength" in changed, onFocused = { if (it) focused = "RumbleStrength" }) { edit { editor.set(player, setup.copy(rumbleStrength = it)) } }
                SectionLabel(stringResource(R.string.controls_section_extras))
                JoeyRow(stringResource(R.string.controls_row_tap), value = com.joeysretro.joey64.controls.latchLabel(words, setup.latch) + "  ›", enabled = !off, sideways = true,
                    dot = "Tap" in changed, onFocused = { if (it) focused = "Tap" }) { popup = Popup.Tap }
                JoeyRow(stringResource(R.string.controls_row_turbo), value = com.joeysretro.joey64.controls.turboLabel(words, setup.turbo) + "  ›", enabled = !off, sideways = true,
                    dot = "Turbo" in changed, onFocused = { if (it) focused = "Turbo" }) { popup = Popup.Turbo }
                JoeyRow(stringResource(R.string.controls_row_macros), value = macrosValue(words, setup.macros.size) + "  ›", enabled = !off, sideways = true,
                    dot = "Macros" in changed, onFocused = { if (it) focused = "Macros" }) { popup = Popup.Macros }
                // One person with both controllers of a two-controller game: Player 1's alone.
                if (player == 0) JoeyRow(stringResource(R.string.second_pad), value = when {
                        !portFree && !off -> stringResource(R.string.stick_layout_busy)
                        !twoSticks && !off -> stringResource(R.string.second_pad_needs)
                        else -> stringResource(if (setup.second.on) R.string.common_on else R.string.common_off) + "  ›" },
                    enabled = !off && twoSticks && portFree, sideways = true, dot = SECOND in changed, onFocused = { if (it) focused = SECOND }) { if (!off && twoSticks && portFree) popup = Popup.Second() }
                }
            }
        }
        }
        }
        }
    loaded?.let { name ->
        com.joeysretro.joey64.launcher.components.JoeyToast(stringResource(R.string.controls_chip_profiles), stringResource(R.string.controls_profile_loaded, name),
            stringResource(R.string.controls_profile_loaded_where, player + 1, targetTitle ?: stringResource(R.string.settings_global)), Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 16.dp))
    }
    }

    // ---- popups ----
    val close = { popup = null }
    when (val p = popup) {
        null -> {}
        Popup.ResetConnecting -> ResetTabPopup(words.get(R.string.connecting_reset_title), words.get(R.string.connecting_reset_text),
            words.get(R.string.settings_reset_keep_mine), words.get(R.string.settings_reset_to_defaults), close) {
            store.saveConnecting(com.joeysretro.joey64.controls.ConnectSettings()); connectVer++; close() }
        Popup.Controller -> ControllerPopup(player, shown.players.map { it.device }, pads, editor, close) { choice, d ->
            edit { editor.setDevice(player, choice, PadDevices.autoSetup(d, choice)) }
            close()
        }
        Popup.HotkeysFor -> HotkeysForPopup(editor, pads, close) { d -> edit { editor.showHotkeysOf(d) }; close() }
        Popup.AutoConfirm -> AutoMapConfirm(player, deviceName(words, setup.device), dev, close) {
            val layouts = dev?.let { PadDevices.layouts(it) }.orEmpty()
            if (layouts.size > 1) popup = Popup.OnePress(layouts)
            else { edit { editor.autoMap(player, PadDevices.autoSetup(dev, setup.device)) }; close() }
        }
        is Popup.OnePress -> OnePressPopup(deviceName(words, setup.device)) { code ->
            val layout = code?.let { AutoMap.pickByPress(p.layouts, it) }
            val mapped = if (layout != null) AutoMap.fromLayout(setup.device, layout, face ?: AutoMap.FaceCodes.POSITION)
                else AutoMap.byPosition(setup.device, PadDevices.face(dev))
            edit { editor.autoMap(player, mapped) }
            close()
        }
        Popup.Layout -> StickLayoutPopup(setup, player, twoSticks, portFree, close) { choice ->
            edit { editor.set(player, setup.selectLayout(choice)) }
            open = if (choice == StickLayout.Custom) open + CGROUP else open - CGROUP
            close()
        }
        is Popup.Move -> {
            val name = directionName(p.first)
            val other = directionName(p.other)
            val base = p.first.editBase(setup, played)
            val old = p.first.get(base)
            val from = InputNames.of(words, old, face, cn, xbox)
            val to = InputNames.of(words, p.input, face, cn, xbox)
            MoveDirectionPopup(name, other, from, to, close, {
                edit { editor.set(player, p.other.set(p.first.set(base, p.input), old)) }
                close()
            }) { popup = Popup.Remap(Target.Tilt(p.other, p)) }
        }
        is Popup.Remap -> RemapPopup(p.target, played, editor, face, cn, xbox) { input, keyCode ->
            val d = when (val t = p.target) {
                is Target.Tilt -> t.d
                is Target.Button -> if (t.b in N64Button.C) Direction(N64Button.C.indexOf(t.b), true,
                    if (t.slot == ADD) played.inputs(t.b).size else t.slot ?: 0) else null
                else -> null
            }
            if (d != null && input != null) {
                val pending = (p.target as? Target.Tilt)?.pending
                val base = if (pending != null) pending.first.set(pending.first.editBase(setup, played), pending.input)
                    else d.editBase(setup, played)
                val taken = d.conflict(base, input)
                if (taken != null) {
                    popup = pending ?: Popup.Move(d, taken, input)
                } else {
                    edit { editor.set(player, d.set(base, input)) }
                    popup = p.back
                }
                return@RemapPopup
            }
            if (input != null || keyCode != null) edit {
                when (val t = p.target) {
                    is Target.Tilt -> Unit
                    is Target.Button -> editor.set(player, when {
                        t.slot == null -> setup.with(t.b, input)
                        input == null -> setup
                        t.slot == ADD -> setup.withInputs(t.b, played.inputs(t.b)).withAdded(t.b, input)
                        else -> setup.withInputs(t.b, played.inputs(t.b)).withReplaced(t.b, t.slot, input)
                    })
                    Target.HotkeyButton -> keyCode?.let { editor.setHotkeys(editor.hotkeys.withButton(it)) }
                    is Target.Hotkey -> keyCode?.let { editor.setHotkeys(editor.hotkeys.withKey(t.action, it)) }
                    Target.CHold -> keyCode?.let { editor.set(player, withHold(setup, it, face).editDirections()) }
                    is Target.Second -> (input as? PadInput.Key ?: keyCode?.let { PadInput.Key(it) })?.let { k ->
                        editor.set(player, setup.copy(second = when (t.z) { 1 -> setup.second.withZ1(k); 2 -> setup.second.withZ2(k); else -> setup.second.withMore(t.b, k) })) }
                }
            }
            popup = p.back
        }
        is Popup.Inputs -> InputsPopup(p.b, played, face, cn, xbox, close, onPick = { slot -> popup = Popup.Remap(Target.Button(p.b, slot), p) }) { i ->
            edit { editor.set(player, setup.withInputs(p.b, played.inputs(p.b)).withRemoved(p.b, i)) }
        }
        is Popup.Hotkey -> HotkeyPopup(p.action, editor, version, p.row, close, player1 = hotkeysPlayer1(editor),
            onButton = { popup = Popup.Remap(Target.Hotkey(p.action), Popup.Hotkey(p.action, "button")) }) { h -> edit { editor.setHotkeys(h) } }
        is Popup.FastForward -> FastForwardPopup(editor, version, p.row, close, hotkeysPlayer1(editor),
            onButton = { popup = Popup.Remap(Target.Hotkey(HotkeyAction.FastForward), Popup.FastForward("button")) },
            onMode = { popup = Popup.FfMode }) { h -> edit { editor.setHotkeys(h) } }
        Popup.FfMode -> ChoicePopup(words.get(R.string.hotkeys_mode), null,
            FastForwardMode.entries.map { Choice(words.get(it.label), words.get(it.detail), it == editor.hotkeys.ffMode, experimental = it.experimental) }, { popup = Popup.FastForward("mode") }) { i ->
            edit { editor.setHotkeys(editor.hotkeys.copy(ffMode = FastForwardMode.entries[i])) }; popup = Popup.FastForward("mode")
        }
        is Popup.SlowMotion -> SlowMotionPopup(editor, version, p.row, close, hotkeysPlayer1(editor),
            onButton = { popup = Popup.Remap(Target.Hotkey(HotkeyAction.SlowMotion), Popup.SlowMotion("button")) },
            onMode = { popup = Popup.SlowModeChoice }) { h -> edit { editor.setHotkeys(h) } }
        Popup.SlowModeChoice -> ChoicePopup(words.get(R.string.hotkeys_mode), null,
            SlowMode.entries.map { Choice(words.get(it.label), words.get(it.detail), it == editor.hotkeys.slowMode) }, { popup = Popup.SlowMotion("mode") }) { i ->
            edit { editor.setHotkeys(editor.hotkeys.copy(slowMode = SlowMode.entries[i])) }; popup = Popup.SlowMotion("mode")
        }
        is Popup.Rewind -> RewindPopup(editor, version, p.row, close, hotkeysPlayer1(editor),
            onButton = { popup = Popup.Remap(Target.Hotkey(HotkeyAction.Rewind), Popup.Rewind("button")) },
            onBack = { popup = Popup.RewindBack }, onSteps = { popup = Popup.RewindSteps }) { h -> edit { editor.setHotkeys(h) } }
        Popup.RewindBack -> ChoicePopup(words.get(R.string.hotkeys_how_far_back), words.get(R.string.hotkeys_how_far_back_sub),
            Hotkeys.REWIND_SECONDS.map { s -> Choice(Hotkeys.rewindSecondsLabel(words, s), words.get(R.string.hotkeys_about_mb_memory, Hotkeys.rewindMb(s, editor.hotkeys.rewindEvery)),
                s == editor.hotkeys.rewindSeconds) }, { popup = Popup.Rewind("back") }) { i ->
            edit { editor.setHotkeys(editor.hotkeys.copy(rewindSeconds = Hotkeys.REWIND_SECONDS[i])) }; popup = Popup.Rewind("back")
        }
        Popup.RewindSteps -> ChoicePopup(words.get(R.string.hotkeys_steps), words.get(R.string.hotkeys_steps_sub),
            Hotkeys.REWIND_STEPS.map { n -> Choice(Hotkeys.rewindEveryLabel(words, n), words.get(R.string.hotkeys_about_mb_for, Hotkeys.rewindMb(editor.hotkeys.rewindSeconds, n), Hotkeys.rewindSecondsLabel(words, editor.hotkeys.rewindSeconds)),
                n == editor.hotkeys.rewindEvery) }, { popup = Popup.Rewind("steps") }) { i ->
            edit { editor.setHotkeys(editor.hotkeys.copy(rewindEvery = Hotkeys.REWIND_STEPS[i])) }; popup = Popup.Rewind("steps")
        }
        is Popup.QuitGame -> QuitGamePopup(editor, version, p.row, close, hotkeysPlayer1(editor),
            onButton = { popup = Popup.Remap(Target.Hotkey(HotkeyAction.Quit), Popup.QuitGame("button")) },
            onQuitTo = { popup = Popup.QuitTo }) { h -> edit { editor.setHotkeys(h) } }
        Popup.QuitTo -> ChoicePopup(words.get(R.string.hotkeys_quit_to), null,
            QuitTo.entries.map { Choice(words.get(it.label), words.get(it.detail), it == editor.hotkeys.quitTo) }, { popup = Popup.QuitGame("to") }) { i ->
            edit { editor.setHotkeys(editor.hotkeys.copy(quitTo = QuitTo.entries[i])) }; popup = Popup.QuitGame("to")
        }
        Popup.CGroup -> ChoicePopup(words.get(R.string.controls_c_title), words.get(R.string.controls_c_sub), cChoices(words, setup), close) { i ->
            pickC(i); if (popup == Popup.CGroup) close()
        }
        Popup.CLeftAsk -> ChoicePopup(words.get(R.string.controls_c_left_ask_title), words.get(R.string.controls_c_left_ask_sub),
            listOf(Choice(words.get(R.string.controls_c_left_ask_move), words.get(R.string.controls_c_left_ask_move_detail), false),
                Choice(words.get(R.string.hint_cancel), null, false)), close) { i ->
            if (i == 0) setCOn(PadInput.LEFT_STICK, true); close()
        }
        Popup.Stick -> ChoicePopup(words.get(R.string.controls_stick_title, player + 1), words.get(R.string.controls_stick_help),
            stickChoices(words, setup, dev), close, note = triggersTaken) { i ->
            pickStick(StickSource.entries[i]); close()
        }
        is Popup.StickFeel -> StickFeelPopup(player, setup, changed, if (target == null) null else editor.all.players[player].feel, p.row, close,
            onSet = { f -> edit { editor.set(player, setup.copy(feel = f)) } },
            onReset = { row -> edit { editor.resetRow(player, row) } },
            onChoice = { row -> popup = Popup.FeelChoice(row) })
        is Popup.FeelChoice -> {
            val choices = feelChoices(words, setup.feel, p.row)
            ChoicePopup(feelLabel(words, p.row), null, choices.map { it.first }, { popup = Popup.StickFeel(p.row) }) { i ->
                edit { editor.set(player, setup.copy(feel = choices[i].second)) }; popup = Popup.StickFeel(p.row)
            }
        }
        Popup.PakChoice -> ChoicePopup(words.get(R.string.controls_pak_title, player + 1), words.get(R.string.paks_choice_sub),
            Pak.entries.map {
                // Transfer Pak is set for one game: each game needs its own Game Boy game (screen 2).
                val oneGame = it == Pak.Transfer && target == null
                val noRumble = it == Pak.Rumble && cpOnly
                // Without a controller only a Transfer Pak plugs the port in (PlayerSetup.plugged), as on the Paks card.
                val needsPad = setup.device == DeviceChoice.None && it != Pak.Transfer && it != Pak.None
                Choice(pakValue(words, it, autoPak), when { oneGame -> words.get(R.string.paks_one_game); needsPad -> words.get(R.string.paks_needs_controller)
                        noRumble -> words.get(NO_RUMBLE); else -> pakDetail(words, it) },
                    it == setup.pak, enabled = !oneGame && !noRumble && !needsPad)
            }, close) { i ->
            val pak = Pak.entries[i]
            edit { editor.set(player, setup.copy(pak = pak)) }
            // Transfer Pak opens its setup (screen 4), also when it was already the pak.
            popup = if (pak == Pak.Transfer) Popup.TransferSetup() else null
        }
        Popup.RumbleOnChoice -> {
            // A TV has no motor of its own: no This device (Android TV mockup 2026-11-09, screen 7).
            val motor = com.joeysretro.joey64.launcher.layout.Tv.hasVibrator(context)
            val ons = if (motor) RumbleOn.entries else RumbleOn.entries.filter { it != RumbleOn.Device }
            ChoicePopup(words.get(R.string.controls_rumble_title, player + 1), words.get(R.string.controls_rumble_help),
                ons.map { Choice(words.get(it.label), words.get(if (!motor && it == RumbleOn.Controller) R.string.controls_rumble_own_motor else it.detail), it == setup.rumbleOn) }, close) { i ->
                edit { editor.set(player, setup.copy(rumbleOn = ons[i])) }; close()
            }
        }
        is Popup.TransferSetup -> TransferSetupPopup(targetTitle ?: target ?: "", setup, p.row, close,
            onGame = { popup = Popup.GbGame }, onSave = { popup = Popup.GbSave })
        Popup.GbGame -> GameBoyListPopup(games = true, setup = setup, group = tpakGroup, n64Title = targetTitle ?: target ?: "", onDismiss = { popup = Popup.TransferSetup("game") },
            onFolders = { popup = Popup.GbFolders(true) }) { game, save ->
            edit { editor.set(player, setup.copy(gbGame = game, gbSave = save)) }; popup = Popup.TransferSetup("game")
        }
        Popup.GbSave -> GameBoyListPopup(games = false, setup = setup, group = tpakGroup, n64Title = targetTitle ?: target ?: "", onDismiss = { popup = Popup.TransferSetup("save") },
            onFolders = { popup = Popup.GbFolders(false) }, onDefaultSave = { save -> edit { editor.set(player, setup.copy(gbSave = save)) } }) { save, _ ->
            edit { editor.set(player, setup.copy(gbSave = save)) }; popup = Popup.TransferSetup("save")
        }
        is Popup.GbFolders -> GameBoyFoldersPopup { popup = if (p.games) Popup.GbGame else Popup.GbSave }
        Popup.Games -> GamesForPopup(words.get(R.string.settings_for), words.get(R.string.controls_games_for_sub), target,
            gamesWithOwn = { editor.gamesWithOwn() }, changeCount = { editor.changeCount(it) }, what = words.get(R.string.controls_games_for_what),
            onDismiss = close, onPick = { save, title -> target = save; targetTitle = title; close() },
            onPickGame = { popup = Popup.PickGame }, onRemoved = { save -> edit { editor.removeGame(save) } })
        Popup.PickGame -> PickGamePopup(words.get(R.string.controls_pick_game_sub), { popup = Popup.Games }) { save, title -> target = save; targetTitle = title; close() }
        // B is a button to try like any other, so it closes only held; a TV remote's Back closes at once.
        Popup.Diagram -> JoeyDialog(onDismiss = close, hints = listOf(Hint(if (com.joeysretro.joey64.launcher.layout.Tv.isTv(context)) "B"
            else words.get(R.string.controls_hold_key, "B"), words.get(R.string.hint_close))), width = 760.dp) {
            // As it plays: with a second N64 controller on, Player 1's buttons are controller 1's here.
            val set = remember(shown, twoSticks) { shown.playing(twoSticks) }
            ControllerDiagram(player, deviceName(words, setup.device), set.players[player].played(), face, cn, xbox,
                com.joeysretro.joey64.launcher.controls.rememberPadTry(player, set, store, close))
        }
        Popup.CHold -> ChoicePopup(words.get(R.string.controls_row_c_hold), words.get(R.string.controls_c_hold_sub), holdChoices(words, setup, xbox), close) { i ->
            if (i == HOLD_PRESS) popup = Popup.Remap(Target.CHold) else { edit { editor.set(player, withHold(setup, HOLD_KEYS[i], face).editDirections()) }; close() }
        }
        Popup.Tap -> TapToHoldPopup(player, setup.latch, { l -> edit { editor.set(player, setup.copy(latch = l)) } }, close)
        Popup.Turbo -> TurboPopup(player, setup.turbo, setup.turboSpeed, setup.latch,
            { t, s -> edit { editor.set(player, setup.copy(turbo = t, turboSpeed = s)) } }, close)
        Popup.Macros -> MacrosPopup(player, setup.macros, editor.hotkeysFor(setup.device), { m -> setMacros(player, setup, m) }, close, xbox)
        is Popup.Second -> SecondPadPopup(setup, face, cn, xbox, p.row, close, onSet = { x -> edit { editor.set(player, setup.copy(second = x)) } }) { row ->
            popup = when (row) {
                SecondRows.Z1 -> Popup.Remap(Target.Second(1, N64Button.Z, words.get(R.string.second_pad_z1)), Popup.Second(row))
                SecondRows.Z2 -> Popup.Remap(Target.Second(2, N64Button.Z, words.get(R.string.second_pad_z2)), Popup.Second(row))
                SecondRows.MORE -> Popup.SecondMore()
                else -> Popup.SecondChoice(row)
            }
        }
        is Popup.SecondChoice -> {
            val of = secondChoices(words, p.row, setup, face, cn, xbox)
            ChoicePopup(words.get(when (p.row) { SecondRows.STICK1 -> R.string.second_pad_stick1; SecondRows.STICK2 -> R.string.second_pad_stick2; else -> R.string.controls_row_c_buttons }),
                null, of.map { it.first }, { popup = Popup.Second(p.row) }) { i -> edit { editor.set(player, setup.copy(second = of[i].second)) }; popup = Popup.Second(p.row) }
        }
        is Popup.SecondMore -> SecondMorePopup(setup, face, cn, xbox, p.at, { popup = Popup.Second(SecondRows.MORE) }, { x -> edit { editor.set(player, setup.copy(second = x)) } }) { b ->
            popup = Popup.Remap(Target.Second(0, b, buttonName(words, b)), Popup.SecondMore(b)) }
        Popup.Profiles -> ProfilesPopup(player, deviceName(words, setup.device), targetTitle ?: target, editor, version,
            onChanged = { version++ }, onLoaded = { name -> loaded = name; close() }, onDismiss = close)
        is Popup.TouchChoice -> when (p.row) {
            "tPresetLand", "tPresetPort" -> {
                val vertical = p.row == "tPresetPort"
                ChoicePopup(words.get(if (vertical) R.string.touch_preset_port else R.string.touch_preset_land), null,
                    TouchPreset.entries.map { preset ->
                        val info = if (preset == TouchPreset.Custom && !touchNow.hasCustom(vertical))
                            R.string.touch_preset_create else preset.info
                        Choice(words.get(preset.label), words.get(info), preset == touchNow.preset(vertical))
                    }, close) { i ->
                        val preset = TouchPreset.entries[i]
                        close()
                        if (preset == TouchPreset.Custom && !touchNow.hasCustom(vertical)) touchEdit = vertical
                        else setTouch(touchNow.withPreset(vertical, preset))
                    }
            }
            TouchSettings.ROW_COLOURS -> ChoicePopup(words.get(R.string.touch_row_colours), words.get(R.string.touch_colours_sub),
                com.joeysretro.joey64.touch.TouchColours.entries.map { Choice(words.get(it.label), it.detail?.let { d -> words.get(d) }, it == touchNow.colours) }, close) { i ->
                setTouch(touchNow.copy(colours = com.joeysretro.joey64.touch.TouchColours.entries[i])); close() }
            TouchSettings.ROW_PAGE -> ChoicePopup(words.get(R.string.touch_row_page_size), null,
                pageSizes.map { Choice(words.get(it.label), words.get(it.detail), it == displayedSize, detailMaxLines = Int.MAX_VALUE) }, close) { i ->
                setTouch(touchNow.copy(pageSize = pageSizes[i]))
                close()
            }
            com.joeysretro.joey64.touch.TouchSettings.ROW_SHOW -> ChoicePopup(words.get(R.string.controls_touch_show_title), null,
                com.joeysretro.joey64.touch.TouchShow.entries.map { Choice(words.get(it.label), words.get(it.detail), it == touchNow.show) }, close) { i ->
                setTouch(touchNow.copy(show = com.joeysretro.joey64.touch.TouchShow.entries[i])); close() }
            com.joeysretro.joey64.touch.TouchSettings.ROW_HIDE -> ChoicePopup(words.get(R.string.controls_touch_hide_title), words.get(R.string.controls_touch_hide_sub),
                com.joeysretro.joey64.touch.TouchSettings.HIDE_STEPS.map { Choice(com.joeysretro.joey64.touch.TouchSettings.hideLabel(words, it), null, it == touchNow.hideAfter) }, close) { i ->
                setTouch(touchNow.copy(hideAfter = com.joeysretro.joey64.touch.TouchSettings.HIDE_STEPS[i])); close() }
            else -> ChoicePopup(words.get(R.string.controls_row_stick), words.get(R.string.controls_touch_stick_sub),
                com.joeysretro.joey64.touch.TouchStick.entries.map { Choice(words.get(it.label), words.get(it.detail), it == touchNow.stick) }, close) { i ->
                setTouch(touchNow.copy(stick = com.joeysretro.joey64.touch.TouchStick.entries[i])); close() }
        }
        Popup.TouchResetLayouts -> ResetTabPopup(words.get(R.string.controls_touch_reset_layouts_title),
            words.get(if (target == null) R.string.controls_touch_reset_layouts_text_all else R.string.controls_touch_reset_layouts_text_game),
            words.get(R.string.controls_touch_keep_layouts), words.get(R.string.controls_touch_reset_layouts), close) {
            setTouch(touchNow.rowFrom("tLandscape", touchBase).rowFrom("tPortrait", touchBase), "tLandscape", "tPortrait"); close()
        }
        Popup.TouchResetPage -> {
            val g = targetTitle ?: target
            if (target == null) ResetTabPopup(words.get(R.string.controls_touch_reset_title), words.get(R.string.controls_touch_reset_text),
                words.get(R.string.settings_reset_keep_mine), words.get(R.string.settings_reset_to_defaults), close) {
                setTouch(com.joeysretro.joey64.touch.TouchSettings()); JLog.i(TAG, "reset page: touch controls, All games"); close()
            } else if (touchOwn.isEmpty()) NothingToResetPopup(words.get(R.string.controls_touch_nothing_title, g ?: ""),
                words.get(R.string.controls_touch_nothing_text), close)
            else ResetTabPopup(words.get(R.string.controls_touch_use_global_title), words.get(R.string.controls_touch_use_global_text, g ?: ""),
                words.get(R.string.settings_reset_keep_its), words.get(R.string.settings_reset_use_global), close) {
                touchStore.removeGame(target!!); touchVer++; JLog.i(TAG, "reset page: touch controls, a game"); close()
            }
        }
        Popup.TouchGames -> GamesForPopup(words.get(R.string.settings_for), words.get(R.string.controls_touch_games_for_sub), target,
            gamesWithOwn = { touchStore.gamesWithOwn() }, changeCount = { touchStore.changeCount(it) }, what = words.get(R.string.controls_touch_games_for_what),
            onDismiss = close, onPick = { save, title -> target = save; targetTitle = title; close() },
            onPickGame = { popup = Popup.TouchPickGame }, onRemoved = { save -> touchStore.removeGame(save); touchVer++ })
        Popup.TouchPickGame -> PickGamePopup(words.get(R.string.controls_touch_pick_game_sub), { popup = Popup.TouchGames }) { save, title ->
            target = save; targetTitle = title; close() }
        Popup.ResetPlayer -> {
            val who = words.get(R.string.controls_player_n, player + 1)
            val g = targetTitle ?: target ?: ""
            if (target == null) ResetTabPopup(words.get(R.string.controls_reset_player_title, who), words.get(R.string.controls_reset_player_text, who, deviceName(words, setup.device)),
                words.get(R.string.settings_reset_keep_mine), words.get(R.string.settings_reset_to_defaults), close) {
                edit { editor.resetPlayer(player) }; JLog.i(TAG, "reset tab: player ${player + 1}, All games"); close()
            } else if (changed.isEmpty()) NothingToResetPopup(words.get(R.string.controls_player_nothing_title, who), words.get(R.string.controls_player_nothing_text, g, who), close)
            else ResetTabPopup(words.get(R.string.controls_player_use_global_title, who),
                words.get(R.string.controls_player_use_global_text, changesGo(words, changed.size, words.get(R.string.controls_where_player_game, who, g)), who),
                words.get(R.string.settings_reset_keep_its), words.get(R.string.settings_reset_use_global), close) {
                edit { editor.resetPlayer(player) }; JLog.i(TAG, "reset tab: player ${player + 1}, a game"); close()
            }
        }
    }

    // The layout editor (mockup screens 3-6), over the paused game or, in the launcher, a screenshot.
    touchEdit?.let { portrait ->
        val p1 = editor.shown.players[0]
        TouchEditor(portrait, touchNow, touchBase, touchNow.opacity, touchNow.colours, p1.macros, inGame,
            macrosPopup = { onClose -> MacrosPopup(0, editor.shown.players[0].macros, editor.hotkeysFor(editor.shown.players[0].device),
                { m -> setMacros(0, editor.shown.players[0], m) }, onClose,
                com.joeysretro.joey64.Controllers.xboxLetters(PadDevices.deviceFor(editor.shown.players[0].device))) }) { edited, reset ->
            touchEdit = null
            if (edited == null) {
                if (reset) (if (portrait) "tPortrait" else "tLandscape").let { setTouch(touchNow.rowFrom(it, touchBase), it) }
                macroRenames = emptyMap(); macroRemoved = emptySet()
                return@TouchEditor
            }
            // The editor's own list still has the names from when it opened.
            val seen = editor.shown.players[0].macros.map { it.name }.toSet()
            val list = com.joeysretro.joey64.touch.TouchSettings(landscape = edited).withMacros(macroRenames, macroRemoved, seen).landscape ?: edited
            macroRenames = emptyMap(); macroRemoved = emptySet()
            setTouch(touchNow.withLayout(portrait, list))
            JLog.i(TAG, "touch controls: ${if (portrait) "portrait" else "landscape"} layout saved, ${list.count { !it.hidden }} controls shown")
        }
    }
}

private const val TAG = "Joey64Controls"
private val EXTRA_ROWS = setOf("Tap", "Turbo", "Macros", SECOND)
private const val SECOND = "Second"

/** The Macros row's value: "None", "1 macro", "2 macros". */
private fun macrosValue(words: Words, n: Int) = if (n == 0) words.get(R.string.controls_none) else words.plural(R.plurals.controls_macros_count, n, n)

/** The player page's panel title and help for the focused row (list + panel, 2026-11-11). */
/**
 * The Pak row can be opened: a player with a controller, or one without whose Transfer Pak plugs them in, or (on a game
 * that uses the Transfer Pak) one who could set one up (the Paks card's rule, PaksPopup).
 */
private fun pakOpen(setup: PlayerSetup, tpakGroup: String?, target: String?) =
    setup.device != DeviceChoice.None || setup.plugged || (tpakGroup != null && target != null)

private fun controlsRowHelp(words: Words, player: Int, row: String, setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, off: Boolean, stickless: Boolean = false, taken: Set<N64Button> = emptySet(),
                            wide: Boolean = true, xLine: String = words.get(R.string.controls_x_clears)): Pair<String, String> {
    fun t(id: Int) = words.get(id)
    if (off) return t(R.string.controls_help_off_title) to t(R.string.controls_help_off)
    N64Button.entries.firstOrNull { it.name == row }?.let { b ->
        // Titled as the popups are, "C up" / "D-pad up", not the row's bare "Up" (5g, 2026-11-28).
        return buttonName(words, b) to words.get(R.string.controls_help_button, buttonName(words, b), if (b in taken && setup.inputs(b).isEmpty()) words.get(R.string.controls_none) else InputNames.list(words, setup.inputs(b), face, cn, xbox),
            words.get(if (wide) R.string.controls_help_button_wide else R.string.controls_help_button_narrow, xLine))
    }
    val hold = setup.cHoldPlayed()?.let { InputNames.key(words, it.code, null, xbox) }
    return when (row) {
        "Controller" -> t(R.string.controls_row_controller) to (if (stickless && setup.device == DeviceChoice.BuiltIn)
            (hold?.let { words.get(R.string.controls_help_controller_stickless_hold, it) } ?: t(R.string.controls_help_controller_stickless))
            else t(R.string.controls_help_controller))
        DPAD -> t(R.string.controls_group_dpad) to t(if (setup.stick.usesDPad) R.string.controls_help_dpad_stick else R.string.controls_help_dpad)
        CGROUP -> t(R.string.controls_row_c_buttons) to (if (hold != null) words.get(R.string.controls_help_c_hold, hold) else t(R.string.controls_help_c))
        "CHold" -> t(R.string.controls_row_c_hold) to t(R.string.controls_help_c_hold_row)
        "Layout" -> t(R.string.stick_layout) to t(R.string.stick_layout_key)
        "Tilt0", "Tilt1", "Tilt2", "Tilt3" -> t(stickLabels[row.last().digitToInt()]) to t(R.string.stick_split_help)
        "Stick" -> words.get(R.string.controls_stick_title, player + 1) to t(R.string.controls_stick_help)
        "DeadZone" -> t(R.string.controls_row_dead_zone) to t(if (stickless) R.string.controls_help_no_stick else R.string.controls_help_dead_zone)
        "StickFeel" -> t(R.string.controls_row_stick_feel) to t(if (stickless) R.string.controls_help_no_stick else R.string.controls_help_stick_feel)
        "Pak" -> t(R.string.controls_row_pak) to t(R.string.controls_help_pak)
        "RumbleOn" -> t(R.string.controls_row_rumble_on) to t(R.string.controls_rumble_help)
        "RumbleStrength" -> t(R.string.controls_row_rumble_strength) to t(R.string.controls_help_rumble_strength)
        "Tap" -> t(R.string.controls_row_tap) to t(R.string.controls_help_tap)
        "Turbo" -> t(R.string.controls_row_turbo) to t(R.string.controls_help_turbo)
        "Macros" -> t(R.string.controls_row_macros) to t(R.string.controls_help_macros)
        SECOND -> t(R.string.second_pad) to t(R.string.second_pad_help)
        "chipAuto" -> t(R.string.controls_chip_auto_map) to t(R.string.controls_help_chip_auto)
        "chipView" -> t(R.string.controls_chip_view) to t(R.string.controls_help_chip_view)
        "chipProfiles" -> t(R.string.controls_chip_profiles) to t(R.string.controls_help_chip_profiles)
        else -> "" to ""
    }
}

@Composable
private fun BindingRow(b: N64Button, label: String, setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, off: Boolean, changed: Boolean,
                      onFocused: (String) -> Unit, indent: Boolean = false, prefix: String = "",
                      /** Its trigger moves the stick now: None, as the Stick panel's note says. */ taken: Boolean = false, onClick: () -> Unit) {
    JoeyRow(label, Modifier.padding(start = if (indent) 16.dp else 0.dp), value = prefix + (if (taken && setup.inputs(b).isEmpty()) stringResource(R.string.controls_none) else InputNames.list(rememberWords(), setup.inputs(b), face, cn, xbox)),
        enabled = !off, sideways = true, dot = changed,
        onFocused = { if (it) onFocused(b.name) }, onClick = onClick)
}

/**
 * A button row's panel (multimap mockup A1/A2): what presses it, each one A to change and X to remove, then
 * Add a button (greyed at [PlayerSetup.MAX_INPUTS]). ▶ goes in, landing on Add a button.
 */
private fun inputsInfo(words: Words, b: N64Button, setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, title: String, help: String,
                       onSlot: (Int) -> Unit): com.joeysretro.joey64.launcher.components.PanelInfo {
    val ins = setup.inputs(b)
    val name = buttonName(words, b)
    val head = words.get(R.string.controls_presses_head, name)
    val choices = ins.mapIndexed { i, x -> mappedInputChoice(words, x, face, cn, xbox, section = if (i == 0) head else null) } +
        addInputChoice(words, name, ins.size)
    return com.joeysretro.joey64.launcher.components.PanelInfo(title, help, choices, enterLabel = words.get(R.string.controls_add_more), landAt = ins.size,
        insideHints = { i -> inputHints(words, ins.size, i, "\u25C0") }) { i -> onSlot(if (i in ins.indices) i else ADD) }
}

/** Narrow screens: a button's list as a card (multimap mockup B1). */
@Composable
private fun InputsPopup(b: N64Button, setup: PlayerSetup, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, onDismiss: () -> Unit, onPick: (Int) -> Unit,
                        onRemove: (Int) -> Unit) {
    val ins = setup.inputs(b)
    val words = rememberWords()
    val add = addInputChoice(words, buttonName(words, b), ins.size)
    var focused by remember { mutableIntStateOf(ADD) }
    JoeyDialog(onDismiss = onDismiss, width = 460.dp,
        hints = inputHints(words, ins.size, focused, "B"),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X && focused in ins.indices && ins.size > 1) onRemove(focused) }) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(buttonName(words, b), words.get(R.string.controls_what_presses, buttonName(words, b)))
            ins.forEachIndexed { i, x ->
                val row = mappedInputChoice(words, x, face, cn, xbox)
                JoeyRow(row.label, Modifier.initialFocus(!add.enabled && i == 0),
                    detail = row.detail, detailMaxLines = row.detailMaxLines, onFocused = { if (it) focused = i }) { onPick(i) }
            }
            JoeyRow(add.label, Modifier.initialFocus(add.enabled), enabled = add.enabled,
                detail = add.detail, detailMaxLines = add.detailMaxLines,
                onFocused = { if (it) focused = -1 }) { onPick(ADD) }
        }
    }
}

private fun arrow(b: N64Button) = when (b) {
    N64Button.DUp, N64Button.CUp -> "↑"; N64Button.DDown, N64Button.CDown -> "↓"
    N64Button.DLeft, N64Button.CLeft -> "←"; else -> "→"
}

/** Face buttons are named with where they sit on gamepads; N64-style pads Joey64 knows show the plain names. */
private fun faceFor(dev: android.view.InputDevice?): AutoMap.FaceCodes? = when {
    dev == null -> AutoMap.FaceCodes.POSITION
    PadDevices.layouts(dev).isNotEmpty() -> null
    else -> PadDevices.face(dev)
}

internal fun deviceName(words: Words, d: DeviceChoice) = when (d) {
    DeviceChoice.BuiltIn -> words.get(R.string.controls_device_built_in)
    DeviceChoice.None -> words.get(R.string.controls_none)
    DeviceChoice.Second -> words.get(R.string.second_pad_player1s)
    is DeviceChoice.Pad -> d.name
}

/** C buttons' value with Hold for C buttons: "Hold R2 + A B X Y" (the C buttons' keys, by name). */
private fun holdSummary(words: Words, setup: PlayerSetup, xbox: Boolean): String {
    if (setup.cHold == null) return ""
    val keys = N64Button.C.map { setup.buttons[it] }
    val names = if (keys.all { it is PadInput.Key }) keys.map { InputNames.key(words, (it as PadInput.Key).code, null, xbox) }.sorted().joinToString(" ") else null
    return (setup.cHoldPlayed()?.let { words.get(R.string.controls_hold_key, InputNames.key(words, it.code, null, xbox)) } ?: words.get(R.string.controls_none)) + (names?.let { " + $it" } ?: "")
}

/** Hold for C buttons' choices, in order: R2, L2, Press a button…, None (stickless mockup 2026-11-13, screen 4). */
private val HOLD_KEYS = listOf(KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_L2, null, null)
private const val HOLD_PRESS = 2

/** The C buttons row's choices (csticks mockup 2026-12-14, screen 1); Split is ticked when neither stick has them. */
private fun cChoices(words: Words, setup: PlayerSetup): List<Choice> {
    val v = N64Button.C.map { setup.buttons[it] }
    val right = setup.cHold == null && N64Button.C.all { setup.extra[it].orEmpty().isEmpty() } && v == N64Button.C.map { PadInput.RIGHT_STICK[it] }
    val left = setup.cHold == null && N64Button.C.all { setup.extra[it].orEmpty().isEmpty() } && v == N64Button.C.map { PadInput.LEFT_STICK[it] }
    return listOf(
        Choice(words.get(R.string.controls_stick_right), words.get(R.string.controls_c_right_detail), right),
        Choice(words.get(R.string.controls_stick_left), words.get(R.string.controls_c_left_detail), left),
        Choice(words.get(R.string.controls_split), words.get(R.string.controls_c_split_detail), !right && !left),
    )
}

private fun holdChoices(words: Words, setup: PlayerSetup, xbox: Boolean): List<Choice> {
    val now = setup.cHold?.code
    fun detail(code: Int): String {
        val takers = N64Button.entries.filter { it !in N64Button.C && (setup.buttons[it] as? PadInput.Key)?.code == code }
        if (takers.isEmpty() || code == now) return words.get(if (code == AutoMap.C_HOLD) R.string.controls_hold_unused_recommended else R.string.controls_hold_unused)
        val who = takers.joinToString(words.get(R.string.controls_list_and)) { it.label }
        return if (now != null) words.get(R.string.controls_hold_moves, who, InputNames.key(words, now, null, xbox)) else words.get(R.string.controls_hold_takes, who)
    }
    return listOf(
        Choice("R2", detail(KeyEvent.KEYCODE_BUTTON_R2), now == KeyEvent.KEYCODE_BUTTON_R2),
        Choice("L2", detail(KeyEvent.KEYCODE_BUTTON_L2), now == KeyEvent.KEYCODE_BUTTON_L2),
        Choice(words.get(R.string.controls_press_a_button_choice), words.get(R.string.controls_any_button), now != null && now != KeyEvent.KEYCODE_BUTTON_R2 && now != KeyEvent.KEYCODE_BUTTON_L2),
        Choice(words.get(R.string.controls_none), words.get(R.string.controls_hold_none_detail), now == null),
    )
}

/**
 * [setup] with Hold for C buttons on [code] (null: None). A button that had [code] moves to the old hold button (the
 * choice's line says so); turning it on puts the C buttons on the face buttons; None clears the C buttons that share a
 * key with another button.
 */
private fun withHold(setup: PlayerSetup, code: Int?, face: AutoMap.FaceCodes?): PlayerSetup {
    var s = setup
    val old = s.cHold
    if (code == old?.code) return s
    if (code != null) {
        for (b in N64Button.entries) if (b !in N64Button.C && (s.buttons[b] as? PadInput.Key)?.code == code) s = s.with(b, old)
        if (old == null) s = s.copy(buttons = s.buttons + AutoMap.faceC(face ?: AutoMap.FaceCodes.POSITION))
    } else {
        val others = s.buttons.filterKeys { it !in N64Button.C }.values.toSet()
        for (b in N64Button.C) if (s.buttons[b] in others) s = s.with(b, null)
    }
    return s.copy(cHold = code?.let { PadInput.Key(it) })
}

internal fun pakValue(words: Words, p: Pak, auto: Pak?, setup: PlayerSetup? = null) = when {
    p == Pak.Auto && auto != null -> words.get(R.string.paks_auto_value, words.get(auto.label))
    // "Transfer Pak · Pokémon Gold (USA)" on the page (paks mockup screen 4a).
    p == Pak.Transfer && setup != null -> words.get(R.string.paks_transfer_value, setup.gbGame?.let { GameBoyFiles.title(it.name) } ?: words.get(R.string.paks_no_game))
    else -> words.get(p.label)
}

/**
 * Whether Rumble strength can do anything for [setup]'s motor: Android sets the strength only on motors with amplitude
 * control; the others shake at full (the row says "Full only").
 */
private fun rumbleStrengthWorks(context: android.content.Context, dev: android.view.InputDevice?, setup: PlayerSetup, players: List<PlayerSetup>): Boolean {
    val others = PadDevices.pads().filter { d -> players.any { it.device != setup.device && PadDevices.matches(it.device, d) } }.map { it.id }.toSet()
    val to = RumbleTo.pick(setup.rumbleOn, setup.device, emptyList(), listOfNotNull(dev?.id), false, RumbleTo.devs(context), others)
    return RumbleTo.motors(context, to)?.hasStrength ?: true
}

/** A Controller-Pak-only game's greyed Rumble Pak (PakDb.resolve). */
internal val NO_RUMBLE = R.string.paks_no_rumble

internal fun pakDetail(words: Words, p: Pak) = words.get(when (p) {
    Pak.Auto -> R.string.paks_detail_auto
    Pak.Controller -> R.string.paks_detail_controller
    Pak.Rumble -> R.string.paks_detail_rumble
    Pak.Transfer -> R.string.paks_detail_transfer
    Pak.None -> R.string.paks_detail_none
})

private fun clearRow(editor: ControlsEditor, p: Int, row: String) {
    val s = editor.shown.players[p]
    if (s.device == DeviceChoice.None) return
    when (row) {
        DPAD -> editor.set(p, N64Button.DPAD.fold(s) { a, b -> a.with(b, null) })
        CGROUP -> editor.set(p, N64Button.C.fold(s) { a, b -> a.with(b, null) }.copy(cHold = null))
        "CHold" -> editor.set(p, withHold(s, null, null))
        else -> N64Button.entries.firstOrNull { it.name == row }?.let { editor.set(p, s.with(it, null)) }
    }
}

private fun resetRow(editor: ControlsEditor, p: Int, row: String) {
    if (editor.shown.players[p].device == DeviceChoice.None) return
    when (row) {
        DPAD -> editor.resetGroup(p, N64Button.DPAD)
        CGROUP -> editor.resetGroup(p, N64Button.C)
        "Controller" -> {}
        else -> if (!row.startsWith("chip")) editor.resetRow(p, row)
    }
}

/** The rows X can clear (an input or a group of them); the rest X only resets. */
private val CLEARABLE_ROWS: Set<String> = N64Button.entries.map { it.name }.toSet() + setOf(DPAD, CGROUP, "CHold")

/** Whether a row X can clear already has its default (Auto map's on All games, All games' on a game). */
private fun rowAtDefault(editor: ControlsEditor, p: Int, row: String): Boolean = when (row) {
    DPAD -> editor.groupAtBase(p, N64Button.DPAD)
    CGROUP -> editor.groupAtBase(p, N64Button.C)
    else -> editor.rowAtBase(p, row)
}

/** Y Search settings after the first hint, where Controls has a search to open (not the hints that have B alone first). */
internal fun withControlsSearch(words: Words, hints: List<Hint>, searchable: Boolean): List<Hint> {
    if (!searchable || hints.any { it.key == "Y" }) return hints
    val at = if (hints.firstOrNull()?.key == "B") 0 else 1
    return hints.take(at) + Hint("Y", words.get(R.string.hint_search_settings)) + hints.drop(at)
}

private fun HotkeyPage.visibleActions() = if (com.joeysretro.joey64.video.Hdr.active != null) actions
    else actions.filterNot { it == HotkeyAction.HdrToggle }

private fun hotkeyAtDefault(editor: ControlsEditor, row: String): Boolean = hotkeyReset(editor, row)?.let { it == editor.hotkeys } ?: true

private fun clearHotkey(editor: ControlsEditor, row: String) {
    val a = HotkeyAction.entries.firstOrNull { "hk" + it.name == row } ?: return
    editor.setHotkeys(editor.hotkeys.withKey(a, null))
}

private fun resetHotkey(editor: ControlsEditor, row: String) {
    hotkeyReset(editor, row)?.let { editor.setHotkeys(it) }
}

/** The hotkeys with [row] put back on its default, or null for a row that has none. */
private fun hotkeyReset(editor: ControlsEditor, row: String): Hotkeys? {
    if (row == "hkButton") return editor.hotkeys.withButton(KeyEvent.KEYCODE_BUTTON_SELECT)
    val a = HotkeyAction.entries.firstOrNull { "hk" + it.name == row } ?: return null
    val d = Hotkeys()
    // The default button and on-its-own; a hotkey that had that press goes to Not set.
    var h = editor.hotkeys.copy(alone = if (a.aloneByDefault) editor.hotkeys.alone + a else editor.hotkeys.alone - a).withKey(a, a.default)
    // Fast-forward and Quit game: the popup's other settings go back to theirs too.
    if (a == HotkeyAction.FastForward) h = h.copy(ffMode = d.ffMode, ffSpeed = d.ffSpeed)
    if (a == HotkeyAction.Quit) h = h.copy(quitTo = d.quitTo)
    return h
}

// ---- Hotkeys (mockups 6 and 7) ----

/**
 * A button in a hotkey's name: the D-pad's directions short ("Select + Right"), the rest as the Controls page names them.
 * [xbox]: the face buttons by their Xbox letters, as the player page names a built-in pad in its Xbox position (issue #17);
 * by default the device's own pad's position, read when called (release audit 0.2.13, M1: Hotkeys said Nintendo letters).
 */
fun hotkeyKey(words: Words, code: Int, xbox: Boolean = builtInXbox()) = when (code) {
    KeyEvent.KEYCODE_DPAD_UP -> words.get(R.string.controls_dir_up); KeyEvent.KEYCODE_DPAD_DOWN -> words.get(R.string.controls_dir_down)
    KeyEvent.KEYCODE_DPAD_LEFT -> words.get(R.string.controls_dir_left); KeyEvent.KEYCODE_DPAD_RIGHT -> words.get(R.string.controls_dir_right)
    else -> InputNames.key(words, code, null, xbox)
}

/** The device's built-in pad is in its Xbox position (the toggle is cached 500 ms, so this is cheap to call often). */
fun builtInXbox(): Boolean = com.joeysretro.joey64.Controllers.xboxLetters(PadDevices.builtIn())

/** The same for the controller whose hotkeys the page shows; one that isn't connected has none. */
private fun hotkeysXbox(editor: ControlsEditor): Boolean = if (editor.hotkeysOf == ControlsStore.BUILT_IN) builtInXbox()
    else com.joeysretro.joey64.Controllers.xboxLetters(PadDevices.pads().firstOrNull { PadDevices.hotkeysId(it) == editor.hotkeysOf })

/** Player 1, when the hotkeys shown are for the controller they play on: a hotkey on its own takes their button. */
private fun hotkeysPlayer1(editor: ControlsEditor): PlayerSetup? = editor.shown.players[0].takeIf {
    ControlsStore.idOf(it.device) == editor.hotkeysOf || (it.device == DeviceChoice.BuiltIn && PadDevices.builtIn() == null) }

/**
 * Controls › New controllers (newpad3 mockup 2026-11-17, screens 1-2): what happens when a controller connects, the same
 * for every game and player, one list with the panel. The new controller card has the same two rows at its foot.
 */
@Composable
private fun ConnectingPage(words: Words, store: ControlsStore, focused: String, hints: List<Hint>, onHints: (List<Hint>) -> Unit, version: Int,
                           onFocused: (String) -> Unit) {
    var c by remember(version) { mutableStateOf(store.connecting()) }
    fun set(n: com.joeysretro.joey64.controls.ConnectSettings) { c = n; store.saveConnecting(n) }
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    var picker by remember { mutableStateOf<String?>(null) }
    val info = when (focused) {
        "cnAsk" -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.connecting_row_ask), words.get(com.joeysretro.joey64.controls.ConnectSettings.ASK_HELP),
            com.joeysretro.joey64.controls.AskWhen.entries.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), words.get(it.detail), it == c.ask) }) { i ->
            set(c.copy(ask = com.joeysretro.joey64.controls.AskWhen.entries[i])) }
        "cnBuiltIn" -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.connecting_row_builtin), words.get(com.joeysretro.joey64.controls.ConnectSettings.BUILT_IN_HELP),
            com.joeysretro.joey64.controls.BuiltInTaken.entries.map { com.joeysretro.joey64.launcher.components.PanelChoice(words.get(it.label), words.get(it.detail), it == c.builtIn) }) { i ->
            set(c.copy(builtIn = com.joeysretro.joey64.controls.BuiltInTaken.entries[i])) }
        else -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.controls_tab_connecting), words.get(com.joeysretro.joey64.controls.ConnectSettings.TAB_HELP))
    }
    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, Modifier.fillMaxSize()) {
        SectionLabel(stringResource(R.string.connecting_section_controllers))
        JoeyRow(stringResource(R.string.connecting_row_ask), Modifier.initialFocus(), value = stringResource(c.ask.label) + "  ›", sideways = true,
            choices = true, onFocused = { if (it) onFocused("cnAsk") }) { if (!panel.enter()) picker = "cnAsk" }
        JoeyRow(stringResource(R.string.connecting_row_builtin), value = stringResource(c.builtIn.label) + "  ›", sideways = true,
            choices = true, onFocused = { if (it) onFocused("cnBuiltIn") }) { if (!panel.enter()) picker = "cnBuiltIn" }
    }
    // A narrow screen has no panel (ListPanel.enter is false): the row's choices open as a popup, as on every other tab
    // (2026-12-07, a 475 x 751 dp sweep: A on these rows did nothing there).
    picker?.let { k ->
        val ask = k == "cnAsk"
        val (title, choices) = if (ask) words.get(R.string.connecting_row_ask) to com.joeysretro.joey64.controls.AskWhen.entries.map {
                Choice(words.get(it.label), words.get(it.detail), it == c.ask) }
            else words.get(R.string.connecting_row_builtin) to com.joeysretro.joey64.controls.BuiltInTaken.entries.map {
                Choice(words.get(it.label), words.get(it.detail), it == c.builtIn) }
        ChoicePopup(title, null, choices, onDismiss = { picker = null }) { i ->
            if (ask) set(c.copy(ask = com.joeysretro.joey64.controls.AskWhen.entries[i]))
            else set(c.copy(builtIn = com.joeysretro.joey64.controls.BuiltInTaken.entries[i]))
            picker = null
        }
    }
}

@Composable
private fun HotkeysPage(editor: ControlsEditor, version: Int, pads: List<android.view.InputDevice>, focused: String, hints: List<Hint>, onHints: (List<Hint>) -> Unit,
                        page: HotkeyPage?, onPage: (HotkeyPage) -> Unit, onFocused: (String) -> Unit, onOpen: (Popup) -> Unit, onChange: (Target) -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    @Suppress("UNUSED_EXPRESSION") version
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    // Fast-forward and Quit game open their own popups (their button and how they work); every other row opens HotkeyPopup.
    val popupRows = mapOf(HotkeyAction.FastForward to Popup.FastForward(), HotkeyAction.FastForwardHold to Popup.Hotkey(HotkeyAction.FastForwardHold), HotkeyAction.SlowMotion to Popup.SlowMotion(),
        HotkeyAction.Rewind to Popup.Rewind(), HotkeyAction.Quit to Popup.QuitGame())
    @Composable
    fun row(a: HotkeyAction) = JoeyRow(stringResource(a.label), Modifier.initialFocus(focused == "hk" + a.name), value = hotkeyValue(words, h, a, x) + if (a in popupRows) "  ›" else "", sideways = true, isNew = a == HotkeyAction.FastForwardHold,
        onFocused = { if (it) onFocused("hk" + a.name) }) {
        onOpen(popupRows[a] ?: Popup.Hotkey(a))
    }
    Column(Modifier.fillMaxSize()) {
    // One list with the panel beside it (2026-11-11, Hotkeys included).
    val hkPanel = remember(page) { com.joeysretro.joey64.launcher.components.ListPanelState() }
    val hkOf = remember(version, pads) { hotkeysForList(editor, pads).map { it.first } }
    val hkInfo = HotkeyPage.ofKey(focused)?.let { p -> com.joeysretro.joey64.launcher.components.PanelInfo(words.get(p.label), words.get(p.help),
            lines = p.visibleActions().map { words.get(it.label) to hotkeyValue(words, h, it, x) }) }
        ?: if (focused == "hkFor") com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.hotkeys_for), words.get(R.string.hotkeys_for_help),
            bottom = {
                Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)) {
                    for (d in hkOf) Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(deviceName(words, d), Modifier.weight(1f), style = JoeyTheme.type.note, color = c.text)
                        Text(hotkeyKey(words, editor.hotkeysFor(d).button, xboxFor(d, pads)), Modifier.padding(start = 12.dp), style = JoeyTheme.type.note,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, color = c.value)
                    }
                    Text(words.get(R.string.hotkeys_for_speeds), Modifier.padding(top = 10.dp), style = JoeyTheme.type.note, color = c.textDim)
                }
            })
        else if (focused == "hkButton") com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.hotkeys_button_title),
            words.get(R.string.hotkeys_button_help),
            lines = listOf(words.get(R.string.hotkeys_line_now) to hotkeyKey(words, h.button, x)))
        else HotkeyAction.entries.firstOrNull { "hk" + it.name == focused }?.let { a ->
            val mode = words.get(R.string.hotkeys_mode); val speed = words.get(R.string.hotkeys_speed)
            com.joeysretro.joey64.launcher.components.PanelInfo(words.get(a.label), (hotkeyDescription(a) ?: hotkeyPopupLine(a))?.let { words.get(it) } ?: "",
                lines = listOf(words.get(R.string.hotkeys_line_button) to hotkeyValue(words, h, a, x)) + when (a) {
                // D6 (2026-11-11): the panel shows each speed hotkey's mode and speed too.
                HotkeyAction.FastForward -> listOf(mode to words.get(h.ffMode.label), speed to Hotkeys.ffSpeedLabel(words, h.ffSpeed))
                HotkeyAction.FastForwardHold -> listOf(speed to Hotkeys.ffSpeedLabel(words, h.ffSpeed))
                HotkeyAction.SlowMotion -> listOf(mode to words.get(h.slowMode.label), speed to "${h.slowSpeed}%")
                HotkeyAction.Rewind -> listOf(words.get(R.string.hotkeys_action_rewind) to words.get(if (h.rewindOn) R.string.common_on else R.string.common_off),
                    words.get(R.string.hotkeys_how_far_back) to Hotkeys.rewindSecondsLabel(words, h.rewindSeconds))
                else -> emptyList()
            })
        } ?: com.joeysretro.joey64.launcher.components.PanelInfo(words.get(R.string.controls_tab_hotkeys), "")
    androidx.compose.runtime.key(page) {
    com.joeysretro.joey64.launcher.components.ListPanel(hkPanel, hkInfo, hints, onHints, Modifier.weight(1f)) {
        if (page != null) { for (a in page.visibleActions()) row(a) } else {
            JoeyRow(stringResource(R.string.hotkeys_for), Modifier.initialFocus(focused == "hkFor"), value = deviceName(words, hkOf.firstOrNull { ControlsStore.idOf(it) == editor.hotkeysOf } ?: DeviceChoice.BuiltIn) + "  ›", sideways = true,
                onFocused = { if (it) onFocused("hkFor") }) { onOpen(Popup.HotkeysFor) }
            JoeyRow(stringResource(R.string.hotkeys_button_title), value = hotkeyKey(words, h.button, x) + "  ›", sideways = true,
                onFocused = { if (it) onFocused("hkButton") }) { onChange(Target.HotkeyButton) }
            SectionLabel(stringResource(R.string.hotkeys_section_everyday))
            for (a in HotkeyPage.EVERYDAY) row(a)
            SectionLabel(stringResource(R.string.settings_section_more))
            for (p in HotkeyPage.entries) JoeyRow(stringResource(p.label), Modifier.initialFocus(focused == p.key), value = "›", sideways = true,
                onFocused = { if (it) onFocused(p.key) }) { onPage(p) }
        }
    }
    }
    }
}

internal fun controlsTabName(words: Words, tab: Int) = when (tab) {
    ControlsPlace.TOUCH -> words.get(R.string.controls_tab_touch)
    ControlsPlace.HOTKEYS -> words.get(R.string.controls_tab_hotkeys)
    ControlsPlace.CONNECTING -> words.get(R.string.controls_tab_connecting)
    else -> words.get(R.string.controls_player_n, tab + 1)
}

/** What a tab is for, in one line. */
private fun tabLine(words: Words, tab: Int) = when (tab) {
    ControlsPlace.TOUCH -> words.get(R.string.controls_tab_touch_help)
    ControlsPlace.HOTKEYS -> words.get(R.string.controls_tab_hotkeys_help)
    ControlsPlace.CONNECTING -> words.get(com.joeysretro.joey64.controls.ConnectSettings.TAB_HELP)
    else -> words.get(R.string.controls_tab_player_help, tab + 1)
}

/** A hotkey's value on the page and in its popup: "Select + R1", just "Back" on its own, or Not set. */
internal fun hotkeyValue(words: Words, h: Hotkeys, a: HotkeyAction, x: Boolean = builtInXbox()): String {
    val k = h.keys[a] ?: return InputNames.notSet(words)
    return if (h.isAlone(a)) hotkeyKey(words, k, x) else hotkeyKey(words, h.button, x) + " + " + hotkeyKey(words, k, x)
}

/** The page's line for a focused hotkey (hotkeys mockup 2026-11-07 for Volume up and Upscale up). */
private fun hotkeyDescription(a: HotkeyAction): Int? = when (a) {
    HotkeyAction.FastForward -> R.string.hotkeys_desc_fast_forward
    HotkeyAction.FastForwardHold -> R.string.hotkeys_desc_fast_forward_hold
    HotkeyAction.Quit -> R.string.hotkeys_desc_quit
    HotkeyAction.SlowMotion -> R.string.hotkeys_desc_slow_motion
    HotkeyAction.Rewind -> R.string.hotkeys_desc_rewind
    HotkeyAction.Stats -> R.string.hotkeys_desc_stats
    HotkeyAction.VolumeUp -> R.string.hotkeys_desc_volume_up
    HotkeyAction.VolumeDown -> R.string.hotkeys_desc_volume_down
    HotkeyAction.Mute -> R.string.hotkeys_desc_mute
    HotkeyAction.UpscaleUp -> R.string.hotkeys_desc_upscale_up
    HotkeyAction.UpscaleDown -> R.string.hotkeys_desc_upscale_down
    HotkeyAction.Pause -> R.string.hotkeys_desc_pause
    HotkeyAction.FrameAdvance -> R.string.hotkeys_desc_frame_advance
    HotkeyAction.Achievements -> R.string.hotkeys_desc_achievements
    HotkeyAction.UndoLoad -> R.string.hotkeys_desc_undo_load
    HotkeyAction.UndoSave -> R.string.hotkeys_desc_undo_save
    HotkeyAction.Turbo -> R.string.hotkeys_desc_turbo
    HotkeyAction.DPadSwap -> R.string.hotkeys_desc_d_pad_swap
    HotkeyAction.NextShader -> R.string.hotkeys_desc_next_shader
    HotkeyAction.ShaderToggle -> R.string.hotkeys_desc_shader_toggle
    HotkeyAction.HdrToggle -> R.string.hotkeys_desc_hdr_toggle
    HotkeyAction.TexPackToggle -> R.string.hotkeys_desc_texpack_toggle
    else -> null
}

/** The popup's line under its title: what the hotkey does. */
private fun hotkeyPopupLine(a: HotkeyAction): Int? = when (a) {
    HotkeyAction.Save -> R.string.hotkeys_line_save
    HotkeyAction.Load -> R.string.hotkeys_line_load
    HotkeyAction.NextSlot -> R.string.hotkeys_line_next_slot
    HotkeyAction.PrevSlot -> R.string.hotkeys_line_prev_slot
    HotkeyAction.VolumeUp -> R.string.hotkeys_line_volume_up
    HotkeyAction.VolumeDown -> R.string.hotkeys_line_volume_down
    HotkeyAction.Mute -> R.string.hotkeys_line_mute
    HotkeyAction.UpscaleUp -> R.string.hotkeys_line_upscale_up
    HotkeyAction.UpscaleDown -> R.string.hotkeys_line_upscale_down
    HotkeyAction.PauseMenu -> R.string.hotkeys_line_pause_menu
    HotkeyAction.Pause -> R.string.hotkeys_line_pause
    HotkeyAction.FrameAdvance -> R.string.hotkeys_line_frame_advance
    HotkeyAction.Screenshot -> R.string.hotkeys_line_screenshot
    HotkeyAction.Stats -> R.string.hotkeys_line_stats
    HotkeyAction.Achievements -> R.string.hotkeys_line_achievements
    HotkeyAction.GameShark -> R.string.hotkeys_line_game_shark
    HotkeyAction.Reset -> R.string.hotkeys_line_reset
    HotkeyAction.UndoLoad -> R.string.hotkeys_line_undo_load
    HotkeyAction.UndoSave -> R.string.hotkeys_line_undo_save
    HotkeyAction.Turbo -> R.string.hotkeys_line_turbo
    HotkeyAction.DPadSwap -> R.string.hotkeys_line_d_pad_swap
    HotkeyAction.NextShader -> R.string.hotkeys_line_next_shader
    HotkeyAction.ShaderToggle -> R.string.hotkeys_line_shader_toggle
    HotkeyAction.HdrToggle -> R.string.hotkeys_line_hdr_toggle
    HotkeyAction.TexPackToggle -> R.string.hotkeys_desc_texpack_toggle
    HotkeyAction.FastForward, HotkeyAction.FastForwardHold, HotkeyAction.SlowMotion, HotkeyAction.Rewind, HotkeyAction.Quit -> null
}

/** "Needs the hotkey button" (hotkeys mockup 2026-11-07): A turns it On or Off. */
@Composable
private fun NeedsHotkeyRow(x: Boolean, h: Hotkeys, a: HotkeyAction, start: Boolean, onRow: () -> Unit, onSet: (Hotkeys) -> Unit) {
    val alone = h.isAlone(a)
    val words = rememberWords()
    JoeyRow(stringResource(R.string.hotkeys_needs_button), Modifier.initialFocus(start), value = stringResource(if (alone) R.string.common_off else R.string.common_on),
        detail = if (alone) stringResource(R.string.hotkeys_needs_off_detail) else stringResource(R.string.hotkeys_needs_on_detail, hotkeyKey(words, h.button, x)),
        onFocused = { if (it) onRow() }) { onSet(h.withAlone(a, !alone)) }
}

/** On its own on one of Player 1's N64 buttons: the game doesn't get that button while the hotkey has it. */
@Composable
private fun TakenFromPlayer1(x: Boolean, h: Hotkeys, a: HotkeyAction, player1: PlayerSetup?) {
    val k = h.keys[a] ?: return
    if (!h.isAlone(a) || player1 == null) return
    val b = N64Button.entries.firstOrNull { b -> player1.inputs(b).any { (it as? PadInput.Key)?.code == k } }
    val words = rememberWords()
    val name = when {
        player1.stick.usesTriggers && PadInput.Key(k) in PadInput.TRIGGERS -> words.get(R.string.hotkeys_the_stick)
        b == null -> if (player1.stick.usesDPad && k in DPAD_KEYS) words.get(R.string.hotkeys_the_stick) else return
        else -> buttonName(words, b)
    }
    PopupWarnNote(words.get(R.string.hotkeys_taken_warn, hotkeyKey(words, k, x), name, words.get(a.label)))
}

/** Hotkeys mockup (2026-11-07): a hotkey's Button and whether it needs the hotkey button. */
@Composable
private fun HotkeyPopup(a: HotkeyAction, editor: ControlsEditor, version: Int, startRow: String, onDismiss: () -> Unit,
                        player1: PlayerSetup?, onButton: () -> Unit, onSet: (Hotkeys) -> Unit) {
    @Suppress("UNUSED_EXPRESSION") version
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    val words = rememberWords()
    var row by remember { mutableStateOf(startRow) }
    val line = hotkeyPopupLine(a) // Hold to fast-forward has none: its Button's own line and X Clear, as Fast-forward's box
    JoeyDialog(onDismiss = onDismiss, width = 420.dp, hints = buttonHints(words, if (line == null) row else ""),
        onPadButton = { code -> if (line == null && code == KeyEvent.KEYCODE_BUTTON_X && row == "button") onSet(h.withKey(a, null)) }) {
        Column {
            if (line == null) PopupTitle(stringResource(a.label)) else PopupTitle(stringResource(a.label), stringResource(line))
            JoeyRow(stringResource(R.string.hotkeys_line_button), Modifier.initialFocus(startRow == "button"), value = (h.keys[a]?.let { hotkeyKey(words, it, x) } ?: InputNames.notSet(words)) + "  ›",
                onFocused = { if (it) row = "button" }, onClick = onButton)
            NeedsHotkeyRow(x, h, a, startRow == "alone", { row = "alone" }, onSet)
            TakenFromPlayer1(x, h, a, player1)
            if (line == null && row == "button") {
                Spacer(Modifier.height(6.dp))
                val k = h.keys[a]
                DescriptionLine(stringResource(R.string.hotkeys_line_button),
                    if (k != null && h.isAlone(a)) stringResource(R.string.hotkeys_button_press_alone, hotkeyKey(words, k, x)) else buttonLine(words, h, a, x))
            }
        }
    }
}

/** Fast-forward popup (2026-11-07): Button (set like the other hotkeys), Mode, Speed (Left / Right). */
@Composable
private fun FastForwardPopup(editor: ControlsEditor, version: Int, startRow: String, onDismiss: () -> Unit, player1: PlayerSetup?,
                             onButton: () -> Unit, onMode: () -> Unit, onSet: (Hotkeys) -> Unit) {
    @Suppress("UNUSED_EXPRESSION") version
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    var row by remember { mutableStateOf(startRow) }
    var speeds by remember { mutableStateOf(false) }
    val button = h.keys[HotkeyAction.FastForward]
    val words = rememberWords()
    val buttonName = hotkeyValue(words, h, HotkeyAction.FastForward, x)
    JoeyDialog(onDismiss = onDismiss, width = 400.dp,
        hints = when (row) {
            "speed" -> listOf(Hint("A", words.get(R.string.hint_change)), Hint("B", words.get(R.string.hint_close)))
            else -> buttonHints(words, row)
        },
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X && row == "button") onSet(h.withKey(HotkeyAction.FastForward, null)) }) {
        Column {
            PopupTitle(stringResource(R.string.hotkeys_action_fast_forward))
            JoeyRow(stringResource(R.string.hotkeys_line_button), Modifier.initialFocus(startRow == "button"), value = buttonName, onFocused = { if (it) row = "button" }, onClick = onButton)
            NeedsHotkeyRow(x, h, HotkeyAction.FastForward, startRow == "alone", { row = "alone" }, onSet)
            JoeyRow(stringResource(R.string.hotkeys_mode), Modifier.initialFocus(startRow == "mode"), value = stringResource(h.ffMode.label) + "  ›", experimental = h.ffMode.experimental,
                onFocused = { if (it) row = "mode" }, onClick = onMode)
            JoeyRow(stringResource(R.string.hotkeys_speed), Modifier.initialFocus(startRow == "speed"), value = Hotkeys.ffSpeedLabel(words, h.ffSpeed) + "  ›",
                onFocused = { if (it) row = "speed" }) { speeds = true }
            if (h.ffMode == FastForwardMode.Adaptive && button != null && !Hotkeys.hasPressure(button))
                PopupInfoNote(stringResource(R.string.hotkeys_ff_no_pressure, hotkeyKey(words, button, x)))
            if (row == "alone") TakenFromPlayer1(x, h, HotkeyAction.FastForward, player1)
            Spacer(Modifier.height(6.dp))
            when (row) {
                "speed" -> DescriptionLine(stringResource(R.string.hotkeys_speed), stringResource(if (h.ffSpeed == Hotkeys.FF_NO_LIMIT) R.string.hotkeys_ff_no_limit_desc else R.string.hotkeys_ff_speed_desc))
                "mode" -> DescriptionLine(stringResource(R.string.hotkeys_mode), stringResource(R.string.hotkeys_ff_mode_desc))
                "alone" -> {}
                else -> DescriptionLine(stringResource(R.string.hotkeys_line_button), buttonLine(words, h, HotkeyAction.FastForward, x))
            }
        }
        if (speeds) FfSpeedPopup(stringResource(R.string.hotkeys_speed), h.ffSpeed, { speeds = false }) { onSet(h.copy(ffSpeed = it)); speeds = false }
    }
}

/** Fast-forward's speeds as choices, the last one Exact, any number in between. */
internal fun ffSpeedChoices(words: Words, now: Int): List<com.joeysretro.joey64.launcher.components.PanelChoice> {
    val own = now !in Hotkeys.FF_SPEEDS
    return Hotkeys.FF_SPEEDS.map { com.joeysretro.joey64.launcher.components.PanelChoice(Hotkeys.ffSpeedLabel(words, it), on = it == now) } +
        com.joeysretro.joey64.launcher.components.PanelChoice(words.get(R.string.crop_exact), on = own, value = if (own) Hotkeys.ffSpeedLabel(words, now) + "  ›" else "›")
}

/** Types the exact fast-forward speed. */
@Composable
internal fun FfSpeedPad(title: String, now: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) =
    com.joeysretro.joey64.launcher.components.NumberPad(title, if (now == Hotkeys.FF_NO_LIMIT) Hotkeys.FF_RANGE.last else now, Hotkeys.FF_RANGE, 0, "%", onDismiss, onPick)

@Composable
internal fun FfSpeedPopup(title: String, now: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val words = rememberWords()
    var typing by remember { mutableStateOf(false) }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 400.dp) {
        Column {
            PopupTitle(title)
            PopupRows { ffSpeedChoices(words, now).forEachIndexed { i, ch ->
                JoeyRow(ch.label, Modifier.initialFocus(ch.on), value = ch.value, set = ch.on) { Hotkeys.FF_SPEEDS.getOrNull(i)?.let(onPick) ?: run { typing = true } }
            } }
        }
        if (typing) FfSpeedPad(title, now, { typing = false }) { typing = false; onPick(it) }
    }
}

/** The Button row of the Slow motion and Rewind popups: X clears it, as Fast-forward's. */
private fun buttonHints(words: Words, row: String, extra: List<Hint> = emptyList()) = when (row) {
    "button" -> listOf(Hint("A", words.get(R.string.hint_change)), Hint("X", words.get(R.string.hint_clear)), Hint("B", words.get(R.string.hint_close)))
    else -> extra.ifEmpty { listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))) }
}

/** A hotkey popup's Button line: on its own, or held with the hotkey button. */
private fun buttonLine(words: Words, h: Hotkeys, a: HotkeyAction, x: Boolean) =
    if (h.isAlone(a)) words.get(R.string.hotkeys_button_alone_desc) else words.get(R.string.hotkeys_button_held_desc, hotkeyKey(words, h.button, x))

/** Slow motion popup (2026-11-08): Button, Needs the hotkey button, Mode (Toggle or Hold), Speed 20-90%. */
@Composable
private fun SlowMotionPopup(editor: ControlsEditor, version: Int, startRow: String, onDismiss: () -> Unit, player1: PlayerSetup?,
                            onButton: () -> Unit, onMode: () -> Unit, onSet: (Hotkeys) -> Unit) {
    @Suppress("UNUSED_EXPRESSION") version
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    var row by remember { mutableStateOf(startRow) }
    val a = HotkeyAction.SlowMotion
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, width = 400.dp,
        hints = buttonHints(words, row, if (row == "speed") listOf(Hint("◀▶", words.get(R.string.hint_change)), Hint("B", words.get(R.string.hint_close))) else emptyList()),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X && row == "button") onSet(h.withKey(a, null)) }) {
        Column {
            PopupTitle(stringResource(R.string.hotkeys_action_slow_motion), stringResource(R.string.hotkeys_slow_sub))
            JoeyRow(stringResource(R.string.hotkeys_line_button), Modifier.initialFocus(startRow == "button"), value = hotkeyValue(words, h, a, x) + "  ›", onFocused = { if (it) row = "button" }, onClick = onButton)
            NeedsHotkeyRow(x, h, a, startRow == "alone", { row = "alone" }, onSet)
            JoeyRow(stringResource(R.string.hotkeys_mode), Modifier.initialFocus(startRow == "mode"), value = stringResource(h.slowMode.label) + "  ›", onFocused = { if (it) row = "mode" }, onClick = onMode)
            NumberRow(stringResource(R.string.hotkeys_speed), h.slowSpeed, Hotkeys.SLOW_RANGE, "${h.slowSpeed}%", Modifier.initialFocus(startRow == "speed"),
                onFocused = { if (it) row = "speed" }) { onSet(h.copy(slowSpeed = it)) }
            if (row == "alone") TakenFromPlayer1(x, h, a, player1)
            Spacer(Modifier.height(6.dp))
            when (row) {
                "speed" -> DescriptionLine(stringResource(R.string.hotkeys_speed),
                    stringResource(if (h.slowSpeed == 50) R.string.hotkeys_slow_speed_half else R.string.hotkeys_slow_speed_desc, h.slowSpeed))
                "mode" -> DescriptionLine(stringResource(R.string.hotkeys_mode), stringResource(R.string.hotkeys_slow_mode_desc))
                "alone" -> {}
                else -> DescriptionLine(stringResource(R.string.hotkeys_line_button), buttonLine(words, h, a, x))
            }
        }
    }
}

/** Rewind popup (2026-11-08): Button, Needs the hotkey button, Rewind (records while playing), How far back, Steps, and what it costs. */
@Composable
private fun RewindPopup(editor: ControlsEditor, version: Int, startRow: String, onDismiss: () -> Unit, player1: PlayerSetup?,
                        onButton: () -> Unit, onBack: () -> Unit, onSteps: () -> Unit, onSet: (Hotkeys) -> Unit) {
    @Suppress("UNUSED_EXPRESSION") version
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    var row by remember { mutableStateOf(startRow) }
    val a = HotkeyAction.Rewind
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, width = 420.dp, hints = buttonHints(words, row),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X && row == "button") onSet(h.withKey(a, null)) }) {
        Column {
            PopupTitle(stringResource(R.string.hotkeys_action_rewind), stringResource(R.string.hotkeys_rewind_sub))
            JoeyRow(stringResource(R.string.hotkeys_line_button), Modifier.initialFocus(startRow == "button"), value = hotkeyValue(words, h, a, x) + "  ›", onFocused = { if (it) row = "button" }, onClick = onButton)
            NeedsHotkeyRow(x, h, a, startRow == "alone", { row = "alone" }, onSet)
            JoeyRow(stringResource(R.string.hotkeys_action_rewind), Modifier.initialFocus(startRow == "on"), value = stringResource(if (h.rewindOn) R.string.common_on else R.string.common_off),
                detail = stringResource(if (h.rewindOn) R.string.hotkeys_rewind_on_detail else R.string.hotkeys_rewind_off_detail),
                onFocused = { if (it) row = "on" }) { onSet(h.copy(rewindOn = !h.rewindOn)) }
            JoeyRow(stringResource(R.string.hotkeys_how_far_back), Modifier.initialFocus(startRow == "back"), value = Hotkeys.rewindSecondsLabel(words, h.rewindSeconds) + "  ›",
                onFocused = { if (it) row = "back" }, onClick = onBack)
            JoeyRow(stringResource(R.string.hotkeys_steps), Modifier.initialFocus(startRow == "steps"), value = Hotkeys.rewindEveryLabel(words, h.rewindEvery) + "  ›",
                onFocused = { if (it) row = "steps" }, onClick = onSteps)
            PopupInfoNote(stringResource(R.string.hotkeys_rewind_note, Hotkeys.rewindMb(h.rewindSeconds, h.rewindEvery), Hotkeys.rewindSecondsLabel(words, h.rewindSeconds),
                Hotkeys.rewindEveryLabel(words, h.rewindEvery).lowercase()))
            if (row == "alone") TakenFromPlayer1(x, h, a, player1)
            Spacer(Modifier.height(6.dp))
            when (row) {
                "on" -> DescriptionLine(stringResource(R.string.hotkeys_action_rewind), stringResource(R.string.hotkeys_rewind_on_desc))
                "back" -> DescriptionLine(stringResource(R.string.hotkeys_how_far_back), stringResource(R.string.hotkeys_rewind_back_desc))
                "steps" -> DescriptionLine(stringResource(R.string.hotkeys_steps), stringResource(R.string.hotkeys_rewind_steps_desc))
                "alone" -> {}
                else -> DescriptionLine(stringResource(R.string.hotkeys_line_button), buttonLine(words, h, a, x))
            }
        }
    }
}

/** Quit game popup (2026-11-07): Button, and Quit to (the library, or out of Joey64). */
@Composable
private fun QuitGamePopup(editor: ControlsEditor, version: Int, startRow: String, onDismiss: () -> Unit, player1: PlayerSetup?,
                          onButton: () -> Unit, onQuitTo: () -> Unit, onSet: (Hotkeys) -> Unit) {
    @Suppress("UNUSED_EXPRESSION") version
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    var row by remember { mutableStateOf(startRow) }
    val words = rememberWords()
    val buttonName = hotkeyValue(words, h, HotkeyAction.Quit, x)
    JoeyDialog(onDismiss = onDismiss, width = 400.dp,
        hints = buttonHints(words, row),
        onPadButton = { code -> if (code == KeyEvent.KEYCODE_BUTTON_X && row == "button") onSet(h.withKey(HotkeyAction.Quit, null)) }) {
        Column {
            PopupTitle(stringResource(R.string.hotkeys_action_quit))
            JoeyRow(stringResource(R.string.hotkeys_line_button), Modifier.initialFocus(startRow == "button"), value = buttonName, onFocused = { if (it) row = "button" }, onClick = onButton)
            NeedsHotkeyRow(x, h, HotkeyAction.Quit, startRow == "alone", { row = "alone" }, onSet)
            JoeyRow(stringResource(R.string.hotkeys_quit_to), Modifier.initialFocus(startRow == "to"), value = stringResource(h.quitTo.label) + "  ›", onFocused = { if (it) row = "to" }, onClick = onQuitTo)
            if (row == "alone") TakenFromPlayer1(x, h, HotkeyAction.Quit, player1)
            Spacer(Modifier.height(6.dp))
            when (row) {
                "to" -> DescriptionLine(stringResource(R.string.hotkeys_quit_to), stringResource(R.string.hotkeys_quit_to_desc))
                "alone" -> {}
                else -> DescriptionLine(stringResource(R.string.hotkeys_line_button), if (h.isAlone(HotkeyAction.Quit)) stringResource(R.string.hotkeys_quit_button_alone_desc)
                    else stringResource(R.string.hotkeys_quit_button_held_desc, hotkeyKey(words, h.button, x)))
            }
        }
    }
}

// ---- popups ----

internal data class Choice(val label: String, val detail: String?, val on: Boolean, val value: String? = null, val experimental: Boolean = false,
                            /** False: greyed, A does nothing (Transfer Pak on All games). */ val enabled: Boolean = true,
                            val isNew: Boolean = false, val detailMaxLines: Int = 2)

/**
 * The Stick row's choices. "Left stick and triggers" (triggers mockup 2026-12-22) needs triggers that go down part
 * way: greyed, with the reason, on a pad whose triggers only click ([dev], null when it isn't connected).
 */
private fun stickChoices(words: Words, setup: PlayerSetup, dev: android.view.InputDevice?): List<Choice> = StickSource.entries.map {
    val clicks = it.usesTriggers && com.joeysretro.joey64.controls.TriggerDepth.onlyClicks(dev)
    Choice(words.get(it.label), if (clicks) words.get(R.string.controls_stick_only_click) else it.detail?.let { d -> words.get(d) }, it == setup.stick,
        enabled = !clicks, isNew = it.usesTriggers, detailMaxLines = 4)
}

/** What lost its trigger to the stick ("Z was on L2.") and what to do about it, or null when nothing did. */
private fun takenByStick(words: Words, setup: PlayerSetup): Pair<String, String>? {
    if (!setup.stick.usesTriggers) return null
    val taken = setup.takenByStick()
    val macros = setup.macros.filter { m -> !m.withHotkey && m.key?.let { PadInput.Key(it) in PadInput.TRIGGERS } == true }
    val was = taken.map { (b, k) -> (b?.let { buttonName(words, it) } ?: words.get(R.string.controls_row_c_hold)) to k.code } + macros.map { it.name to it.key!! }
    if (was.isEmpty()) return null
    val inButtons = macros.isEmpty() && taken.all { it.first in N64Button.BUTTONS }
    return was.joinToString(" ") { (name, code) -> words.get(R.string.controls_trigger_was, name, InputNames.key(words, code, null)) } to words.get(when {
        was.size > 1 -> R.string.controls_trigger_pick_more
        inButtons -> R.string.controls_trigger_pick_in_buttons
        else -> R.string.controls_trigger_pick
    })
}

/** "These buttons are the 8BitDo Pro 2's own. The built-in controls keep theirs.", the controller's name in gold. */
@Composable
private fun OwnButtonsNote(name: String, builtIn: Boolean) {
    val c = JoeyTheme.colors
    val text = stringResource(R.string.controls_own_buttons, name) + if (builtIn) stringResource(R.string.controls_own_buttons_built_in) else ""
    Box(Modifier.padding(horizontal = 6.dp).padding(top = 2.dp, bottom = 6.dp).fillMaxWidth()
        .joeyFill(c.chip, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            val at = text.indexOf(name)
            if (at >= 0) addStyle(androidx.compose.ui.text.SpanStyle(color = c.gold, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), at, at + name.length)
        }, style = JoeyTheme.type.note, color = c.text)
    }
}

/** The note over the Stick choices (triggers mockup 2026-12-22, screen 2): the gold part first. */
@Composable
private fun TakenByStickNote(t: Pair<String, String>) {
    val c = JoeyTheme.colors
    Box(Modifier.padding(horizontal = 6.dp).padding(top = 2.dp, bottom = 6.dp).fillMaxWidth()
        .joeyFill(c.chip, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(androidx.compose.ui.text.buildAnnotatedString {
            pushStyle(androidx.compose.ui.text.SpanStyle(color = c.gold, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)); append(t.first); pop()
            append(" " + t.second)
        }, style = JoeyTheme.type.note, color = c.text)
    }
}

@Composable
internal fun ChoicePopup(title: String, subtitle: String?, choices: List<Choice>, onDismiss: () -> Unit,
                         /** Boxed over the choices, its first part in gold (the Stick choices' "Z was on L2."). */ note: Pair<String, String>? = null, onPick: (Int) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(title, subtitle)
            if (note != null) TakenByStickNote(note)
            PopupRows { choices.forEachIndexed { i, ch ->
                JoeyRow(ch.label, Modifier.initialFocus(ch.on), value = ch.value, detail = ch.detail, experimental = ch.experimental, isNew = ch.isNew, detailMaxLines = ch.detailMaxLines,
                    enabled = ch.enabled, set = ch.on) { if (ch.enabled) onPick(i) }
            } }
        }
    }
}

/** Mockup 2: one controller per player; one another player has says so, and picking it swaps the two. */
@Composable
private fun ControllerPopup(player: Int, devices: List<DeviceChoice>, pads: List<android.view.InputDevice>, editor: ControlsEditor, onDismiss: () -> Unit,
                            onPick: (DeviceChoice, android.view.InputDevice?) -> Unit) {
    val mine = devices[player]
    val words = rememberWords()
    fun takenBy(d: DeviceChoice) = devices.indices.firstOrNull { it != player && devices[it] == d }?.let { words.get(R.string.controls_player_n, it + 1) }
    val entries = buildList {
        val builtIn = pads.firstOrNull { PadDevices.isBuiltIn(it) }
        if (builtIn != null || mine == DeviceChoice.BuiltIn || devices.contains(DeviceChoice.BuiltIn))
            add(Triple(DeviceChoice.BuiltIn as DeviceChoice, builtIn, words.get(R.string.controls_device_built_in_detail)))
        for ((d, choice) in PadDevices.choices(pads.filter { !PadDevices.isBuiltIn(it) }, editor.padNames()))
            add(Triple(choice, d, words.get(if (editor.ownSetup(choice) != null) R.string.controls_device_connected_own else R.string.controls_device_connected_new)))
        // Controllers players have that aren't connected now.
        for (d in devices) if (d is DeviceChoice.Pad && none { it.first == d }) add(Triple(d as DeviceChoice, null, words.get(R.string.controls_device_not_connected)))
    }
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))), width = 470.dp) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(words.get(R.string.controls_controller_title, player + 1), words.get(R.string.controls_controller_sub, player + 1))
            for ((choice, d, detail) in entries) {
                val on = choice == mine
                JoeyRow(deviceName(words, choice), Modifier.initialFocus(on), detail = detail, value = takenBy(choice),
                    set = on) { onPick(choice, d) }
            }
            PopupDivider()
            JoeyRow(words.get(R.string.controls_none), Modifier.initialFocus(mine == DeviceChoice.None), detail = words.get(R.string.controls_controller_none_detail, player + 1),
                set = mine == DeviceChoice.None) { onPick(DeviceChoice.None, null) }
        }
    }
}

/** Controls › Hotkeys' first row (mockup 2026-12-25, screens 4-5): this device's own controls and every controller Joey64 knows. */
private fun hotkeysForList(editor: ControlsEditor, pads: List<android.view.InputDevice>): List<Pair<DeviceChoice, Boolean>> {
    val here = PadDevices.choices(pads.filter { !PadDevices.isBuiltIn(it) }, editor.padNames()).map { it.second as DeviceChoice.Pad }
    val own = pads.any { PadDevices.isBuiltIn(it) } || editor.hotkeysOf == ControlsStore.BUILT_IN || editor.shown.players.any { it.device == DeviceChoice.BuiltIn }
    return listOfNotNull((DeviceChoice.BuiltIn as DeviceChoice to true).takeIf { own }) + editor.hotkeyPads(here).map { it to (it in here) }
}

@Composable
private fun HotkeysForPopup(editor: ControlsEditor, pads: List<android.view.InputDevice>, onDismiss: () -> Unit, onPick: (DeviceChoice) -> Unit) {
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_close))), width = 470.dp) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(words.get(R.string.hotkeys_for), words.get(R.string.hotkeys_for_sub))
            for ((d, connected) in hotkeysForList(editor, pads)) {
                val on = ControlsStore.idOf(d) == editor.hotkeysOf
                val key = hotkeyKey(words, editor.hotkeysFor(d).button, xboxFor(d, pads))
                JoeyRow(deviceName(words, d), Modifier.initialFocus(on), detail = words.get(when {
                        d == DeviceChoice.BuiltIn -> R.string.hotkeys_for_built_in_detail
                        connected -> R.string.hotkeys_for_connected_detail
                        else -> R.string.hotkeys_for_not_connected_detail }, key),
                    set = on) { onPick(d) }
            }
        }
    }
}

private fun xboxFor(d: DeviceChoice, pads: List<android.view.InputDevice>) = if (d == DeviceChoice.BuiltIn) builtInXbox()
    else com.joeysretro.joey64.Controllers.xboxLetters(pads.firstOrNull { PadDevices.matches(d, it) })

/** Mockup 4: asks first, since it replaces changes made by hand. */
@Composable
private fun AutoMapConfirm(player: Int, name: String, dev: android.view.InputDevice?, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val known = dev?.let { PadDevices.layouts(it) }.orEmpty()
    val words = rememberWords()
    val p = words.get(R.string.controls_player_n, player + 1)
    val text = if (known.isNotEmpty())
        words.get(if (known.size > 1) R.string.controls_auto_map_known_shared else R.string.controls_auto_map_known, p, known.first().name)
    else words.get(R.string.controls_auto_map_position, p)
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", words.get(R.string.hint_select)), Hint("B", words.get(R.string.hint_cancel))), width = 470.dp) {
        Column {
            PopupTitle(words.get(R.string.controls_auto_map_ask, name))
            PopupNote(text)
            ButtonRow(Modifier.padding(horizontal = 10.dp).padding(top = 12.dp, bottom = 2.dp)) {
                JoeyButton(words.get(R.string.controls_chip_auto_map), primary = true, modifier = Modifier.initialFocus(), onClick = onConfirm)
                JoeyButton(words.get(R.string.controls_cancel), primary = false, onClick = onDismiss)
            }
        }
    }
}

/** The 5 s bar: runs down, then [onTimeout]. By the clock, not an animation: Android's "Remove animations" ends those at once. */
@Composable
internal fun TimeBar(onTimeout: () -> Unit) {
    val c = JoeyTheme.colors
    var left by remember { mutableStateOf(1f) }
    val timeout by rememberUpdatedState(onTimeout)
    LaunchedEffect(Unit) {
        val start = android.os.SystemClock.uptimeMillis()
        while (left > 0f) {
            androidx.compose.runtime.withFrameNanos { }
            left = timeLeft(android.os.SystemClock.uptimeMillis() - start)
        }
        timeout()
    }
    Box(Modifier.fillMaxWidth().height(4.dp).background(c.separator, RoundedCornerShape(2.dp))) {
        Box(Modifier.fillMaxWidth(left).fillMaxHeight().background(c.gold, RoundedCornerShape(2.dp)))
    }
}

/** What is left of the 5 s bar after [ms], 1 to 0. */
internal fun timeLeft(ms: Long): Float = (1f - ms / 5_000f).coerceIn(0f, 1f)

@Composable
internal fun PressBody(title: String, line: String, note: String) {
    val c = JoeyTheme.colors
    PopupTitle(title)
    Text(line, style = JoeyTheme.type.body, color = c.text, modifier = Modifier.padding(horizontal = 10.dp).padding(top = 6.dp, bottom = 12.dp))
}

/** Mockup 4b: one press of A tells which layout a shared ID is. The bar running out, or a button no layout has, maps by position. */
@Composable
private fun OnePressPopup(name: String, onResult: (Int?) -> Unit) {
    var done by remember { mutableStateOf(false) }
    fun finish(code: Int?) { if (!done) { done = true; onResult(code) } }
    JoeyDialog(onDismiss = { finish(null) }, hints = listOf(Hint("", stringResource(R.string.controls_any_button_used))), dismissible = false, width = 400.dp) {
        CaptureInput(active = !done) { input, _ -> if (input is PadInput.Key) finish(input.code) }
        Column(Modifier.padding(horizontal = 8.dp)) {
            PressBody(stringResource(R.string.controls_auto_map_name, name), stringResource(R.string.controls_press_a), "")
            Box(Modifier.padding(horizontal = 10.dp)) { TimeBar { finish(null) } }
            PopupNote(stringResource(R.string.controls_one_press_note))
        }
    }
}

/** Mockups 5 and 7: press the button to use; the bar runs out in 5 s and the row keeps what it had. Any button counts, even B. */
@Composable
private fun RemapPopup(target: Target, setup: PlayerSetup, editor: ControlsEditor, face: AutoMap.FaceCodes?, cn: Map<PadInput, N64Button>?, xbox: Boolean, onResult: (PadInput?, Int?) -> Unit) {
    var done by remember { mutableStateOf(false) }
    val opened = remember { android.os.SystemClock.uptimeMillis() }
    fun finish(input: PadInput?, code: Int?, source: CaptureSource? = null) {
        if (done) return
        done = true
        val elapsed = android.os.SystemClock.uptimeMillis() - opened
        // Only transient device numbers. Do not record the button, keyboard text or saved device ids.
        val selected = if (target is Target.Hotkey || target == Target.HotkeyButton) editor.hotkeysOf
            else ControlsStore.idOf(setup.device)
        val ids = if (selected == null) "none" else runCatching {
            PadDevices.pads().filter { PadDevices.hotkeysId(it) == selected }.joinToString(",") { it.id.toString() }.ifEmpty { "offline" }
        }.getOrDefault("unknown")
        val from = if (source == null) "no input" else source.kind + " " + source.deviceId +
            (if (source.lastDeviceId != source.deviceId) " to " + source.lastDeviceId else "")
        JLog.i(TAG, "remap: $from, selected $ids, after $elapsed ms")
        onResult(input, code)
    }
    var refused by remember { mutableStateOf(false) }
    // L2 or R2 for a button while they move the stick: it couldn't press anything.
    var stickHas by remember { mutableStateOf<Int?>(null) }
    val h = editor.hotkeys
    val x = hotkeysXbox(editor)
    val words = rememberWords()
    fun t(id: Int, vararg a: Any) = words.get(id, *a)
    val (title, line, note) = when (target) {
        is Target.Tilt -> Triple(if (target.d.cButton) buttonName(words, target.d.button) else t(stickLabels[target.d.index]),
            t(R.string.stick_split_capture), t(R.string.controls_keeps, InputNames.of(words, target.d.get(setup), face, cn, xbox)))
        is Target.Button -> {
            val name = buttonName(words, target.b)
            val ins = setup.inputs(target.b)
            val names = ins.map { InputNames.of(words, it, face, cn, xbox) }
            when (val slot = target.slot) {
                // Add a button (multimap mockup 3): "Adds it: A and R2 stay".
                ADD -> Triple(name, t(R.string.controls_press_another), when (names.size) {
                    0 -> t(R.string.controls_stays_not_set)
                    1 -> t(R.string.controls_adds_one, names[0])
                    else -> t(R.string.controls_adds_many, names.dropLast(1).joinToString(", "), names.last())
                })
                null -> Triple(name, t(R.string.controls_press_a_button), if (ins.isEmpty()) t(R.string.controls_stays_not_set)
                    else t(R.string.controls_keeps, InputNames.list(words, ins, face, cn, xbox)))
                else -> Triple(name, t(R.string.controls_press_a_button), t(R.string.controls_keeps, names.getOrElse(slot) { InputNames.notSet(words) }))
            }
        }
        Target.CHold -> Triple(t(R.string.controls_row_c_hold), t(R.string.controls_press_c_hold),
            setup.cHold?.let { t(R.string.controls_keeps, InputNames.key(words, it.code, null, xbox)) } ?: t(R.string.controls_stays_none))
        is Target.Second -> Triple(target.label, t(R.string.controls_press_a_button),
            (when (target.z) { 1 -> setup.second.z1; 2 -> setup.second.z2; else -> setup.second.more[target.b] })?.let { t(R.string.controls_keeps, InputNames.of(words, it, face, cn, xbox)) } ?: t(R.string.controls_stays_none))
        Target.HotkeyButton -> Triple(t(R.string.hotkeys_button_title), t(R.string.hotkeys_press_button),
            t(R.string.hotkeys_button_keeps, hotkeyKey(words, h.button, x)))
        is Target.Hotkey -> {
            val now = h.keys[target.action]
            Triple(t(target.action.label), if (h.isAlone(target.action)) t(R.string.controls_press_a_button) else t(R.string.hotkeys_press_with, hotkeyKey(words, h.button, x)),
                if (now == null) t(R.string.controls_stays_not_set) else t(R.string.controls_keeps, hotkeyKey(words, now, x)))
        }
    }
    JoeyDialog(onDismiss = { finish(null, null) }, hints = listOf(Hint("", t(R.string.controls_any_button_used_b))), dismissible = false, width = 380.dp) {
        CaptureInput(active = !done, keysOnly = target !is Target.Button && target !is Target.Tilt) { input, source ->
            val code = (input as? PadInput.Key)?.code
            // A hotkey on the hotkey button's own key can't be pressed ("L3 + L3"): that press isn't taken.
            if (target is Target.Hotkey && code != null && code == h.button) refused = true
            else if ((target is Target.Button || target == Target.CHold) && setup.stick.usesTriggers && input in PadInput.TRIGGERS) stickHas = code
            else finish(input, code, source)
        }
        Column(Modifier.padding(horizontal = 8.dp)) {
            PressBody(title, line, note)
            Box(Modifier.padding(horizontal = 10.dp)) { TimeBar { finish(null, null) } }
            PopupNote(stickHas?.let { t(R.string.controls_trigger_refused, InputNames.key(words, it, null)) } ?: if (refused) t(R.string.hotkeys_refused, hotkeyKey(words, h.button, x)) else note)
        }
    }
}

@Composable
internal fun TrainNote(available: Boolean) {
    Text(stringResource(if (available) R.string.train_layout else R.string.train_conflict),
        style = JoeyTheme.type.body, color = JoeyTheme.colors.text,
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
}
