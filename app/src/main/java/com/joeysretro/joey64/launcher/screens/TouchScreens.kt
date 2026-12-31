package com.joeysretro.joey64.launcher.screens

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.clickable
import com.joeysretro.joey64.launcher.components.joeyFill
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.components.numberKeys
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import com.joeysretro.joey64.controls.Macro
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PageChip
import com.joeysretro.joey64.launcher.components.PageHeader
import com.joeysretro.joey64.launcher.components.PopupDivider
import com.joeysretro.joey64.launcher.components.PopupNote
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.coverSelection
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.components.pressable
import com.joeysretro.joey64.launcher.components.rememberFocusState
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.controls.HotkeyAction
import com.joeysretro.joey64.touch.Placed
import com.joeysretro.joey64.touch.TouchActions
import com.joeysretro.joey64.touch.TouchColour
import com.joeysretro.joey64.touch.TouchColours
import com.joeysretro.joey64.touch.TouchControl
import com.joeysretro.joey64.touch.TouchDraw
import com.joeysretro.joey64.touch.TouchDraw.Companion.touchIcon
import com.joeysretro.joey64.touch.TouchEditMarks
import com.joeysretro.joey64.touch.TouchKind
import com.joeysretro.joey64.touch.TouchLayouts
import com.joeysretro.joey64.touch.TouchMath
import com.joeysretro.joey64.touch.TouchSettings
import com.joeysretro.joey64.touch.TouchShows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * Touch controls (mockup 2026-11-09, scratchpad build_touch3.py / touch3_mock.png):
 * the Controls › Touch tab (screen 8), its popups (screen 9), and the layout editor (screens 3-6).
 */

