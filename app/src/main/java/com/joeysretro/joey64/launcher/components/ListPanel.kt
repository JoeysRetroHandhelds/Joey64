package com.joeysretro.joey64.launcher.components

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import android.view.KeyEvent
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.launch

/** One choice in the panel: as a choice popup's row (its grey line, [on]: the one in use, filled). */
class PanelChoice(val label: String, val detail: String? = null, val on: Boolean = false, val experimental: Boolean = false,
                  val enabled: Boolean = true,
                  /** The detail line in gold (a driver that didn't load, drvnote mockup 2026-11-15). */
                  val detailWarn: Boolean = false,
                  /** A group heading drawn above this choice (texture packs' PACK FOLDERS, mockup 2026-11-15). */
                  val section: String? = null,
                  /** Shown at the row's end ("›" for a choice that opens a popup). */
                  val value: String? = null,
                  /** A padlock after the label (Add a driver… on a GPU that can't take one, drivers5k screen 6). */
                  val lock: Boolean = false,
                  val swatch: com.joeysretro.joey64.launcher.theme.ConsoleColour? = null,
                  val detailMaxLines: Int = 2,
                  /** The New tag after the label (triggers mockup 2026-12-22). */
                  val isNew: Boolean = false)

/**
 * What the panel shows for the focused row (list + panel, 2026-11-11, scratchpad setlist_mock.png): its
 * name, its help, and either its [choices] (a row with a short list: A or ▶ goes into them, mockup screen 4) or the
 * [lines] set inside it (a row that opens a page of its own: Colour's four values, screen 5; A opens it as before).
 */
class PanelInfo(val title: String, val help: String, val choices: List<PanelChoice> = emptyList(), val lines: List<Pair<String, String>> = emptyList(),
                /** A [DeviceNote] under the help: what this device makes of these choices (Resolution's note). */
                val note: String? = null,
                /** Drawn under the help, before the choices (texture packs' two pictures, mockup 2026-11-15 screen 3). */
                val top: (@Composable () -> Unit)? = null,
                /** Drawn after the lines (a texture pack's conversion bar, mockup texpacks4 screen 2). */
                val bottom: (@Composable () -> Unit)? = null,
                /** A row inside the [note]'s box, above the choices (8 Gen 2's "Use 2x and the Sharp look", resnote2 A). */
                val noteAction: Pair<String, () -> Unit>? = null,
                /** The row's "▶ ..." hint (null: "Choices"; a button's "Add more", multimap mockup A1). */
                val enterLabel: String? = null,
                /** The hints while inside, by the focused choice (a button's inputs: A Change, X Remove, ◀ Back). */
                val insideHints: ((Int) -> List<Hint>)? = null,
                /** The choice focus lands on going in, when it's enabled (a button's Add a button); else the ticked one. */
                val landAt: Int? = null,
                val onPick: ((Int) -> Unit)? = null) {
    val pickable get() = choices.isNotEmpty() && onPick != null
}

/** The page's panel: [enter] moves focus into the focused row's choices (A on such a row, or ▶). */
@Stable
/**
 * True on pages whose tabs take L2 / R2 (Settings, Controls, Game settings; 2026-11-13: L2 / R2 move between
 * tabs): their lists then leave L2 / R2 to the tabs instead of paging (A5's paging stays on other lists).
 */
val LocalTabsTakePageKeys = androidx.compose.runtime.staticCompositionLocalOf { false }

class ListPanelState {
    internal var wide by mutableStateOf(false)
    internal var inside by mutableStateOf(false)
    internal var info: PanelInfo? = null
    internal val list = FocusRequester()
    /** The list has focus (not the panel, the tabs or the chips above it): L2 / R2 page it then. */
    internal var listFocused = false
    internal var viewport = 0
    /** Where focus goes on [enter]: the ticked choice, else the first one ([landFocus], no frame wait). */
    internal val landing = FocusLanding(armed = false)
    /**
     * The list's row that last had focus ([JoeyRow] reports it through [LocalListPanel]): ◀ and B from the panel go
     * back to it. The list's focusRestorer didn't (A8 2026-11-12, Thor: focus went to the tab's first row).
     */
    internal var lastRow: FocusRequester? = null
    internal var lastLabel: String? = null
    /** The row focus goes back to after the layout changed between one column and two: its rows are all new then. */
    internal var returnTo by mutableStateOf<String?>(null)
    private var laidOut = false

