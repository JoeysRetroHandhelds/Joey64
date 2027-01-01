package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.joeyFill
import com.joeysretro.joey64.launcher.components.TwoColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.joeysretro.joey64.achievements.RaOptions
import com.joeysretro.joey64.achievements.RaSettings
import com.joeysretro.joey64.launcher.components.DescriptionLine
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.JoeyDialog
import com.joeysretro.joey64.launcher.components.JoeyRow
import com.joeysretro.joey64.launcher.components.PopupTitle
import com.joeysretro.joey64.launcher.components.SectionLabel
import com.joeysretro.joey64.launcher.components.initialFocus
import com.joeysretro.joey64.launcher.controls.Control
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.text.rememberWords
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.onscreen.OnScreen
import com.joeysretro.joey64.launcher.theme.PopupTheme
import com.joeysretro.joey64.onscreen.OnScreenStore
import kotlinx.coroutines.launch
import com.joeysretro.joey64.onscreen.StatsCorner
import com.joeysretro.joey64.onscreen.StatsGraph
import com.joeysretro.joey64.onscreen.StatsBackground
import com.joeysretro.joey64.onscreen.StatsLine
import com.joeysretro.joey64.onscreen.StatsMode
import com.joeysretro.joey64.onscreen.StatsSize

/**
 * Settings › General's Performance overlay and Notifications pages (Stats overlay mockup, 2026-11-07: scratchpad build_stats.py): what
 * shows over the game, the same for every game. Left, Stats overlay: Stats, Layout, Graph (Left / Right),
 * Position, Size (Left / Right), What it shows (Custom only); Layout and Graph from stats mockup 2 (2026-11-10,
 * scratchpad build_stats2.py). Right, Pop-ups by type; the three achievement rows are
 * Settings › RetroAchievements' own (the same setting on both tabs). Y puts the focused row back. Queue 5m (mockup
 * popups5m 2026-11-28): Speed, Controller connected, Start-up notes and GPU driver notes switches, each panel
 * listing what it covers and what always shows, and an Always shown row whose panel is the list of kinds with no switch.
 */