/** The page's rows (screen 8). [changed]: a game's rows that differ from All games (the yellow dot). */
@Composable
internal fun TouchControlsPage(
    t: TouchSettings,
    showPageSize: Boolean,
    displayedSize: com.joeysretro.joey64.touch.PortraitSize,
    player1: PlayerSetup,
    nav: PageNav,
    changed: Set<String>,
    extrasChanged: Set<String>,
    focused: String,
    onFocused: (String) -> Unit,
    onEdit: (portrait: Boolean) -> Unit,
    onPopup: (String) -> Unit,
    onSet: (TouchSettings) -> Unit,
    hints: List<Hint>,
    onHints: (List<Hint>) -> Unit,
    modifier: Modifier = Modifier,
    /** Global: the games with their own setting of the focused row. */
    own: com.joeysretro.joey64.launcher.gamesettings.OwnLine? = null,
) {
    // One list with the panel beside it (2026-11-11): the focused row's help and what it's set to.
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val words = rememberWords()
    val (title, help) = touchRowHelp(words, focused)
    val now = when (focused) {
        TouchSettings.ROW_PAGE -> stringResource(displayedSize.label)
        TouchSettings.ROW_SHOW -> stringResource(t.show.label); TouchSettings.ROW_HIDE -> TouchSettings.hideLabel(words, t.hideAfter)
        TouchSettings.ROW_COLOURS -> stringResource(t.colours.label)
        TouchSettings.ROW_STICK -> stringResource(t.stick.label); TouchSettings.ROW_OPACITY -> "${t.opacity}%"; TouchSettings.ROW_SENS -> "${t.sensitivity}%"
        TouchSettings.ROW_DEAD -> "${t.deadZone}%"; TouchSettings.ROW_FULL -> "${t.fullAt}%"; else -> null
    }
    val info = com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOfNotNull(now?.let { words.get(R.string.touch_panel_now) to it }))
    Column(modifier) {
        com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, Modifier.weight(1f), own = own) {
            ForGameRow(nav, focused, onFocused)
            val on = stringResource(R.string.common_on)
            val off = stringResource(R.string.common_off)
            val edit = stringResource(R.string.touch_value_edit) + "  ›"
            SectionLabel(stringResource(R.string.touch_section_showing))
            TRow(stringResource(R.string.touch_row_show), TouchSettings.ROW_SHOW, stringResource(t.show.label) + "  ›", focused, changed, onFocused) { onPopup(TouchSettings.ROW_SHOW) }
            TNumberRow(stringResource(R.string.touch_row_opacity), TouchSettings.ROW_OPACITY, t.opacity, TouchSettings.OPACITY_RANGE, focused, changed, onFocused) { onSet(t.copy(opacity = it)) }
            TRow(stringResource(R.string.touch_row_colours), TouchSettings.ROW_COLOURS, stringResource(t.colours.label) + "  ›", focused, changed, onFocused, isNew = true) { onPopup(TouchSettings.ROW_COLOURS) }
            TRow(stringResource(R.string.touch_row_haptics), TouchSettings.ROW_HAPTICS, if (t.haptics) on else off, focused, changed, onFocused) { onSet(t.copy(haptics = !t.haptics)) }
            TRow(stringResource(R.string.touch_row_hide), TouchSettings.ROW_HIDE, TouchSettings.hideLabel(words, t.hideAfter) + "  ›", focused, changed, onFocused) { onPopup(TouchSettings.ROW_HIDE) }
            SectionLabel(stringResource(R.string.touch_section_layouts))
            TRow(stringResource(R.string.touch_preset_land), "tPresetLand", stringResource(t.preset(false).label) + "  ›", focused, changed, onFocused) { onPopup("tPresetLand") }
            TRow(stringResource(R.string.touch_preset_port), "tPresetPort", stringResource(t.preset(true).label) + "  ›", focused, changed, onFocused) { onPopup("tPresetPort") }
            TRow(stringResource(R.string.touch_row_landscape), TouchSettings.ROW_LANDSCAPE, edit, focused, changed, onFocused) { onEdit(false) }
            TRow(stringResource(R.string.touch_row_portrait), TouchSettings.ROW_PORTRAIT, edit, focused, changed, onFocused) { onEdit(true) }
            if (showPageSize) TRow(stringResource(R.string.touch_row_page_size), TouchSettings.ROW_PAGE,
                stringResource(displayedSize.label) + "  ›", focused, changed, onFocused) { onPopup(TouchSettings.ROW_PAGE) }
            TRow(stringResource(R.string.touch_row_reset_layouts), "tResetLayouts", null, focused, changed, onFocused) { onPopup("tResetLayouts") }
            SectionLabel(stringResource(R.string.touch_section_stick))
            TRow(stringResource(R.string.touch_row_stick), TouchSettings.ROW_STICK, stringResource(t.stick.label) + "  ›", focused, changed, onFocused) { onPopup(TouchSettings.ROW_STICK) }
            TNumberRow(stringResource(R.string.touch_row_sensitivity), TouchSettings.ROW_SENS, t.sensitivity, TouchSettings.SENS_RANGE, focused, changed, onFocused) { onSet(t.copy(sensitivity = it)) }
            TNumberRow(stringResource(R.string.touch_row_dead_zone), TouchSettings.ROW_DEAD, t.deadZone, TouchSettings.DEAD_RANGE, focused, changed, onFocused) { onSet(t.copy(deadZone = it)) }
            TNumberRow(stringResource(R.string.touch_row_full_speed), TouchSettings.ROW_FULL, t.fullAt, TouchSettings.FULL_RANGE, focused, changed, onFocused) { onSet(t.copy(fullAt = it)) }
            SectionLabel(stringResource(R.string.touch_section_buttons))
            TRow(stringResource(R.string.touch_row_slide), TouchSettings.ROW_SLIDE, if (t.slide) on else off, focused, changed, onFocused) { onSet(t.copy(slide = !t.slide)) }
            // Player 1's own Controls rows, shared with the controller (mockup screen 8's note).
            TRow(stringResource(R.string.touch_row_tap), "Tap", com.joeysretro.joey64.controls.latchLabel(words, player1.latch) + "  ›", focused, extrasChanged, onFocused) { onPopup("Tap") }
            TRow(stringResource(R.string.touch_row_macros), "Macros", when (player1.macros.size) { 0 -> stringResource(R.string.touch_macros_none)
                else -> pluralStringResource(R.plurals.touch_macros_count, player1.macros.size, player1.macros.size) } + "  ›",
                focused, extrasChanged, onFocused) { onPopup("Macros") }
        }
    }
}

