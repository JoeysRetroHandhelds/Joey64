package com.joeysretro.joey64.launcher.components

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import kotlinx.coroutines.launch

/** One choice in the panel: as a choice popup's row (its grey line, the tick on the one in use). */
class PanelChoice(val label: String, val detail: String? = null, val on: Boolean = false, val experimental: Boolean = false,
                  val enabled: Boolean = true,
                  /** The detail line in gold (a driver that didn't load, approved drvnote mockup 2026-11-15). */
                  val detailWarn: Boolean = false,
                  /** A group heading drawn above this choice (texture packs' PACK FOLDERS, approved mockup 2026-11-15). */
                  val section: String? = null,
                  /** Shown at the row's end when it isn't the one in use ("›" for a choice that opens a popup). */
                  val value: String? = null,
                  /** A padlock after the label (Add a driver… on a GPU that can't take one, approved drivers5k screen 6). */
                  val lock: Boolean = false)

/**
 * What the panel shows for the focused row (approved list + panel, Joey 2026-11-11, scratchpad setlist_mock.png): its
 * name, its help, and either its [choices] (a row with a short list: A or ▶ goes into them, mockup screen 4) or the
 * [lines] set inside it (a row that opens a page of its own: Colour's four values, screen 5; A opens it as before).
 */
class PanelInfo(val title: String, val help: String, val choices: List<PanelChoice> = emptyList(), val lines: List<Pair<String, String>> = emptyList(),
                /** A [DeviceNote] under the help: what this device makes of these choices (Resolution's note). */
                val note: String? = null,
                /** Drawn under the help, before the choices (texture packs' two pictures, approved mockup 2026-11-15 screen 3). */
                val top: (@Composable () -> Unit)? = null,
                /** Drawn after the lines (a texture pack's conversion bar, approved mockup texpacks4 screen 2). */
                val bottom: (@Composable () -> Unit)? = null,
                /** A row inside the [note]'s box, above the choices (8 Gen 2's "Use 2x and the Sharp look", resnote2 A). */
                val noteAction: Pair<String, () -> Unit>? = null,
                /** The row's "▶ ..." hint ("Choices"; a button's "Add more", approved multimap mockup A1). */
                val enterLabel: String = "Choices",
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
 * True on pages whose tabs take L2 / R2 (Settings, Controls, Game settings; Joey 2026-11-13: "L2 / R2 move between
 * tabs"): their lists then leave L2 / R2 to the tabs instead of paging (A5's paging stays on other lists).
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
    /** The panel choice that has focus while [inside] (X on a button's input removes that one). */
    var focusedChoice by mutableStateOf(-1)
        internal set
    /** Focus goes to the panel's first choice again (after the focused one was removed). */
    fun reland() { if (inside) landing.arm() }
    val isInside get() = inside
    val isWide get() = wide

    /** Into the panel's choices; false on a narrow screen (no panel there: the row opens its popup) or with no choices. */
    fun enter(): Boolean {
        if (!wide || info?.pickable != true) return false
        inside = true
        landing.arm()
        return true
    }

    internal fun leave() {
        val row = lastRow
        if (row == null || runCatching { row.requestFocus() }.isFailure) runCatching { list.requestFocus() }
        inside = false
    }
}

@Composable
fun rememberListPanel() = remember { ListPanelState() }

/**
 * Help that the panel shows instead of the focused row's while focus is above the list (Joey 2026-11-12, F5): the tab
 * in use while the tab row has focus, the focused place while the top bar has it. Null: the row's own help.
 */
val LocalPanelHelp = androidx.compose.runtime.compositionLocalOf<PanelInfo?> { null }

/** The list a row is in, so the row can say it has focus ([ListPanelState.lastRow]); null in popups and the panel. */
val LocalListPanel = androidx.compose.runtime.compositionLocalOf<ListPanelState?> { null }

/**
 * A Settings-type page as one list with a panel beside it (approved 2026-11-11: every Settings tab, Game settings,
 * Controls with Hotkeys, Touch controls; Google TV's own settings pattern): the rows in one column, Down goes through
 * all of them; the panel on the right follows the focus at once with the row's help and its choices, the one in use
 * ticked. Inside the panel Up / Down move, A picks (and goes back to the row), ◀ or B goes back to the row.
 * On a narrow screen ([com.joeysretro.joey64.launcher.layout.ScreenLayout.singleColumnSettings], 4:3 and the Thor's
 * bottom screen) there's no panel: the list alone with the help line under it, and A opens the popup as before.
 * [hints] are the page's own; the panel adds "▶ Choices" for a row with choices and has its own while inside.
 */
@Composable
fun ListPanel(state: ListPanelState, info: PanelInfo, hints: List<Hint>, onHints: (List<Hint>) -> Unit, modifier: Modifier = Modifier,
              list: @Composable ColumnScope.() -> Unit) {
    val wide = !com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings
    state.wide = wide
    state.info = info
    if (!wide && state.inside) state.inside = false
    val inside = state.inside
    val shownInfo = LocalPanelHelp.current ?: info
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
    LaunchedEffect(inside, hints, wide, info.pickable, state.focusedChoice, info.insideHints, info.enterLabel) {
        onHints(when {
            inside -> info.insideHints?.invoke(state.focusedChoice) ?: listOf(Hint("A", "Pick"), Hint("◀", "Back to the list"), Hint("B", "Back"))
            wide && info.pickable && hints.none { it.key == "◀▶" } -> hints.take(1) + Hint("▶", info.enterLabel) + hints.drop(1)
            else -> hints
        })
    }
    if (!wide) {
        Column(modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxWidth().then(tracked).focusRequester(state.list).focusRestorer().focusGroup()
                .verticalScroll(listScroll)) { androidx.compose.runtime.CompositionLocalProvider(LocalListPanel provides state) { list() } }
            Spacer(Modifier.height(6.dp))
            DescriptionLine(shownInfo.title, shownInfo.help)
        }
        return
    }
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(0.56f).fillMaxHeight().then(tracked)
            .onPreviewKeyEvent { e ->
                // ▶ on a row with choices goes into them; rows that step with ◀ ▶ have none, so their own handler gets it.
                val n = e.nativeKeyEvent
                if (n.keyCode != KeyEvent.KEYCODE_DPAD_RIGHT || state.inside) return@onPreviewKeyEvent false
                if (n.action == KeyEvent.ACTION_DOWN) state.enter() else info.pickable
            }
            .focusRequester(state.list).focusRestorer().focusGroup()
            .verticalScroll(listScroll)) { androidx.compose.runtime.CompositionLocalProvider(LocalListPanel provides state) { list() } }
        // Its top lines up with the list's first section label, a gap under a chip row above (Joey 2026-11-26: on Controls
        // the panel ran up into the Auto map / Touch controls chips).
        Panel(state, shownInfo, Modifier.weight(0.44f).fillMaxHeight().padding(top = 8.dp, bottom = 6.dp))
    }
}

