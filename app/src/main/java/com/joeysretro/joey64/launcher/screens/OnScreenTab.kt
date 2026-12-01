package com.joeysretro.joey64.launcher.screens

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
import com.joeysretro.joey64.launcher.theme.JoeyTheme
import com.joeysretro.joey64.onscreen.OnScreen
import com.joeysretro.joey64.onscreen.OnScreenStore
import com.joeysretro.joey64.onscreen.StatsCorner
import com.joeysretro.joey64.onscreen.StatsGraph
import com.joeysretro.joey64.onscreen.StatsLayout
import com.joeysretro.joey64.onscreen.StatsLine
import com.joeysretro.joey64.onscreen.StatsMode
import com.joeysretro.joey64.onscreen.StatsSize

/**
 * Settings › On screen (approved Stats overlay mockup, 2026-11-07: scratchpad build_stats.py): what
 * shows over the game, the same for every game. Left, Stats overlay: Stats, Layout, Graph (Left / Right),
 * Position, Size (Left / Right), What it shows (Custom only); Layout and Graph from stats mockup 2 (approved
 * 2026-11-10, scratchpad build_stats2.py). Right, Pop-ups by type; the three achievement rows are
 * Settings › RetroAchievements' own (the same setting on both tabs). Y puts the focused row back. Queue 5m (approved
 * mockup popups5m 2026-11-28): Speed, Controller connected, Start-up notes and GPU driver notes switches, each panel
 * listing what it covers and what always shows, and an Always shown row whose panel is the list of kinds with no switch.
 */