/** The touch page's panel title and help (list + panel, 2026-11-11). */
private fun touchRowHelp(words: Words, row: String): Pair<String, String> = when (row) {
    TouchSettings.ROW_SHOW -> R.string.touch_row_show to R.string.touch_help_show
    TouchSettings.ROW_OPACITY -> R.string.touch_row_opacity to R.string.touch_help_opacity
    TouchSettings.ROW_COLOURS -> R.string.touch_row_colours to R.string.touch_help_colours
    TouchSettings.ROW_HAPTICS -> R.string.touch_row_haptics to R.string.touch_help_haptics
    TouchSettings.ROW_HIDE -> R.string.touch_row_hide to R.string.touch_help_hide
    "tPresetLand" -> R.string.touch_preset_land to R.string.touch_preset_help
    "tPresetPort" -> R.string.touch_preset_port to R.string.touch_preset_help
    TouchSettings.ROW_LANDSCAPE -> R.string.touch_row_landscape to R.string.touch_help_landscape
    TouchSettings.ROW_PAGE -> R.string.touch_row_page_size to R.string.touch_help_page_size
    TouchSettings.ROW_PORTRAIT -> R.string.touch_row_portrait to R.string.touch_help_portrait
    "tResetLayouts" -> R.string.touch_row_reset_layouts to R.string.touch_help_reset_layouts
    TouchSettings.ROW_STICK -> R.string.touch_row_stick to R.string.touch_help_stick
    TouchSettings.ROW_SENS -> R.string.touch_row_sensitivity to R.string.touch_help_sensitivity
    TouchSettings.ROW_DEAD -> R.string.touch_row_dead_zone to R.string.touch_help_dead_zone
    TouchSettings.ROW_FULL -> R.string.touch_row_full_speed to R.string.touch_help_full_speed
    TouchSettings.ROW_SLIDE -> R.string.touch_row_slide to R.string.touch_help_slide
    "Tap" -> R.string.touch_row_tap to R.string.touch_help_tap
    "Macros" -> R.string.touch_row_macros to R.string.touch_help_macros
    PageNav.FOR -> R.string.settings_for to R.string.touch_help_global_or_game
    "tChipEdit" -> R.string.touch_row_edit_layout to R.string.touch_help_edit_layout
    else -> R.string.touch_title to null
}.let { (t, h) -> words.get(t) to (h?.let { words.get(it) } ?: "") }

@Composable
private fun ColumnScope.TRow(label: String, key: String, value: String?, focused: String, changed: Set<String>, onFocused: (String) -> Unit, isNew: Boolean = false, onClick: () -> Unit) {
    JoeyRow(label, Modifier.initialFocus(focused == key), value = value, sideways = true, dot = key in changed,
        wrapLabel = key == TouchSettings.ROW_PAGE, isNew = isNew,
        onFocused = { if (it) onFocused(key) }, onClick = onClick)
}

@Composable
private fun ColumnScope.TNumberRow(label: String, key: String, value: Int, range: IntRange, focused: String, changed: Set<String>, onFocused: (String) -> Unit, onSet: (Int) -> Unit) =
    com.joeysretro.joey64.launcher.components.NumberRow(label, value, range, "$value%", Modifier.initialFocus(focused == key), dot = key in changed,
        onFocused = { if (it) onFocused(key) }, onSet = onSet)

/** The page's hints (screen 8): A Change, X Reset to default (a game: Use All games; it was Y until queue 39), Start Reset page, B Back. */
@Composable
internal fun touchPageHints(focused: String, game: Boolean, changed: Boolean, backLabel: String): List<Hint> {
    val useGlobal = stringResource(R.string.hint_use_global)
    val change = stringResource(R.string.hint_change)
    val select = stringResource(R.string.hint_select)
    val resetPage = Hint("Start", stringResource(R.string.touch_hint_reset_page))
    // Offered only when it would change something.
    val y = if (!changed) null else Hint("X", if (game) useGlobal else stringResource(R.string.hint_reset_to_default))
    return when (focused) {
        PageNav.FOR -> listOf(Hint("A", change), Hint("B", backLabel))
        "tChipEdit", "tabs" -> listOf(Hint("A", select), Hint("B", backLabel))
        TouchSettings.ROW_OPACITY, TouchSettings.ROW_SENS, TouchSettings.ROW_DEAD, TouchSettings.ROW_FULL ->
            listOfNotNull(Hint("◀▶", change), y, resetPage, Hint("B", backLabel))
        "tResetLayouts" -> listOf(Hint("A", select), resetPage, Hint("B", backLabel))
        TouchSettings.ROW_LANDSCAPE, TouchSettings.ROW_PORTRAIT -> listOfNotNull(Hint("A", stringResource(R.string.touch_hint_edit)), y, resetPage, Hint("B", backLabel))
        "Tap", "Macros" -> listOfNotNull(Hint("A", change), if (game && changed) Hint("X", useGlobal) else null, resetPage, Hint("B", backLabel))
        else -> listOfNotNull(Hint("A", change), y, resetPage, Hint("B", backLabel))
    }
}