@Composable
fun OnScreenTab(page: SettingsPage, onHints: (List<Hint>) -> Unit, onControl: (((Control) -> Boolean)?) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val words = rememberWords()
    val store = remember { OnScreenStore(context) }
    var o by remember { mutableStateOf(store.read()) }
    val ra by RaSettings.options(context).collectAsState()
    val r = ra ?: RaOptions()
    var focused by remember { mutableStateOf(if (page == SettingsPage.Overlay) "stats" else "place") }
    // The notifications' colours are the launcher's own setting.
    val looks = remember { com.joeysretro.joey64.launcher.settings.SettingsStore(context) }
    val look by looks.settings.collectAsState(initial = com.joeysretro.joey64.launcher.settings.LauncherSettings())
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun setTheme(to: PopupTheme) { scope.launch { looks.setPopupTheme(to) } }
    var popup by remember { mutableStateOf<String?>(null) }
    val d = OnScreen()
    val dr = RaOptions()

    fun set(next: OnScreen) { store.save(next); o = next }
    fun setRa(change: (RaOptions) -> RaOptions) = RaSettings.update(context, change)
    /** [row] put back, of the On screen settings and of RetroAchievements' own. */
    fun screenReset(row: String) = when (row) {
        "stats" -> o.copy(stats = d.stats)
        "bg" -> o.copy(background = d.background)
        "graph" -> o.copy(graph = d.graph)
        "pos" -> o.copy(corner = d.corner)
        "size" -> o.copy(size = d.size)
        "what" -> o.copy(custom = d.custom)
        "st" -> o.copy(popStates = d.popStates)
        "sh" -> o.copy(popScreenshots = d.popScreenshots)
        "rs" -> o.copy(popReset = d.popReset)
        "hk" -> o.copy(popHotkeys = d.popHotkeys)
        "sp" -> o.copy(popSpeed = d.popSpeed)
        "pc" -> o.copy(popPads = d.popPads)
        "su" -> o.copy(popStartup = d.popStartup)
        "gd" -> o.copy(popGpu = d.popGpu)
        else -> o
    }
    fun raReset(r: RaOptions, row: String) = when (row) {
        // Badges keep their spot: two things never show in one place.
        "place" -> if (r.badgePlace != dr.popPlace) r.copy(popPlace = dr.popPlace) else r
        "ach" -> r.copy(popUnlocks = dr.popUnlocks)
        "pr" -> r.copy(popProgress = dr.popProgress)
        "gm" -> r.copy(popSummary = dr.popSummary)
        else -> r
    }
    val defaultTheme = com.joeysretro.joey64.launcher.settings.LauncherSettings().popupTheme
    fun reset(row: String) {
        if (row == "theme") setTheme(defaultTheme)
        if (screenReset(row) != o) set(screenReset(row))
        if (raReset(r, row) != r) setRa { raReset(it, row) }
    }
    val custom = o.stats == StatsMode.Custom

    // Set once; it calls this composition's Y through rememberUpdatedState (the first one's `custom` was stale; code audit 3, M26).
    val onY by rememberUpdatedState { if (popup == null) { if (focused != "what" || custom) reset(focused); true } else false }
    LaunchedEffect(Unit) {
        onControl { ctl -> if (ctl == Control.Search) onY() else false }
    }
    // Offered only when it would change something: the row isn't at its default, or the game has its own.
    val changed = screenReset(focused) != o || raReset(r, focused) != r || (focused == "theme" && look.popupTheme != defaultTheme)
    val y = if (!changed) null else Hint("Y", stringResource(R.string.hint_reset_to_default))
    val hBack = stringResource(R.string.hint_back)
    val hChange = stringResource(R.string.hint_change)
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val hints = when {
        focused == "what" && !custom -> listOf(Hint("B", hBack))
        focused == "always" -> if (panel.isWide) listOf(Hint("B", hBack)) else listOf(Hint("A", stringResource(R.string.hint_open)), Hint("B", hBack))
        focused in TOGGLES -> listOfNotNull(Hint("A", stringResource(R.string.hint_on_off)), y, Hint("B", hBack))
        else -> listOfNotNull(Hint("A", hChange), y, Hint("B", hBack))
    }
    // One list with the panel beside it (2026-11-11).
    val (title, text) = describe(words, focused)
    val help = if (focused == "what" && !custom) stringResource(R.string.onscreen_lines_custom_only_help) else text
    val on = stringResource(R.string.common_on)
    val off = stringResource(R.string.common_off)
    val more = stringResource(R.string.onscreen_value_more)
    fun <T> pick(all: List<T>, cur: T, label: (T) -> String, detail: (T) -> String?, set: (T) -> Unit) =
        com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(label(it), detail(it), it == cur) }) { i -> set(all[i]) }
    val info = when (focused) {
        "stats" -> pick(StatsMode.entries, o.stats, { words.get(it.label) }, { words.get(it.detail) }) { set(o.copy(stats = it)) }
        "theme" -> pick(PopupTheme.entries, look.popupTheme, { words.get(it.label) }, { null }) { setTheme(it) }
        "place" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help, lines = listOf(words.get(R.string.ra_now) to words.get(r.popPlace.label)))
        "graph" -> pick(StatsGraph.entries, o.graph, { words.get(it.label) }, { null }) { set(o.copy(graph = it)) }
        "size" -> pick(StatsSize.entries, o.size, { words.get(it.label) }, { null }) { set(o.copy(size = it)) }
        "bg" -> pick(StatsBackground.entries, o.background, { words.get(it.label) }, { null }) { set(o.copy(background = it)) }
        "pos" -> pick(StatsCorner.entries, o.corner, { words.get(it.label) }, { null }) { set(o.copy(corner = it)) }
        "what" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
            lines = if (custom) StatsLine.entries.map { words.get(it.label) to (if (it in o.custom) on else off) } else emptyList())
        else -> covers(words, focused).let { (items, always) ->
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
                bottom = if (items.isEmpty()) null else { { SwitchCovers(items, always, heading = focused != "always") } })
        }
    }

    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier) {
        @Composable
        fun toggle(key: String, label: String, on: Boolean, change: () -> Unit) =
            JoeyRow(label, value = if (on) words.get(R.string.common_on) else words.get(R.string.common_off), sideways = true, onFocused = { if (it) focused = key }) { change() }
        @Composable
        fun choice(key: String, label: Int, value: Int) = JoeyRow(stringResource(label), value = String.format(more, words.get(value)), sideways = true,
            choices = true, onFocused = { if (it) focused = key }) { if (!panel.enter()) popup = key }
        if (page == SettingsPage.Overlay) {
            JoeyRow(stringResource(R.string.onscreen_row_stats), Modifier.initialFocus(), value = String.format(more, words.get(o.stats.label)), sideways = true,
                choices = true, onFocused = { if (it) focused = "stats" }) { if (!panel.enter()) popup = "stats" }
            choice("graph", R.string.onscreen_row_graph, o.graph.label)
            JoeyRow(stringResource(R.string.onscreen_row_position), value = String.format(more, words.get(o.corner.label)), sideways = true, choices = true, onFocused = { if (it) focused = "pos" }) { if (!panel.enter()) popup = "pos" }
            choice("size", R.string.onscreen_row_size, o.size.label)
            choice("bg", R.string.onscreen_row_background, o.background.label)
            JoeyRow(stringResource(R.string.onscreen_row_lines), value = if (custom) stringResource(R.string.onscreen_lines_count, o.custom.size, StatsLine.entries.size) else stringResource(R.string.onscreen_custom_only),
                enabled = custom, sideways = true, onFocused = { if (it) focused = "what" }) { popup = "what" }
        } else {
            JoeyRow(stringResource(R.string.ra_row_popup_place), Modifier.initialFocus(), value = String.format(more, words.get(r.popPlace.label)), sideways = true,
                onFocused = { if (it) focused = "place" }) { popup = "place" }
            JoeyRow(stringResource(R.string.appearance_row_popups), value = String.format(more, words.get(look.popupTheme.label)), sideways = true,
                choices = true, onFocused = { if (it) focused = "theme" }) { if (!panel.enter()) popup = "theme" }
            toggle("st", stringResource(R.string.onscreen_row_save_states), o.popStates) { set(o.copy(popStates = !o.popStates)) }
            toggle("sh", stringResource(R.string.onscreen_row_screenshots), o.popScreenshots) { set(o.copy(popScreenshots = !o.popScreenshots)) }
            toggle("rs", stringResource(R.string.onscreen_row_reset), o.popReset) { set(o.copy(popReset = !o.popReset)) }
            toggle("hk", stringResource(R.string.onscreen_row_hotkeys), o.popHotkeys) { set(o.copy(popHotkeys = !o.popHotkeys)) }
            toggle("sp", stringResource(R.string.onscreen_row_speed), o.popSpeed) { set(o.copy(popSpeed = !o.popSpeed)) }
            toggle("pc", stringResource(R.string.onscreen_row_controller), o.popPads) { set(o.copy(popPads = !o.popPads)) }
            toggle("su", stringResource(R.string.onscreen_row_startup), o.popStartup) { set(o.copy(popStartup = !o.popStartup)) }
            toggle("gd", stringResource(R.string.onscreen_row_gpu_notes), o.popGpu) { set(o.copy(popGpu = !o.popGpu)) }
            toggle("ach", stringResource(R.string.onscreen_row_ach_unlocks), r.popUnlocks) { setRa { it.copy(popUnlocks = !it.popUnlocks) } }
            toggle("pr", stringResource(R.string.onscreen_row_ach_progress), r.popProgress) { setRa { it.copy(popProgress = !it.popProgress) } }
            toggle("gm", stringResource(R.string.onscreen_row_start_banner), r.popSummary) { setRa { it.copy(popSummary = !it.popSummary) } }
            val always = com.joeysretro.joey64.onscreen.PopSwitch.always.size
            JoeyRow(stringResource(R.string.onscreen_row_always), value = pluralStringResource(R.plurals.onscreen_kinds, always, always) + if (panel.isWide) "" else "  ▾", sideways = true,
                onFocused = { if (it) focused = "always" }) { if (!panel.isWide) popup = "always" }
        }
    }

    when (popup) {
        "always" -> ReadListPopup(stringResource(R.string.onscreen_row_always), covers(words, "always").first) { popup = null }
        "place" -> PlacePicker(stringResource(R.string.ra_row_popup_place), stringResource(R.string.ra_popup_place_subtitle), r.popPlace, taken = r.badgePlace, takenBy = stringResource(R.string.ra_taken_by_badges),
            onDismiss = { popup = null }) { spot -> setRa { it.copy(popPlace = spot) }; popup = null }
        "theme" -> ChoiceList(stringResource(R.string.appearance_row_popups), PopupTheme.entries.map { Triple(words.get(it.label), null, it == look.popupTheme) }, { popup = null }, sub = describe(words, "theme").second) {
            setTheme(PopupTheme.entries[it]); popup = null
        }
        "stats" -> ChoiceList(stringResource(R.string.onscreen_row_stats), StatsMode.entries.map { Triple(words.get(it.label), words.get(it.detail), it == o.stats) }, { popup = null }, sub = describe(words, "stats").second) {
            set(o.copy(stats = StatsMode.entries[it])); popup = null
        }
        "pos" -> ChoiceList(stringResource(R.string.onscreen_row_position), StatsCorner.entries.map { Triple(words.get(it.label), null, it == o.corner) }, { popup = null }, sub = describe(words, "pos").second) {
            set(o.copy(corner = StatsCorner.entries[it])); popup = null
        }
        "graph" -> ChoiceList(stringResource(R.string.onscreen_row_graph), StatsGraph.entries.map { Triple(words.get(it.label), null, it == o.graph) }, { popup = null }, sub = describe(words, "graph").second) {
            set(o.copy(graph = StatsGraph.entries[it])); popup = null
        }
        "size" -> ChoiceList(stringResource(R.string.onscreen_row_size), StatsSize.entries.map { Triple(words.get(it.label), null, it == o.size) }, { popup = null }, sub = describe(words, "size").second) {
            set(o.copy(size = StatsSize.entries[it])); popup = null
        }
        "bg" -> ChoiceList(stringResource(R.string.onscreen_row_background), StatsBackground.entries.map { Triple(words.get(it.label), null, it == o.background) }, { popup = null }, sub = describe(words, "bg").second) {
            set(o.copy(background = StatsBackground.entries[it])); popup = null
        }
        "what" -> LinesPopup(o.custom, { popup = null }) { line ->
            set(o.copy(custom = if (line in o.custom) o.custom - line else o.custom + line))
        }
    }
}