@Composable
fun OnScreenTab(onHints: (List<Hint>) -> Unit, onControl: (((Control) -> Boolean)?) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { OnScreenStore(context) }
    var o by remember { mutableStateOf(store.read()) }
    val ra by RaSettings.options(context).collectAsState()
    val r = ra ?: RaOptions()
    var focused by remember { mutableStateOf("stats") }
    var popup by remember { mutableStateOf<String?>(null) }
    val d = OnScreen()
    val dr = RaOptions()

    fun set(next: OnScreen) { store.save(next); o = next }
    fun setRa(change: (RaOptions) -> RaOptions) = RaSettings.update(context, change)
    fun reset(row: String) = when (row) {
        "stats" -> set(o.copy(stats = d.stats))
        "layout" -> set(o.copy(layout = d.layout))
        "graph" -> set(o.copy(graph = d.graph))
        "pos" -> set(o.copy(corner = d.corner))
        "size" -> set(o.copy(size = d.size))
        "what" -> set(o.copy(custom = d.custom))
        "st" -> set(o.copy(popStates = d.popStates))
        "sh" -> set(o.copy(popScreenshots = d.popScreenshots))
        "rs" -> set(o.copy(popReset = d.popReset))
        "hk" -> set(o.copy(popHotkeys = d.popHotkeys))
        "sp" -> set(o.copy(popSpeed = d.popSpeed))
        "pc" -> set(o.copy(popPads = d.popPads))
        "su" -> set(o.copy(popStartup = d.popStartup))
        "gd" -> set(o.copy(popGpu = d.popGpu))
        "always" -> Unit
        "ach" -> setRa { it.copy(popUnlocks = dr.popUnlocks) }
        "pr" -> setRa { it.copy(popProgress = dr.popProgress) }
        else -> setRa { it.copy(popSummary = dr.popSummary) }
    }
    val custom = o.stats == StatsMode.Custom

    // Set once; it calls this composition's Y through rememberUpdatedState (the first one's `custom` was stale; code audit 3, M26).
    val onY by rememberUpdatedState { if (popup == null) { if (focused != "what" || custom) reset(focused); true } else false }
    LaunchedEffect(Unit) {
        onControl { ctl -> if (ctl == Control.Search) onY() else false }
    }
    val y = Hint("Y", "Reset to default")
    val hints = when {
        focused == "what" && !custom -> listOf(Hint("B", "Back"))
        focused == "size" || focused == "graph" -> listOf(Hint("◀▶", "Change"), y, Hint("B", "Back"))
        focused == "always" -> listOf(Hint("B", "Back"))
        focused in TOGGLES -> listOf(Hint("A", "On / Off"), y, Hint("B", "Back"))
        else -> listOf(Hint("A", "Change"), y, Hint("B", "Back"))
    }
    // One list with the panel beside it (approved 2026-11-11).
    val panel = com.joeysretro.joey64.launcher.components.rememberListPanel()
    val (title, text) = describe(focused)
    val help = if (focused == "what" && !custom) "Pick Custom in Stats to choose the lines." else text
    fun <T> pick(all: List<T>, cur: T, label: (T) -> String, detail: (T) -> String?, set: (T) -> Unit) =
        com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
            all.map { com.joeysretro.joey64.launcher.components.PanelChoice(label(it), detail(it), it == cur) }) { i -> set(all[i]) }
    val info = when (focused) {
        "stats" -> pick(StatsMode.entries, o.stats, { it.label }, { it.detail }) { set(o.copy(stats = it)) }
        "layout" -> pick(StatsLayout.entries, o.layout, { it.label }, { it.detail }) { set(o.copy(layout = it)) }
        "pos" -> pick(StatsCorner.entries, o.corner, { it.label }, { null }) { set(o.copy(corner = it)) }
        "what" -> com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
            lines = if (custom) StatsLine.entries.map { it.label to (if (it in o.custom) "On" else "Off") } else emptyList())
        else -> covers(focused).let { (items, always) ->
            com.joeysretro.joey64.launcher.components.PanelInfo(title, help,
                bottom = if (items.isEmpty()) null else { { SwitchCovers(items, always, heading = focused != "always") } })
        }
    }

    com.joeysretro.joey64.launcher.components.ListPanel(panel, info, hints, onHints, modifier) {
        @Composable
        fun toggle(key: String, label: String, on: Boolean, change: () -> Unit) =
            JoeyRow(label, value = if (on) "On" else "Off", sideways = true, onFocused = { if (it) focused = key }) { change() }
        run {
            SectionLabel("Stats overlay")
            JoeyRow("Stats", Modifier.initialFocus(), value = o.stats.label + "  ›", sideways = true,
                onFocused = { if (it) focused = "stats" }) { if (!panel.enter()) popup = "stats" }
            JoeyRow("Layout", value = o.layout.label + "  ›", sideways = true, onFocused = { if (it) focused = "layout" }) { if (!panel.enter()) popup = "layout" }
            val graphs = StatsGraph.entries
            StepRow("Graph", o.graph.label, graphs.indices.toList(), o.graph.ordinal, focused == "graph", first = false,
                onFocused = { if (it) focused = "graph" }) { set(o.copy(graph = graphs[it])) }
            JoeyRow("Position", value = o.corner.label + "  ›", sideways = true, onFocused = { if (it) focused = "pos" }) { if (!panel.enter()) popup = "pos" }
            val sizes = StatsSize.entries
            StepRow("Size", o.size.label, sizes.indices.toList(), o.size.ordinal, focused == "size", first = false,
                onFocused = { if (it) focused = "size" }) { set(o.copy(size = sizes[it])) }
            JoeyRow("What it shows", value = if (custom) "${o.custom.size} of ${StatsLine.entries.size}  ›" else "Custom only",
                enabled = custom, sideways = true, onFocused = { if (it) focused = "what" }) { popup = "what" }
            SectionLabel("Pop-ups")
            toggle("st", "Save states", o.popStates) { set(o.copy(popStates = !o.popStates)) }
            toggle("sh", "Screenshots", o.popScreenshots) { set(o.copy(popScreenshots = !o.popScreenshots)) }
            toggle("rs", "Reset", o.popReset) { set(o.copy(popReset = !o.popReset)) }
            toggle("hk", "Hotkey changes", o.popHotkeys) { set(o.copy(popHotkeys = !o.popHotkeys)) }
            toggle("sp", "Speed", o.popSpeed) { set(o.copy(popSpeed = !o.popSpeed)) }
            toggle("pc", "Controller connected", o.popPads) { set(o.copy(popPads = !o.popPads)) }
            toggle("su", "Start-up notes", o.popStartup) { set(o.copy(popStartup = !o.popStartup)) }
            toggle("gd", "GPU driver notes", o.popGpu) { set(o.copy(popGpu = !o.popGpu)) }
            toggle("ach", "Achievement unlocks", r.popUnlocks) { setRa { it.copy(popUnlocks = !it.popUnlocks) } }
            toggle("pr", "Achievement progress", r.popProgress) { setRa { it.copy(popProgress = !it.popProgress) } }
            toggle("gm", "Game start banner", r.popSummary) { setRa { it.copy(popSummary = !it.popSummary) } }
            JoeyRow("Always shown", value = "${com.joeysretro.joey64.onscreen.PopSwitch.always.size} kinds", sideways = true,
                onFocused = { if (it) focused = "always" }) { }
        }
    }

    when (popup) {
        "stats" -> ChoiceList("Stats", StatsMode.entries.map { Triple(it.label, it.detail, it == o.stats) }, { popup = null }, sub = describe("stats").second) {
            set(o.copy(stats = StatsMode.entries[it])); popup = null
        }
        "layout" -> ChoiceList("Layout", StatsLayout.entries.map { Triple(it.label, it.detail, it == o.layout) }, { popup = null }, sub = describe("layout").second) {
            set(o.copy(layout = StatsLayout.entries[it])); popup = null
        }
        "pos" -> ChoiceList("Position", StatsCorner.entries.map { Triple(it.label, null, it == o.corner) }, { popup = null }, sub = describe("pos").second) {
            set(o.copy(corner = StatsCorner.entries[it])); popup = null
        }
        "what" -> LinesPopup(o.custom, { popup = null }) { line ->
            set(o.copy(custom = if (line in o.custom) o.custom - line else o.custom + line))
        }
    }
}