// ---- the layout editor (screens 3-6) ----

/**
 * Edit touch controls: the layout for [portrait] over the game (in game: the paused picture, behind a dim;
 * in the launcher: the newest screenshot where the game would be). Drag to move, pinch to resize; the picked
 * control gets the sheet. A portrait layout edited on a landscape screen (or the other way) is drawn in a
 * screen-shaped frame of the other shape. B or Done keeps the changes.
 */
@Composable
internal fun TouchEditor(
    portrait: Boolean,
    start: TouchSettings,
    resetTo: TouchSettings,
    opacity: Int,
    colours: TouchColours,
    macros: List<Macro>,
    inGame: Boolean,
    macrosPopup: @Composable (onClose: () -> Unit) -> Unit,
    onDone: (List<TouchControl>?, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val c = JoeyTheme.colors
    var stored by remember { mutableStateOf<List<TouchControl>?>(null) }
    var reset by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var selected by remember { mutableIntStateOf(-1) }
    var grid by remember { mutableStateOf(true) }
    var adding by remember { mutableStateOf(false) }
    var macroPick by remember { mutableStateOf(false) }
    var actionPick by remember { mutableStateOf(false) }
    val words = rememberWords()
    var makingMacro by remember { mutableStateOf(false) }
    val draw = remember { TouchDraw(context) }
    // In game the paused frame (the Controls page is under this window, not the game); in the launcher the newest screenshot.
    val shot by produceState<ImageBitmap?>(null) { value = withContext(Dispatchers.IO) { if (inGame) pausedFrame() else stockShot(context) } }
    val done by rememberUpdatedState {
        if (stored != null && start.hasCustom(portrait) &&
            (reset || start.preset(portrait) != com.joeysretro.joey64.touch.TouchPreset.Custom)) confirm = true
        else onDone(stored, reset)
    }

    if (confirm) {
        ChoicePopup(stringResource(R.string.touch_replace_title), stringResource(R.string.touch_replace_info),
            listOf(Choice(stringResource(R.string.touch_replace_keep), null, true),
                Choice(stringResource(R.string.touch_replace_save), null, false)),
            { confirm = false }) { if (it == 0) onDone(null, false) else onDone(stored, reset) }
        return
    }
    JoeyDialog(onDismiss = { done() }, hints = emptyList(), bare = true) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val density = LocalDensity.current
            val ww = with(density) { maxWidth.toPx() }
            val wh = with(density) { maxHeight.toPx() }
            // The screen being laid out: the window, or a frame of the other shape inside it.
            val windowPortrait = wh >= ww
            val (aw, ah) = when {
                portrait == windowPortrait -> ww to wh
                portrait -> wh * wh / ww to wh
                else -> ww to ww * ww / wh
            }
            val ox = (ww - aw) / 2; val oy = (wh - ah) / 2
            val u = TouchLayouts.unit(aw, ah, portrait)
            val list = remember(stored, reset, aw, ah) {
                stored ?: (if (reset) resetTo else start).resolved(portrait, aw, ah)
            }
            val listNow by rememberUpdatedState(list)
            fun placed(i: Int): Placed = TouchLayouts.place(listNow[i], aw, ah, portrait)
            fun set(i: Int, ctl: TouchControl) { stored = listNow.toMutableList().also { it[i] = ctl } }

            Box(Modifier.offset { IntOffset(ox.roundToInt(), oy.roundToInt()) }.size(with(density) { aw.toDp() }, with(density) { ah.toDp() })) {
                // The game where it would be: 4:3, full height in landscape, at the top in portrait (mockup screen 6).
                shot?.let { img ->
                    val gw = if (portrait) aw else minOf(aw, ah * 4f / 3f); val gh = gw * 3f / 4f
                    val gy = when {
                        !portrait -> (ah - gh) / 2
                        (if (reset) resetTo else start).preset(true) != com.joeysretro.joey64.touch.TouchPreset.Automatic -> ah * .048f
                        else -> ah * TouchLayouts.gameTop(aw, ah) / 1000f
                    }
                    Image(img, null, Modifier.offset { IntOffset(((aw - gw) / 2).roundToInt(), gy.roundToInt()) }
                        .size(with(density) { gw.toDp() }, with(density) { gh.toDp() }), contentScale = ContentScale.FillBounds)
                }
                Box(Modifier.fillMaxSize().background(c.scrim))
                Canvas(Modifier.fillMaxSize().pointerInput(portrait, aw, ah) {
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false)
                        val l = listNow
                        var hit = -1; var best = Float.MAX_VALUE
                        l.indices.forEach { i ->
                            val p = TouchLayouts.place(l[i], aw, ah, portrait)
                            val d = TouchMath.distance(p, first.position.x, first.position.y)
                            if (d <= 12 * u && d <= best) { best = d; hit = i }
                        }
                        selected = hit
                        if (hit < 0) return@awaitEachGesture
                        val p0 = placed(hit)
                        val size0 = l[hit].size
                        var pinch0 = 0f
                        var dragging = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val down = ev.changes.filter { it.pressed }
                            if (down.isEmpty()) break
                            if (down.size >= 2) {
                                val d = hypot(down[0].position.x - down[1].position.x, down[0].position.y - down[1].position.y)
                                if (pinch0 == 0f) pinch0 = d
                                else set(hit, listNow[hit].copy(size = (size0 * d / pinch0).roundToInt()
                                    .coerceIn(TouchLayouts.SIZE_MIN, TouchLayouts.SIZE_MAX)))
                            } else if (pinch0 == 0f) {
                                val f = down.firstOrNull { it.id == first.id } ?: down[0]
                                val dx = f.position.x - first.position.x; val dy = f.position.y - first.position.y
                                if (!dragging) dragging = hypot(dx, dy) > viewConfiguration.touchSlop
                                if (dragging) set(hit, TouchLayouts.moveTo(listNow[hit], p0.cx + dx, p0.cy + dy,
                                    aw, ah, portrait, if (grid) TouchLayouts.GRID else 0f))
                            }
                            ev.changes.forEach { it.consume() }
                        }
                    }
                }) {
                    drawIntoCanvas { draw.draw(it.nativeCanvas, list, size.width, size.height, portrait, opacity, colours, marks = TouchEditMarks(selected, grid)) }
                }
            }

            // The bar along the top: Add, Grid, Reset, Done. 9 / 10 dp round the buttons keep the focus outline (light mode's
            // ring reaches 8 dp out) inside the bar; at 5 / 6 it ran over the bar's edge onto the game (2026-12-14).
            // On a small screen or with large text the buttons go under the title, all of them in view.
            var barHeight by remember { mutableIntStateOf(0) }
            androidx.compose.foundation.layout.FlowRow(Modifier.align(Alignment.TopCenter).padding(top = 10.dp, start = 8.dp, end = 8.dp).onSizeChanged { barHeight = it.height }
                .background(c.surface, RoundedCornerShape(14.dp))
                .border(1.5.dp, c.border, RoundedCornerShape(14.dp)).padding(start = 16.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                itemVerticalAlignment = Alignment.CenterVertically, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.touch_editor_title), style = JoeyTheme.type.popupTitle, color = c.text, modifier = Modifier.padding(end = 20.dp))
                androidx.compose.foundation.layout.FlowRow(itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BarButton(stringResource(R.string.touch_editor_add)) { adding = true }
                    BarButton(stringResource(R.string.touch_editor_grid), on = grid) { grid = !grid }
                    BarButton(stringResource(R.string.touch_editor_reset)) { stored = null; reset = true; selected = -1 }
                    BarButton(stringResource(R.string.touch_editor_done), primary = true, modifier = Modifier.initialFocus()) { done() }
                }
            }

            // The sheet for the picked control; above the bar's line when the control is low in the middle.
            val sel = selected.takeIf { it in list.indices }
            var sheetHeight by remember { mutableIntStateOf(0) }
            if (sel != null) {
                val p = placed(sel)
                // Up under the bar only when the sheet would cover the picked control.
                val half = minOf(with(density) { 460.dp.toPx() }, ww) / 2
                val low = p.cy + p.h / 2 + oy > wh - maxOf(sheetHeight + with(density) { 14.dp.toPx() }, with(density) { 190.dp.toPx() }) && kotlin.math.abs(p.cx + ox - ww / 2) < half + p.w / 2
                Box(Modifier.align(if (low) Alignment.TopCenter else Alignment.BottomCenter).padding(top = if (low) with(density) { barHeight.toDp() } + 16.dp else 0.dp, bottom = 14.dp)) {
                    ControlSheet(list[sel], opacity, colours, Modifier.onSizeChanged { sheetHeight = it.height },
                        onShows = { set(sel, list[sel].showing(it, words.get(list[sel].hotkey?.label ?: list[sel].kind.label))) },
                        onSize = { set(sel, list[sel].copy(size = it)) },
                        onOpacity = { set(sel, list[sel].copy(opacity = it)) },
                        // The colour the set gives it is none of its own: it goes along when the set changes.
                        onColour = { set(sel, list[sel].copy(colour = it.takeIf { c -> c != colours.of(list[sel].kind) })) },
                        onHide = { set(sel, list[sel].copy(hidden = !list[sel].hidden)) },
                        onSameSize = { val s = list[sel].size; stored = list.map { it.copy(size = s) } })
                }
            }

            if (adding) AddControlPopup(onDismiss = { adding = false }) { kind ->
                adding = false
                if (kind == TouchKind.Macro) { macroPick = true; return@AddControlPopup }
                if (kind == TouchKind.Action) { actionPick = true; return@AddControlPopup }
                val have = list.indexOfFirst { it.kind == kind }
                if (have >= 0) { set(have, list[have].copy(hidden = false)); selected = have }
                else { stored = list + TouchLayouts.newControl(kind, aw, ah, portrait); selected = list.size }
            }
            if (actionPick) ActionButtonPopup(onDismiss = { actionPick = false; adding = true }) { a ->
                actionPick = false
                val have = list.indexOfFirst { it.kind == TouchKind.Action && it.action == a }
                if (have >= 0) { set(have, list[have].copy(hidden = false)); selected = have }
                else { stored = list + TouchLayouts.newControl(TouchKind.Action, aw, ah, portrait, action = a); selected = list.size }
            }
            if (macroPick) MacroButtonPopup(macros, onDismiss = { macroPick = false }, onMake = { makingMacro = true }) { m ->
                macroPick = false
                val have = list.indexOfFirst { it.kind == TouchKind.Macro && it.macro == m.name }
                if (have >= 0) { set(have, list[have].copy(hidden = false)); selected = have }
                else { stored = list + TouchLayouts.newControl(TouchKind.Macro, aw, ah, portrait, m.name); selected = list.size }
            }
            if (makingMacro) macrosPopup { makingMacro = false }
        }
    }
}