    internal fun lay(wide: Boolean) {
        if (laidOut && wide != this.wide) {
            if (inside || listFocused) returnTo = lastLabel
            inside = false
        }
        laidOut = true
        this.wide = wide
    }
    /** The row tapped last, and focus waiting to go to it: touch mode refuses it, the first key press lands it ([landFocus]). */
    internal var tappedRow by mutableStateOf<FocusRequester?>(null)
    internal val rowLanding = FocusLanding(armed = false)
    /** The panel is taller than its room (a short screen): a row with no choices can go in to scroll it. */
    internal var overflows by mutableStateOf(false)
    /** The focused row steps its value with ◀ ▶ (its hints have "◀▶"): ▶ stays the row's. */
    internal var rowSteps = false
    /** The panel itself, focused while reading one with no choices. */
    internal val reader = FocusRequester()
    /** Inside to read and scroll (no choices), not to pick. */
    val canRead get() = wide && info?.pickable != true && overflows && !rowSteps
    /** The panel choice that has focus while [inside] (X on a button's input removes that one). */
    var focusedChoice by mutableStateOf(-1)
        internal set
    /** Focus goes to the panel's first choice again (after the focused one was removed). */
    fun reland() { if (inside) landing.arm() }
    val isInside get() = inside
    val isWide get() = wide

    /** Into the panel's choices; false on a narrow screen (no panel there: the row opens its popup) or with no choices. */
    fun enter(): Boolean {
        if (wide && info?.pickable == true) {
            if (info?.choices?.firstOrNull()?.swatch != null) focusedChoice = -1
            inside = true
            rowLanding.settle()
            landing.arm()
            return true
        }
        // Short screens (TV audit 2026-11-29): a panel with lines or a list
        // under its help and no choices is read by going in and scrolling it with Up / Down.
        if (canRead) { inside = true; rowLanding.settle(); return true }  // the panel takes focus once it's focusable (Panel's effect)
        return false
    }

    internal fun leave() {
        val row = lastRow
        if (row != null && row === tappedRow) rowLanding.arm()
        if (row == null || !runCatching { row.requestFocus() }.getOrDefault(false)) runCatching { list.requestFocus() }
        inside = false
    }
}

/**
 * A press on a row of a [ListPanel]'s list. A tap leaves the row without focus (touch mode), so the page went on showing
 * the row that had it, and a row that opens the panel opened that other row's choices. Such a press tells the page about
 * the row first, as focus would, and runs once the page has been redrawn for it ([waiting]); any other runs at once.
 */
internal class RowPress {
    var waiting by mutableStateOf(false)
        private set

    /** [page]: where focus lands when the page opens. The tapped row takes its place. */
    fun press(panel: ListPanelState?, focused: Boolean, row: FocusRequester, onFocused: ((Boolean) -> Unit)?, page: FocusLanding? = null, run: () -> Unit) {
        if (panel == null || focused || onFocused == null) return run()
        panel.lastRow = row
        panel.tappedRow = row
        panel.rowLanding.arm()
        page?.settle()
        onFocused(true)
        waiting = true
    }

    /** After the redraw: the press itself, once. */
    fun redrawn(run: () -> Unit) {
        if (!waiting) return
        waiting = false
        run()
    }
}

@Composable
fun rememberListPanel() = remember { ListPanelState() }

/**
 * Help that the panel shows instead of the focused row's while focus is above the list (2026-11-12, F5): the tab
 * in use while the tab row has focus, the focused place while the top bar has it. Null: the row's own help.
 */