private fun describe(row: String): Pair<String, String> = when (row) {
    "stats" -> "Stats" to "Off, Simple (one line), Full (everything) or Custom (the lines you pick). The Stats overlay hotkey steps through them in game."
    "layout" -> "Layout" to "How the stats are laid out: down the side of the picture, or in the corner."
    "graph" -> "Graph" to "The frame times graph: a line, or bars."
    "pos" -> "Position" to "The corner the stats sit in. Pop-ups in the same corner move to the other side."
    "size" -> "Size" to "How big the stats' text is."
    "what" -> "What it shows" to "The lines Custom shows."
    "st" -> "Save states" to "Saved, loaded and the slot when you change it. A state that didn't save or load always shows."
    "sh" -> "Screenshots" to "Screenshot saved. One that wasn't saved always shows."
    "rs" -> "Reset" to "Game reset."
    "hk" -> "Hotkey changes" to "The pop-up when you use one of these hotkeys."
    "sp" -> "Speed" to "The small box at the top while slow motion, fast-forward or rewind is on. Off, they work the same with no box."
    "pc" -> "Controller connected" to "When a controller you've used before connects. A new controller's which-player card still asks."
    "su" -> "Start-up notes" to "Notes as a game starts about what it starts with."
    "gd" -> "GPU driver notes" to "What Auto says when it tries drivers on this device."
    "always" -> "Always shown" to "No switch: each needs an answer, says something failed, or is the only sign of what's happening."
    "ach" -> "Achievement unlocks" to "Unlocks, Beaten and Mastered. The same as Settings › RetroAchievements › Unlocks."
    "pr" -> "Achievement progress" to "The small box with how far you are on an achievement (e.g. 7 of 10 stars)."
    else -> "Game start banner" to "The game's achievements as it starts. The same as Settings › RetroAchievements › Game start summary."
}

/** The pop-up switches (A flips them). */
private val TOGGLES = setOf("st", "sh", "rs", "hk", "sp", "pc", "su", "gd", "ach", "pr", "gm")