/** The bar's buttons (mockup screen 3): Done in yellow, Grid's word yellow while the grid is on. */
@Composable
private fun BarButton(text: String, primary: Boolean = false, on: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    Box(modifier.coverSelection(focused, corner = 9.dp).joeyFill(if (primary) c.accent else c.chip, RoundedCornerShape(9.dp))
        .pressable(source, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(text, style = JoeyTheme.type.rowValue, color = when { primary -> c.navy; on -> c.accentText; else -> c.text })
    }
}

/** The picked control's sheet (screen 3): Shows for a button with an icon, Size, Opacity, Colour, Hide, Same size for all. */
@Composable
private fun ControlSheet(ctl: TouchControl, pageOpacity: Int, colours: TouchColours, modifier: Modifier, onShows: (TouchShows) -> Unit, onSize: (Int) -> Unit, onOpacity: (Int) -> Unit, onColour: (TouchColour) -> Unit, onHide: () -> Unit, onSameSize: () -> Unit) {
    val c = JoeyTheme.colors
    Column(modifier.widthIn(max = 460.dp).fillMaxWidth().background(c.surface, RoundedCornerShape(12.dp))
        .border(1.5.dp, c.border, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ctl.title(rememberWords()), style = JoeyTheme.type.popupTitle, color = c.text)
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.touch_sheet_drag), style = JoeyTheme.type.note, color = c.textDim)
        }
        ctl.face?.let { now ->
            val other = if (now == TouchShows.Icon) TouchShows.Name else TouchShows.Icon
            SheetChoice(stringResource(R.string.touch_sheet_shows), stringResource(if (now == TouchShows.Icon) R.string.touch_shows_icon else R.string.touch_shows_name)) { onShows(other) }
        }
        SheetSlider(stringResource(R.string.touch_sheet_size), ctl.size, TouchLayouts.SIZE_MIN, TouchLayouts.SIZE_MAX, onSize)
        SheetSlider(stringResource(R.string.touch_sheet_opacity), ctl.opacity ?: pageOpacity, 10, 100, onOpacity)
        SheetColours(ctl.colour ?: colours.of(ctl.kind), onColour)
        Row(Modifier.padding(start = 70.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BarButton(stringResource(if (ctl.hidden) R.string.touch_sheet_show else R.string.touch_sheet_hide), onClick = onHide)
            BarButton(stringResource(R.string.touch_sheet_same_size), onClick = onSameSize)
        }
    }
}