val LocalPanelHelp = androidx.compose.runtime.compositionLocalOf<PanelInfo?> { null }

/**
 * Settings search's way to a row (setsearch mockup 2026-12-06, screen 5): the row named [label] in a ListPanel's
 * list takes focus once it's composed, then is [lit] for a second (the page clears it) so the eye finds it.
 */
@Stable
class RowSeek {
    var label by mutableStateOf<String?>(null)
    var lit by mutableStateOf<String?>(null)
    /**
     * The row's other names while [label] is sought: a game's Video row reads "Texture pack" and a PAL game's "50 fps"
     * (release audit 0.2.13, S6: the jump found no row there).
     */
    var also: List<String> = emptyList()

    /** Seeks the row named [label], or one of [also]. */
    fun seek(label: String, also: List<String> = emptyList()) { this.also = also; this.label = label }

    /** Only the row that actually got focus consumes the request. A popup may
     * still own focus or a sibling matching an alternate label may land first. */
    internal fun tryFocus(name: String, request: () -> Boolean): Boolean {
        val target = label ?: return false
        if (!wants(name)) return false
        val accepted = try { request() } catch (_: IllegalStateException) { false }
        if (!accepted || label != target || !wants(name)) return false
        label = null
        lit = name
        return true
    }

    /** A row named [name] is the one sought. */
    fun wants(name: String): Boolean { val l = label ?: return false; return name == l || name in also }
}
val LocalRowSeek = androidx.compose.runtime.staticCompositionLocalOf<RowSeek?> { null }

/** The list a row is in, so the row can say it has focus ([ListPanelState.lastRow]); null in popups and the panel. */
val LocalListPanel = androidx.compose.runtime.compositionLocalOf<ListPanelState?> { null }

/**
 * A Settings-type page as one list with a panel beside it (2026-11-11: every Settings tab, Game settings,
 * Controls with Hotkeys, Touch controls; Google TV's own settings pattern): the rows in one column, Down goes through
 * all of them; the panel on the right follows the focus at once with the row's help and its choices, the one in use
 * ticked. Inside the panel Up / Down move, A picks (and goes back to the row), ◀ or B goes back to the row.
 * On a narrow screen ([com.joeysretro.joey64.launcher.layout.ScreenLayout.singleColumnSettings], 4:3 and the Thor's
 * bottom screen) there's no panel: the list alone with the help line under it, and A opens the popup as before.
 * [hints] are the page's own; the panel adds "▶ Choices" for a row with choices and has its own while inside.
 */