@Composable
private fun Panel(state: ListPanelState, info: PanelInfo, modifier: Modifier) {
    val c = JoeyTheme.colors
    val inside = state.inside
    val shown = info.choices
    Column(modifier
        .background(c.surface, RoundedCornerShape(10.dp))
        .onPreviewKeyEvent { e ->
            val n = e.nativeKeyEvent
            if (!state.inside) return@onPreviewKeyEvent false
            if (n.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || n.keyCode == KeyEvent.KEYCODE_BACK) {
                if (n.action == KeyEvent.ACTION_DOWN) state.leave()
                true
            } else false
        }
        .focusGroup()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 6.dp, vertical = 10.dp)) {
        Text(info.title, style = JoeyTheme.type.popupTitle, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH))
        if (info.help.isNotEmpty()) Text(info.help, style = JoeyTheme.type.note, color = c.textDim,
            modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 2.dp, bottom = 8.dp))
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
            ch.section?.let { Text(it.uppercase(), style = JoeyTheme.type.small, color = c.textDim, maxLines = 1,
                modifier = Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH).padding(top = 8.dp, bottom = 2.dp)) }
            JoeyRow(ch.label,
                Modifier
                    .landFocus(state.landing, enabled = inside && i == firstAt)
                    .focusProperties {
                        canFocus = inside
                        if (i == 0 && noteAction == null) up = FocusRequester.Cancel
                        if (i == shown.lastIndex) down = FocusRequester.Cancel
                    },
                detail = ch.detail, detailWarn = ch.detailWarn, enabled = ch.enabled, experimental = ch.experimental, lock = ch.lock,
                onFocused = { if (it) state.focusedChoice = i },
                trailing = if (ch.on) { _ -> com.joeysretro.joey64.launcher.screens.PickerTick() }
                    else ch.value?.let { v -> { _ -> Text(v, style = JoeyTheme.type.small, color = c.textDim, maxLines = 1) } }) {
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