private fun Words.onOff(on: Boolean) = get(if (on) R.string.common_on else R.string.common_off)

/** The Performance overlay page's rows with their values. */
internal fun overlayRows(words: Words, o: OnScreen): List<Pair<String, String>> = listOf(R.string.onscreen_row_stats to words.get(o.stats.label), R.string.onscreen_row_graph to words.get(o.graph.label),
    R.string.onscreen_row_position to words.get(o.corner.label), R.string.onscreen_row_size to words.get(o.size.label), R.string.onscreen_row_background to words.get(o.background.label),
    R.string.onscreen_row_lines to if (o.stats == StatsMode.Custom) words.get(R.string.onscreen_lines_count, o.custom.size, StatsLine.entries.size) else words.get(R.string.onscreen_custom_only))
    .map { (l, v) -> words.get(l) to v }

/** The Notifications page's rows with their values. */
internal fun notificationRows(words: Words, o: OnScreen, r: RaOptions, theme: PopupTheme): List<Pair<String, String>> =
    listOf(words.get(R.string.ra_row_popup_place) to words.get(r.popPlace.label), words.get(R.string.appearance_row_popups) to words.get(theme.label)) +
        listOf(R.string.onscreen_row_save_states to o.popStates, R.string.onscreen_row_screenshots to o.popScreenshots, R.string.onscreen_row_reset to o.popReset,
            R.string.onscreen_row_hotkeys to o.popHotkeys, R.string.onscreen_row_speed to o.popSpeed, R.string.onscreen_row_controller to o.popPads,
            R.string.onscreen_row_startup to o.popStartup, R.string.onscreen_row_gpu_notes to o.popGpu, R.string.onscreen_row_ach_unlocks to r.popUnlocks,
            R.string.onscreen_row_ach_progress to r.popProgress, R.string.onscreen_row_start_banner to r.popSummary).map { (l, on) -> words.get(l) to words.onOff(on) }