@Composable
fun ListPanel(state: ListPanelState, info: PanelInfo, hints: List<Hint>, onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier,
              /** Global: the games that have their own setting of the focused row (mockup own-setting-1222). */
              own: com.joeysretro.joey64.launcher.gamesettings.OwnLine? = null,
              list: @Composable ColumnScope.() -> Unit) {
    val wide = !com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings
    state.lay(wide)
    state.info = info
    val inside = state.inside
    val shownInfo = LocalPanelHelp.current ?: info
    val shownOwn = own.takeIf { shownInfo === info }
    // L2 / R2: a screen of rows less one, by the focus system's own moves (all rows are composed: no frame wait).
    // A move that leaves the list (Up from the first row goes to the tabs) is taken back and the paging stops there.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val listScroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
    val tabsTakePageKeys = LocalTabsTakePageKeys.current
    androidx.compose.runtime.DisposableEffect(state, tabsTakePageKeys) {
        val pager: (com.joeysretro.joey64.launcher.controls.Control) -> Boolean = p@{ ctl ->
            val dir = when (ctl) {
                com.joeysretro.joey64.launcher.controls.Control.PagePrev -> androidx.compose.ui.focus.FocusDirection.Up
                com.joeysretro.joey64.launcher.controls.Control.PageNext -> androidx.compose.ui.focus.FocusDirection.Down
                else -> return@p false
            }
            if (tabsTakePageKeys || !state.listFocused || state.inside) return@p false
            val back = if (dir == androidx.compose.ui.focus.FocusDirection.Up) androidx.compose.ui.focus.FocusDirection.Down
                else androidx.compose.ui.focus.FocusDirection.Up
            // At either end the list scrolls all the way, so the first heading shows (it stayed cut off, Thor 2026-11-12).
            fun end() { scope.launch { listScroll.animateScrollTo(if (dir == back) listScroll.maxValue else 0) } }
            repeat(maxOf(1, (state.viewport / rowPx).toInt() - 1)) {
                if (!focusManager.moveFocus(dir)) { end(); return@p true }
                if (!state.listFocused) { focusManager.moveFocus(back); end(); return@p true }
            }
            true
        }
        com.joeysretro.joey64.launcher.controls.ControlBus.addPager(pager)
        onDispose { com.joeysretro.joey64.launcher.controls.ControlBus.removePager(pager) }
    }
    val tracked = Modifier
        .onFocusChanged { state.listFocused = it.hasFocus }
        .onSizeChanged { state.viewport = it.height }
    state.rowSteps = hints.any { it.key == "◀▶" }
    val hScroll = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_scroll)
    val hToList = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_back_to_the_list)
    val hBack = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_back)
    val hPick = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_pick)
    val hMore = androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_more)
    val hEnter = info.enterLabel ?: androidx.compose.ui.res.stringResource(com.joeysretro.joey64.R.string.hint_choices)
    LaunchedEffect(inside, hints, wide, info.pickable, state.focusedChoice, info.insideHints, hEnter, state.overflows, hToList) {
        onHints(when {
            inside && !info.pickable -> listOf(Hint("▲▼", hScroll), Hint("◀", hToList), Hint("B", hBack))
            inside -> info.insideHints?.invoke(state.focusedChoice) ?: listOf(Hint("A", hPick), Hint("◀", hToList), Hint("B", hBack))
            wide && info.pickable && hints.none { it.key == "◀▶" } -> hints.take(1) + Hint("▶", hEnter) + hints.drop(1)
            state.canRead -> (if (hints.firstOrNull()?.key == "A") 1 else 0).let { at -> hints.take(at) + Hint("▶", hMore) + hints.drop(at) }
            else -> hints
        })
    }
    if (!wide) {
        Column(modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().then(tracked).focusRequester(state.list).focusRestorer().focusGroup()
                .verticalScroll(listScroll)) { androidx.compose.runtime.CompositionLocalProvider(LocalListPanel provides state) { list() } }
            MoreBelow(listScroll.canScrollForward)
            DescriptionLine(shownInfo.title, shownInfo.help, lead = shownOwn?.text)
        }
        return
    }
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(0.56f).fillMaxHeight().then(tracked)
            .onPreviewKeyEvent { e ->
                // ▶ on a row with choices goes into them; rows that step with ◀ ▶ have none, so their own handler gets it.
                val n = e.nativeKeyEvent
                if (n.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT || state.inside) return@onPreviewKeyEvent false
                if (n.action == KeyEvent.ACTION_DOWN) state.enter() else (info.pickable || state.canRead)
            }
            .focusRequester(state.list).focusRestorer().focusGroup()
            .verticalScroll(listScroll)) { androidx.compose.runtime.CompositionLocalProvider(LocalListPanel provides state) { list() } }
        // Its top lines up with the list's first section label, a gap under a chip row above (2026-11-26: on Controls
        // the panel ran up into the Auto map / Touch controls chips).
        Panel(state, shownInfo, shownOwn, Modifier.weight(0.44f).fillMaxHeight().padding(top = 8.dp, bottom = 6.dp))
    }
}