/** A choice of two in the sheet: a tap or A gives the other. */
@Composable
private fun SheetChoice(label: String, value: String, onOther: () -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    val other by rememberUpdatedState(onOther)
    Row(Modifier.padding(top = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = JoeyTheme.type.rowValue, color = c.textSecondary, modifier = Modifier.width(70.dp))
        Box(Modifier.coverSelection(focused, corner = 6.dp).pressable(source) { other() }.padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(value, style = JoeyTheme.type.rowValue, color = c.text)
        }
    }
}

/** Colour in the sheet: ◀ ▶ step through the colours when it has focus, A takes the next, a tap picks one. */
@Composable
private fun SheetColours(now: TouchColour, onPick: (TouchColour) -> Unit) {
    val c = JoeyTheme.colors
    val words = rememberWords()
    val (source, focused) = rememberFocusState()
    val all = TouchColour.entries
    val pick by rememberUpdatedState(onPick)
    Column(Modifier.padding(top = 6.dp).fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.touch_sheet_colour), style = JoeyTheme.type.rowValue, color = c.textSecondary)
            Spacer(Modifier.width(8.dp))
            com.joeysretro.joey64.launcher.components.NewTag(gap = 0.dp)
            Spacer(Modifier.weight(1f))
            Text(words.get(now.label), style = JoeyTheme.type.rowValue, color = c.text)
        }
        Row(Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp).fillMaxWidth().coverSelection(focused, corner = 6.dp).numberKeys(now.ordinal, all.indices) { pick(all[it]) }
            .pressable(source) { pick(all[(now.ordinal + 1) % all.size]) }) {
            // One stop for the D-pad, the row; a tap picks its colour.
            for (col in all) Box(Modifier.weight(1f).height(38.dp).focusProperties { canFocus = false }.clickable(interactionSource = null, indication = null) { pick(col) }
                .semantics { contentDescription = words.get(col.label); this.selected = col == now }, contentAlignment = Alignment.Center) {
                if (col == now) Box(Modifier.size(28.dp).border(2.dp, c.value, CircleShape))
                Box(Modifier.size(20.dp).background(Color(col.argb), CircleShape).border(1.dp, c.textDim, CircleShape))
            }
        }
    }
}