private fun describe(words: Words, row: String): Pair<String, String> = when (row) {
    "place" -> R.string.ra_row_popup_place to R.string.ra_help_popup_place
    "theme" -> R.string.appearance_row_popups to R.string.appearance_popups_text
    "stats" -> R.string.onscreen_row_stats to R.string.onscreen_stats_help
    "bg" -> R.string.onscreen_row_background to R.string.onscreen_background_help
    "graph" -> R.string.onscreen_row_graph to R.string.onscreen_graph_help
    "pos" -> R.string.onscreen_row_position to R.string.onscreen_position_help
    "size" -> R.string.onscreen_row_size to R.string.onscreen_size_help
    "what" -> R.string.onscreen_row_lines to R.string.onscreen_lines_help
    "st" -> R.string.onscreen_row_save_states to R.string.onscreen_save_states_help
    "sh" -> R.string.onscreen_row_screenshots to R.string.onscreen_screenshots_help
    "rs" -> R.string.onscreen_row_reset to R.string.onscreen_reset_help
    "hk" -> R.string.onscreen_row_hotkeys to R.string.onscreen_hotkeys_help
    "sp" -> R.string.onscreen_row_speed to R.string.onscreen_speed_help
    "pc" -> R.string.onscreen_row_controller to R.string.onscreen_controller_help
    "su" -> R.string.onscreen_row_startup to R.string.onscreen_startup_help
    "gd" -> R.string.onscreen_row_gpu_notes to R.string.onscreen_gpu_notes_help
    "always" -> R.string.onscreen_row_always to R.string.onscreen_always_help
    "ach" -> R.string.onscreen_row_ach_unlocks to R.string.onscreen_ach_unlocks_help
    "pr" -> R.string.onscreen_row_ach_progress to R.string.onscreen_ach_progress_help
    else -> R.string.onscreen_row_start_banner to R.string.onscreen_start_banner_help
}.let { (t, h) -> words.get(t) to words.get(h) }