/** The gap between a list and the line under it, with an arrow while more rows follow (as the tab row's at its ends). */
@Composable
internal fun MoreBelow(more: Boolean) {
    val c = JoeyTheme.colors
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        if (!more) return@Canvas
        val w = 6.dp.toPx(); val h = 5.dp.toPx(); val x = size.width / 2; val y = (size.height - h) / 2
        for (side in listOf(-w, w)) drawLine(c.value, androidx.compose.ui.geometry.Offset(x + side, y), androidx.compose.ui.geometry.Offset(x, y + h),
            2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

/** What runs on past the lower edge fades out there. Not while [off] (inside: the focused choice can be the last one in view). */
private fun Modifier.fadeBelow(scroll: androidx.compose.foundation.ScrollState, off: Boolean): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (off || !scroll.canScrollForward) return@drawWithContent
        val tall = 40.dp.toPx().coerceAtMost(size.height / 3)
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - tall, size.height),
            androidx.compose.ui.geometry.Offset(0f, size.height - tall), androidx.compose.ui.geometry.Size(size.width, tall), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }

/** The box under the help on Global: "Paper Mario has its own: 16:9". Not a focus stop. */
@Composable
private fun OwnNote(own: com.joeysretro.joey64.launcher.gamesettings.OwnLine) {
    val c = JoeyTheme.colors
    Text(androidx.compose.ui.text.buildAnnotatedString {
        pushStyle(androidx.compose.ui.text.SpanStyle(color = c.value, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)); append(own.lead); pop()
        append(own.tail)
    }, style = JoeyTheme.type.note, color = c.text, maxLines = 6, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 6.dp).padding(top = 2.dp, bottom = 6.dp).fillMaxWidth()
            .joeyFill(c.chip, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
}

@Composable
private fun Panel(state: ListPanelState, info: PanelInfo, own: com.joeysretro.joey64.launcher.gamesettings.OwnLine?, modifier: Modifier) {
    val c = JoeyTheme.colors
    val inside = state.inside
    val shown = info.choices
    // Lines and a bar under the last choice take no focus, so on a short screen they stayed cut off (TV audit 2026-11-29):
    // with the last choice focused the panel scrolls to its end, as long as that choice stays in view.
    val panelScroll = rememberScrollState()
    // Where the last choice was laid out (-1 until it has been): the scroll runs once it's known, no wait.
    var lastRowY by remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val below = info.lines.isNotEmpty() || info.bottom != null
    // Only the row's own panel counts (the tab's or place's help is shown while the list hasn't focus).
    val overflows = panelScroll.maxValue > 0
    androidx.compose.runtime.SideEffect { if (info === state.info) state.overflows = overflows }
    val reading = inside && !info.pickable
    val scrollStep = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
    val panelScope = androidx.compose.runtime.rememberCoroutineScope()
    val inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
    // Going in to read: focus moves to the panel once this composition made it focusable.
    LaunchedEffect(reading) { if (reading && runCatching { state.reader.requestFocus() }.isFailure) state.inside = false }
    // Back at the top for each row's panel, and on coming back out of one.
    LaunchedEffect(info.title, inside) { if (!inside) panelScroll.scrollTo(0) }
    androidx.compose.runtime.LaunchedEffect(inside, state.focusedChoice, shown.size, below, lastRowY) {
        if (inside && below && lastRowY >= 0 && shown.isNotEmpty() && state.focusedChoice == shown.lastIndex) {
            // Above the focus's own bring-into-view scroll, which would cancel a plain animateScrollTo; that one
            // only scrolls while the choice is out of view, and here it stays in view.
            panelScroll.scroll(androidx.compose.foundation.MutatePriority.PreventUserInput) {
                var at = panelScroll.value.toFloat()
                val to = minOf(panelScroll.maxValue, (lastRowY - 8).coerceAtLeast(panelScroll.value)).toFloat()
                androidx.compose.animation.core.animate(at, to) { v, _ -> scrollBy(v - at); at = v }
            }
        }
    }
    fun leave() {
        // Opened by a tap: Back alone doesn't leave touch mode, where the row can't take focus, and the next
        // press then went to the first row or the top bar.
        if (inputMode.inputMode == InputMode.Touch) inputMode.requestInputMode(InputMode.Keyboard)
        state.leave()
    }
    // In a popup's window (Game settings over a game) B never gets here as a key: the window takes it and asks first.
    val dialogBack = LocalDialogBack.current
    if (dialogBack != null) androidx.compose.runtime.DisposableEffect(dialogBack, state) {
        val handler = { state.inside.also { if (it) leave() } }
        dialogBack.add(handler)
        onDispose { dialogBack.remove(handler) }
    }
    Column(modifier
        .joeyFill(c.choicePanel, RoundedCornerShape(10.dp))
        .onPreviewKeyEvent { e ->
            val n = e.nativeKeyEvent
            if (!state.inside) return@onPreviewKeyEvent false
            if (n.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || n.keyCode == KeyEvent.KEYCODE_BACK) {
                if (n.action == KeyEvent.ACTION_DOWN) leave()
                true
            } else if (reading && (n.keyCode == KeyEvent.KEYCODE_DPAD_UP || n.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
                if (n.action == KeyEvent.ACTION_DOWN)
                    panelScope.launch { panelScroll.animateScrollBy(if (n.keyCode == KeyEvent.KEYCODE_DPAD_UP) -scrollStep else scrollStep) }
                true
            } else false
        }
        .focusRequester(state.reader)
        .focusProperties { canFocus = reading }
        .then(if (reading) Modifier.border(2.dp, c.accent, RoundedCornerShape(10.dp)) else Modifier)
        .focusable(reading)
        .focusGroup()
        .fadeBelow(panelScroll, off = inside && !reading)
        .verticalScroll(panelScroll)
        .padding(horizontal = 6.dp, vertical = 10.dp)) {
        Text(info.title, style = JoeyTheme.type.popupTitle, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH))
        if (info.help.isNotEmpty()) Text(info.help, style = JoeyTheme.type.note, color = c.textDim,
            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 2.dp, bottom = 8.dp))
        own?.let { OwnNote(it) }
        val noteAction = info.noteAction.takeIf { info.note != null }
        info.note?.let { n ->
            DeviceNote(n, action = noteAction?.let { (label, act) -> {
                JoeyRow(label, Modifier.focusProperties { canFocus = inside; up = FocusRequester.Cancel },
                    trailing = { _ -> Text("›", style = JoeyTheme.type.row, color = c.textDim) }) { act(); state.leave() }
            } })
        }
        info.top?.invoke()
        val firstAt = info.landAt?.takeIf { shown.getOrNull(it)?.enabled == true }
            ?: shown.indexOfFirst { it.on && it.enabled }.takeIf { it >= 0 } ?: shown.indexOfFirst { it.enabled }.coerceAtLeast(0)
        shown.forEachIndexed { i, ch ->
            ch.section?.let { SectionLabel(it) }
            JoeyRow(ch.label,
                Modifier
                    .landFocus(state.landing, enabled = inside && i == firstAt)
                    .then(if (i == shown.lastIndex) Modifier.onGloballyPositioned { lastRowY = it.positionInParent().y.toInt() } else Modifier)
                    .focusProperties {
                        canFocus = inside
                        if (i == 0 && noteAction == null) up = FocusRequester.Cancel
                        if (i == shown.lastIndex) down = FocusRequester.Cancel
                    },
                detail = ch.detail, detailMaxLines = ch.detailMaxLines, detailWarn = ch.detailWarn, enabled = ch.enabled, experimental = ch.experimental, lock = ch.lock, isNew = ch.isNew,
                leading = ch.swatch?.let { shell -> { _ -> com.joeysretro.joey64.launcher.theme.ShellSwatch(shell) } },
                onFocused = { if (it) state.focusedChoice = i },
                set = ch.on, trailing = ch.value?.let { v -> { _ -> Text(v, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1) } }) {
                info.onPick?.invoke(i)
                state.leave()
            }
        }
        for ((label, value) in info.lines) {
            Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH, vertical = 3.dp)) {
                Text(label, style = JoeyTheme.type.row, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, style = JoeyTheme.type.small, color = c.textDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        info.bottom?.invoke()
    }
}