/** A number in the sheet: its bar dragged or tapped, ◀ ▶ when it has focus, A or a tap on the number types it. */
@Composable
private fun SheetSlider(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    val c = JoeyTheme.colors
    val (source, focused) = rememberFocusState()
    var typing by remember { mutableStateOf(false) }
    Row(Modifier.padding(top = 6.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = JoeyTheme.type.rowValue, color = c.textSecondary, modifier = Modifier.width(70.dp))
        Box(Modifier.weight(1f).coverSelection(focused, corner = 6.dp).numberKeys(value, min..max, onSet = onChange).pressable(source) { typing = true }.padding(vertical = 2.dp)) {
            com.joeysretro.joey64.launcher.components.NumberBar(value, min..max, onSet = onChange)
        }
        Text("$value%", style = JoeyTheme.type.rowValue, color = c.text, modifier = Modifier.clickable { typing = true }.width(62.dp).padding(start = 10.dp, top = 6.dp, bottom = 6.dp))
    }
    if (typing) com.joeysretro.joey64.launcher.components.NumberPad(label, value, min..max, 0, "%", onDismiss = { typing = false }) { typing = false; onChange(it) }
}

/** Add a control (screen 4). */
@Composable
private fun AddControlPopup(onDismiss: () -> Unit, onPick: (TouchKind) -> Unit) {
    var more by remember { mutableStateOf(false) } // Another action opens its own list
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(if (more) R.string.hint_select else R.string.touch_hint_add)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.touch_add_title), stringResource(R.string.touch_add_subtitle))
            JoeyRow(stringResource(R.string.touch_kind_dpad), Modifier.initialFocus(), detail = stringResource(R.string.touch_add_dpad_detail)) { onPick(TouchKind.DPad) }
            JoeyRow(stringResource(R.string.touch_kind_fast_forward), detail = stringResource(R.string.touch_add_fast_forward_detail)) { onPick(TouchKind.FastForward) }
            JoeyRow(stringResource(R.string.touch_kind_save_state), detail = stringResource(R.string.touch_add_save_state_detail)) { onPick(TouchKind.SaveState) }
            JoeyRow(stringResource(R.string.touch_kind_load_state), detail = stringResource(R.string.touch_add_load_state_detail)) { onPick(TouchKind.LoadState) }
            JoeyRow(stringResource(R.string.touch_kind_screenshot)) { onPick(TouchKind.Screenshot) }
            JoeyRow(stringResource(R.string.touch_kind_macro), detail = stringResource(R.string.touch_add_macro_detail)) { onPick(TouchKind.Macro) }
            JoeyRow(stringResource(R.string.touch_kind_action), value = "›", detail = stringResource(R.string.touch_add_action_detail), onFocused = { more = it }) { onPick(TouchKind.Action) }
        }
    }
}