/** What a pop-up switch covers, with an example of each, and what shows even with it off (approved mockup popups5m, screens 1-5). */
private fun covers(row: String): Pair<List<Pair<String, String>>, String?> = when (row) {
    "hk" -> listOf("Volume, Mute" to "“Volume · 70%”, “Muted”", "Resolution, Shader" to "“Resolution · 3x”, “Shader · …”",
        "Turbo" to "“Turbo · A, B”, “Turbo off”", "Stats overlay" to "“Stats overlay · Simple”",
        "Swap D-pad" to "“D-pad: moves the stick”") to "“No turbo buttons”, “No stick on the D-pad”."
    "sp" -> listOf("Slow motion" to "“Slow motion · 50%”", "Fast forward" to "“Fast forward · 3x”",
        "Rewinding" to "“Rewinding · 4 s”") to "Rewinding's “Can't go further back”, so you know why it stopped."
    "pc" -> listOf("Controller connected" to "“Controller connected · Player 1”") to null
    "su" -> listOf("Texture pack" to "“Texture pack · GoldenEye 007 HD”", "Sides of the picture" to "“No overlay for this game · Using …”",
        "Continue on Play" to "the note after Play's popup set it", "No sticks" to "“No sticks on this device” (first game only)") to
        "a texture pack that can't be reached (“Playing with the game's own textures”)."
    "gd" -> listOf("Driver found" to "“parallel-RDP is running · With Turnip Gen8”", "Trying faster" to "“Trying a faster driver · ARMSX2 Turnip”",
        "Faster found" to "“Faster driver found · …”", "Back to the old" to "“… wasn't faster” / “… didn't start in this game”") to
        "a driver picked in Settings › Video that didn't load or can't run parallel-RDP."
    "always" -> listOf("Problems" to "a state, screenshot or reset failed", "Paused" to "the only sign the game is paused",
        "Held buttons" to "Tap to hold's held buttons", "Netplay" to "waiting for a player", "Hardcore" to "what it keeps off, Hardcore off",
        "Achievements" to "sign-in expired, unlocks off", "Driver, pack" to "your driver failed, pack missing",
        "Microphone" to "Pikachu can't hear you, microphone off") to null
    else -> emptyList<Pair<String, String>>() to null
}

/** A switch's panel under its help: THIS SWITCH COVERS, each kind in gold with its example, then the Always shows box. */
@Composable
private fun SwitchCovers(items: List<Pair<String, String>>, always: String?, heading: Boolean) {
    val c = JoeyTheme.colors
    Column(Modifier.padding(horizontal = JoeyTheme.spacing.rowPadH)) {
        if (heading) Text("THIS SWITCH COVERS", style = JoeyTheme.type.small, color = c.textDim, maxLines = 1,
            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
        for ((k, v) in items) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
            Text(k, style = JoeyTheme.type.note, color = c.gold, modifier = Modifier.weight(0.4f).padding(end = 8.dp))
            Text(v, style = JoeyTheme.type.note, color = c.text, modifier = Modifier.weight(0.6f))
        }
        always?.let { a ->
            Text(androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)); append("Always shows: "); pop()
                append(a)
            }, style = JoeyTheme.type.note, color = c.text,
                modifier = Modifier.padding(top = 10.dp).fillMaxWidth()
                    .background(c.chip, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
        }
    }
}

/** The approved small popup: a title and the choices with their lines, the tick on the one in use. */
@Composable
internal fun ChoiceList(title: String, choices: List<Triple<String, String?, Boolean>>, onDismiss: () -> Unit, sub: String? = null, onPick: (Int) -> Unit) {
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "Select"), Hint("B", "Close")), width = 470.dp) {
        Column {
            PopupTitle(title, sub)
            choices.forEachIndexed { i, (label, detail, on) ->
                JoeyRow(label, Modifier.initialFocus(on), detail = detail,
                    trailing = if (on) { _ -> PickerTick() } else null) { onPick(i) }
            }
        }
    }
}

/** What it shows (mockup screen 5; Game settings from mockup 2): the eleven lines in two columns, A turns one on or off. */
@Composable
private fun LinesPopup(on: Set<StatsLine>, onDismiss: () -> Unit, onToggle: (StatsLine) -> Unit) {
    val c = JoeyTheme.colors
    JoeyDialog(onDismiss = onDismiss, hints = listOf(Hint("A", "On / Off"), Hint("B", "Close")), width = 640.dp) {
        Column {
            PopupTitle("What it shows")
            Text("The lines of the stats overlay, top to bottom.", style = JoeyTheme.type.note, color = c.textDim,
                modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            val lines = StatsLine.entries
            val half = (lines.size + 1) / 2
            @Composable
            fun line(l: StatsLine) = JoeyRow(l.label, Modifier.initialFocus(l == lines.first()), value = if (l in on) "On" else "Off",
                sideways = true) { onToggle(l) }
            TwoColumns(Modifier.weight(1f, fill = false), gap = 18.dp, left = { for (l in lines.take(half)) line(l) }) { for (l in lines.drop(half)) line(l) }
        }
    }
}