/** The pop-up switches (A flips them). */
private val TOGGLES = setOf("st", "sh", "rs", "hk", "sp", "pc", "su", "gd", "ach", "pr", "gm")

/** What a pop-up switch covers, with an example of each, and what shows even with it off (mockup popups5m, screens 1-5). */
private fun covers(words: Words, row: String): Pair<List<Pair<String, String>>, String?> {
    fun w(k: Int, v: Int) = words.get(k) to words.get(v)
    return when (row) {
    "hk" -> listOf(w(R.string.onscreen_cover_volume, R.string.onscreen_cover_volume_eg), w(R.string.onscreen_cover_resolution, R.string.onscreen_cover_resolution_eg),
        w(R.string.onscreen_cover_turbo, R.string.onscreen_cover_turbo_eg), w(R.string.onscreen_cover_stats, R.string.onscreen_cover_stats_eg),
        w(R.string.onscreen_cover_swap_dpad, R.string.onscreen_cover_swap_dpad_eg)) to words.get(R.string.onscreen_hotkeys_always)
    "sp" -> listOf(w(R.string.onscreen_cover_slow, R.string.onscreen_cover_slow_eg), w(R.string.onscreen_cover_ff, R.string.onscreen_cover_ff_eg),
        w(R.string.onscreen_cover_rewinding, R.string.onscreen_cover_rewinding_eg)) to words.get(R.string.onscreen_speed_always)
    "pc" -> listOf(w(R.string.onscreen_row_controller, R.string.onscreen_cover_controller_eg)) to null
    "su" -> listOf(w(R.string.onscreen_cover_texture, R.string.onscreen_cover_texture_eg), w(R.string.onscreen_cover_sides, R.string.onscreen_cover_sides_eg),
        w(R.string.onscreen_cover_continue, R.string.onscreen_cover_continue_eg), w(R.string.onscreen_cover_no_sticks, R.string.onscreen_cover_no_sticks_eg)) to
        words.get(R.string.onscreen_startup_always)
    "gd" -> listOf(w(R.string.onscreen_cover_driver_found, R.string.onscreen_cover_driver_found_eg), w(R.string.onscreen_cover_trying, R.string.onscreen_cover_trying_eg),
        w(R.string.onscreen_cover_faster, R.string.onscreen_cover_faster_eg), w(R.string.onscreen_cover_back, R.string.onscreen_cover_back_eg)) to
        words.get(R.string.onscreen_gpu_always)
    "always" -> listOfNotNull(w(R.string.onscreen_cover_problems, R.string.onscreen_cover_problems_eg), w(R.string.onscreen_cover_paused, R.string.onscreen_cover_paused_eg),
        w(R.string.onscreen_cover_held, R.string.onscreen_cover_held_eg), w(R.string.onscreen_cover_netplay, R.string.onscreen_cover_netplay_eg),
        w(R.string.onscreen_cover_hardcore, R.string.onscreen_cover_hardcore_eg), w(R.string.onscreen_cover_achievements, R.string.onscreen_cover_achievements_eg),
        w(R.string.onscreen_cover_driver_pack, R.string.onscreen_cover_driver_pack_eg), w(R.string.onscreen_cover_microphone, R.string.onscreen_cover_microphone_eg),
        w(R.string.video_row_interp, R.string.onscreen_cover_interp_eg), w(R.string.pause_change_disk, R.string.disk_is_out),
        if (com.joeysretro.joey64.reports.ProblemReports.OFFERED) w(R.string.pause_report, R.string.onscreen_cover_report_eg) else null) to null
    else -> emptyList<Pair<String, String>>() to null
    }
}