/** Another action (touch-actions mockup 2026-12-26, screens 2 and 3): the hotkeys' groups and names, each with its button's icon. */
@Composable
private fun ActionButtonPopup(onDismiss: () -> Unit, onPick: (HotkeyAction) -> Unit) {
    val c = JoeyTheme.colors
    val across = if (com.joeysretro.joey64.launcher.layout.LocalScreenLayout.current.singleColumnSettings) 1 else 2
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.touch_hint_add)), Hint("B", stringResource(R.string.hint_back))), width = 600.dp) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.touch_kind_action), stringResource(R.string.touch_action_subtitle))
            TouchActions.groups.forEachIndexed { g, (label, actions) ->
                com.joeysretro.joey64.launcher.components.SectionLabel(stringResource(label))
                val visible = if (com.joeysretro.joey64.video.Hdr.active == null) actions - HotkeyAction.HdrToggle else actions
                visible.chunked(across).forEachIndexed { r, row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEachIndexed { i, a ->
                            Box(Modifier.weight(1f)) {
                                JoeyRow(stringResource(a.label), if (g == 0 && r == 0 && i == 0) Modifier.initialFocus() else Modifier,
                                    detail = if (TouchActions.held(a)) stringResource(R.string.touch_action_hold) else null, sideways = across > 1,
                                    leading = a.touchIcon?.let { id -> { _ -> androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(id), null,
                                        tint = c.gold, modifier = Modifier.padding(end = 10.dp).size(18.dp)) } }) { onPick(a) }
                            }
                        }
                        repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Macro button (screen 5): Player 1's macros, then Make a macro (Controls › Macros). */
@Composable
private fun MacroButtonPopup(macros: List<Macro>, onDismiss: () -> Unit, onMake: () -> Unit, onPick: (Macro) -> Unit) {
    val words = rememberWords()
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            PopupTitle(stringResource(R.string.touch_macro_title), stringResource(R.string.touch_macro_subtitle))
            if (macros.isEmpty()) PopupNote(stringResource(R.string.touch_macro_none))
            macros.forEachIndexed { i, m ->
                JoeyRow(m.name, if (i == 0) Modifier.initialFocus() else Modifier, detail = m.summary(words)) { onPick(m) }
            }
            if (macros.isNotEmpty()) PopupDivider()
            JoeyRow(stringResource(R.string.touch_macro_make), if (macros.isEmpty()) Modifier.initialFocus() else Modifier,
                value = stringResource(R.string.touch_macro_make_value) + "  ›") { onMake() }
        }
    }
}

/** The frame the paused game shows (both renderers; null when it can't be read). */
private fun pausedFrame(): ImageBitmap? = try {
    com.joeysretro.joey64.NativeBridge.captureFrame(1000)?.let { cap ->
        val (w, h) = com.joeysretro.joey64.states.FramePicture.size(cap) ?: return@let null
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(cap, 8, cap.size - 8))
        bmp.asImageBitmap()
    }
} catch (e: Exception) { null }

/** The editor's game picture in the launcher: its own stock picture (Super Smash Bros., [stockPicture]; null: none). */
private fun stockShot(context: android.content.Context): ImageBitmap? = stockPicture(context, "touch")?.asImageBitmap()