/** A switch's panel under its help: THIS SWITCH COVERS, each kind in gold with its example, then the Always shows box. */
@Composable
private fun SwitchCovers(items: List<Pair<String, String>>, always: String?, heading: Boolean) {
    val c = JoeyTheme.colors
    val alwaysShows = stringResource(R.string.onscreen_always_shows)
    Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)) {
        if (heading) Text(stringResource(R.string.onscreen_switch_covers), style = JoeyTheme.type.small, color = c.textDim, maxLines = 1,
            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
        for ((k, v) in items) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(k, style = JoeyTheme.type.note, color = c.gold, modifier = Modifier.weight(0.4f).padding(end = 8.dp))
            Text(v, style = JoeyTheme.type.note, color = c.text, modifier = Modifier.weight(0.6f))
        }
        always?.let { a ->
            Text(androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append(alwaysShows); pop()
                append(a)
            }, style = JoeyTheme.type.note, color = c.text,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth()
                    .joeyFill(c.chip, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
        }
    }
}

/** The small popup: a title and the choices with their lines, the one in use filled. */
@Composable
internal fun ChoiceList(title: String, choices: List<Triple<String, String?, Boolean>>, onDismiss: () -> Unit, sub: String? = null, onPick: (Int) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_select)), Hint("B", stringResource(R.string.hint_close))), width = 470.dp) {
        Column {
            PopupTitle(title, sub)
            choices.forEachIndexed { i, (label, detail, on) ->
                JoeyRow(label, Modifier.initialFocus(on), detail = detail,
                    set = on) { onPick(i) }
            }
        }
    }
}

/** What it shows (mockup screen 5; Game settings from mockup 2): the lines in two columns, A turns one on or off. */
@Composable
private fun LinesPopup(on: Set<StatsLine>, onDismiss: () -> Unit, onToggle: (StatsLine) -> Unit) {
    val c = JoeyTheme.colors
    val onText = stringResource(R.string.common_on)
    val offText = stringResource(R.string.common_off)
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", stringResource(R.string.hint_on_off)), Hint("B", stringResource(R.string.hint_close))), width = 640.dp) {
        Column {
            PopupTitle(stringResource(R.string.onscreen_row_lines))
            Text(stringResource(R.string.onscreen_lines_popup_note), style = JoeyTheme.type.note, color = c.textDim,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            val lines = StatsLine.entries
            val half = (lines.size + 1) / 2
            @Composable
            fun line(l: StatsLine) = JoeyRow(stringResource(l.label), Modifier.initialFocus(l == lines.first()),
                detail = if (l == StatsLine.TexPack) stringResource(R.string.onscreen_line_texpack_detail) else null, value = if (l in on) onText else offText,
                sideways = true) { onToggle(l) }
            TwoColumns(Modifier.weight(1f, fill = false), gap = 18.dp, left = { for (l in lines.take(half)) line(l) }) { for (l in lines.drop(half)) line(l) }
        }
    }
}
