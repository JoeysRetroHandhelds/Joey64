package com.joeysretro.joey64.onscreen

import com.joeysretro.joey64.R
import androidx.annotation.StringRes
import com.joeysretro.joey64.launcher.ingame.InGamePopup.Kind as K
import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.achievements.PopupSpot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Settings › On screen › Stats (Stats overlay mockup, 2026-11-07: scratchpad build_stats.py). */
enum class StatsMode(@StringRes val label: Int, @StringRes val detail: Int) {
    Off(R.string.common_off, R.string.onscreen_choice_stats_off_detail),
    Simple(R.string.onscreen_choice_stats_simple, R.string.onscreen_choice_stats_simple_detail),
    Full(R.string.onscreen_choice_stats_full, R.string.onscreen_choice_stats_full_detail),
    Custom(R.string.onscreen_choice_stats_custom, R.string.onscreen_choice_stats_custom_detail);

    /** The hotkey's step: Off, Simple, Full, Custom, then Off again. */
    val next: StatsMode get() = entries[(ordinal + 1) % entries.size]
}

enum class StatsCorner(@StringRes val label: Int, val spot: PopupSpot) {
    TopRight(R.string.onscreen_choice_corner_top_right, PopupSpot.TopRight), TopLeft(R.string.onscreen_choice_corner_top_left, PopupSpot.TopLeft),
    BottomRight(R.string.onscreen_choice_corner_bottom_right, PopupSpot.BottomRight), BottomLeft(R.string.onscreen_choice_corner_bottom_left, PopupSpot.BottomLeft);

    val top get() = this == TopRight || this == TopLeft
    val left get() = this == TopLeft || this == BottomLeft
}

/** Text size in sp: the mockup's 11, 13 and 15 px at its 870 px screen. */
/** Extra small: statssize mockup 2026-12-14 (Full fits the RG DDS's black bar). */
enum class StatsSize(@StringRes val label: Int, val sp: Float) { ExtraSmall(R.string.onscreen_choice_size_xsmall, 9f), Small(R.string.onscreen_choice_size_small, 11f), Medium(R.string.onscreen_choice_size_medium, 13f), Large(R.string.onscreen_choice_size_large, 15f) }

/**
 * Background (statsbg mockup 2026-12-14, joey64-notes docs/img/statsbg.png): Dimmed, the see-through dark panel;
 * AMOLED black, pure black with no panel while the stats are in the black bar (over the picture they keep the panel).
 * The Layout row went with it: the stats are always one a line, in the bar when they fit, else at Position's corner.
 */
enum class StatsBackground(@StringRes val label: Int) { Dimmed(R.string.onscreen_choice_bg_dimmed), Black(R.string.onscreen_choice_bg_black) }

/** Graph (stats mockup 2): the frame times as a line (default) or bars. */
enum class StatsGraph(@StringRes val label: Int) { Line(R.string.onscreen_choice_graph_line), Bars(R.string.onscreen_choice_graph_bars) }

/** The thirteen lines of What it shows (Full is Custom's default ten). Game settings: stats mockup 2, 2026-11-10. */
enum class StatsLine(@StringRes val label: Int) {
    Fps(R.string.onscreen_choice_line_fps), Vps(R.string.onscreen_choice_line_vps), Speed(R.string.onscreen_choice_line_speed), Graph(R.string.onscreen_choice_line_graph), Load(R.string.onscreen_choice_line_load),
    Battery(R.string.onscreen_choice_line_battery), Clock(R.string.onscreen_choice_line_clock), Ram(R.string.onscreen_choice_line_ram), Device(R.string.onscreen_choice_line_device), Driver(R.string.onscreen_choice_line_driver),
    Renderer(R.string.onscreen_choice_line_renderer), Game(R.string.onscreen_choice_line_game), TexPack(R.string.ingame_texpack_label);

    companion object {
        /** Custom's lines until changed, as the mockups show them (10 of 13). */
        val CUSTOM_DEFAULT: Set<StatsLine> = entries.toSet() - Clock - Ram - Driver
    }
}

/**
 * Settings › On screen: the same for every game. The achievement pop-up rows aren't here: they
 * are Settings › RetroAchievements' own (RaSettings popUnlocks, popProgress, popSummary), shown
 * on both tabs. Problems and account pop-ups always show.
 */
data class OnScreen(
    val stats: StatsMode = StatsMode.Off,
    val corner: StatsCorner = StatsCorner.TopRight,
    val size: StatsSize = StatsSize.Medium,
    val background: StatsBackground = StatsBackground.Dimmed,
    val graph: StatsGraph = StatsGraph.Line,
    val custom: Set<StatsLine> = StatsLine.CUSTOM_DEFAULT,
    val popStates: Boolean = true,
    val popScreenshots: Boolean = true,
    val popReset: Boolean = true,
    /** The volume, mute, resolution and stats overlay pop-ups when their hotkeys are used (hotkeys mockup 2026-11-07). */
    val popHotkeys: Boolean = true,
    /** Queue 5m (mockup popups5m 2026-11-28): the slow motion, fast forward and rewind boxes. */
    val popSpeed: Boolean = true,
    /** A known controller connecting ("Controller connected · Player 1"). */
    val popPads: Boolean = true,
    /** The notes a game can show as it starts: texture pack, sides of the picture, Continue on Play, no sticks. */
    val popStartup: Boolean = true,
    /** What Auto's driver trial and speed check say. */
    val popGpu: Boolean = true,
) {
    /**
     * False when the switch [p]'s kind is on is off (queue 5m). What has no switch ([PopSwitch.Always]) and the cases
     * that answer a press or say something didn't work always show; RetroAchievements' own switches are read where
     * those pop-ups are made (RaPopups).
     */
    fun shows(p: com.joeysretro.joey64.launcher.ingame.InGamePopup): Boolean = when (PopSwitch.of(p.kind)) {
        PopSwitch.States -> popStates || p.answer
        PopSwitch.Screenshots -> popScreenshots
        PopSwitch.Reset -> popReset
        PopSwitch.Hotkeys -> popHotkeys || p.answer
        PopSwitch.Speed -> popSpeed || p.warn
        PopSwitch.Pads -> popPads
        PopSwitch.StartUp -> popStartup
        PopSwitch.Gpu -> popGpu
        PopSwitch.RetroAchievements, PopSwitch.Always -> true
    }

    /**
     * The Stats overlay hotkey's step: Off, Simple, Full, then Custom only when its lines were changed from the default
     * (2026-12-14: unchanged, Custom is the same as Full), then Off again.
     */
    val nextStats: StatsMode get() = stats.next.let { if (it == StatsMode.Custom && custom == StatsLine.CUSTOM_DEFAULT) it.next else it }

    /** The lines the overlay shows now (none when Off). */
    val lines: Set<StatsLine> get() = when (stats) {
        StatsMode.Off -> emptySet()
        // 2026-12-14: Simple is FPS, VPS and Speed; Full is Custom's default lines (all eleven made the side panel wider
        // than the black bar beside a 4:3 picture on the Thor).
        StatsMode.Simple -> SIMPLE_LINES
        StatsMode.Full -> StatsLine.CUSTOM_DEFAULT
        StatsMode.Custom -> custom
    }

    /**
     * Where pop-ups go: Pop-up place (Settings › RetroAchievements), unless the stats are in that
     * corner; then the other corner on the same edge (stats top left: pop-ups top right).
     */
    fun popupSpot(place: PopupSpot): PopupSpot {
        if (stats == StatsMode.Off || place != corner.spot) return place
        return when (place) {
            PopupSpot.TopLeft -> PopupSpot.TopRight
            PopupSpot.TopRight -> PopupSpot.TopLeft
            PopupSpot.BottomLeft -> PopupSpot.BottomRight
            PopupSpot.BottomRight -> PopupSpot.BottomLeft
            else -> place
        }
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("version", 2)
        put("stats", stats.name); put("corner", corner.name); put("size", size.name)
        put("background", background.name); put("graph", graph.name)
        put("custom", JSONArray(StatsLine.entries.filter { it in custom }.map { it.name }))
        put("popStates", popStates); put("popScreenshots", popScreenshots); put("popReset", popReset); put("popHotkeys", popHotkeys)
        put("popSpeed", popSpeed); put("popPads", popPads); put("popStartup", popStartup); put("popGpu", popGpu)
    }

    companion object {
        val SIMPLE_LINES: Set<StatsLine> = setOf(StatsLine.Fps, StatsLine.Vps, StatsLine.Speed)

        fun fromJson(o: JSONObject): OnScreen {
            val d = OnScreen()
            fun <E : Enum<E>> pick(entries: List<E>, key: String, def: E) = entries.firstOrNull { it.name == o.optString(key) } ?: def
            val custom = o.optJSONArray("custom")?.let { a -> (0 until a.length()).mapNotNull { i -> StatsLine.entries.firstOrNull { it.name == a.optString(i) } }.toSet() }
                // Saved before the Texture pack line: it's on there too, as in Full.
                ?.let { if (o.optInt("version", 1) < 2) it + StatsLine.TexPack else it }
            return OnScreen(
                stats = pick(StatsMode.entries, "stats", d.stats),
                corner = pick(StatsCorner.entries, "corner", d.corner),
                size = pick(StatsSize.entries, "size", d.size),
                background = pick(StatsBackground.entries, "background", d.background),
                graph = pick(StatsGraph.entries, "graph", d.graph),
                custom = custom ?: d.custom,
                popStates = o.optBoolean("popStates", d.popStates),
                popScreenshots = o.optBoolean("popScreenshots", d.popScreenshots),
                popReset = o.optBoolean("popReset", d.popReset),
                popHotkeys = o.optBoolean("popHotkeys", d.popHotkeys),
                popSpeed = o.optBoolean("popSpeed", d.popSpeed),
                popPads = o.optBoolean("popPads", d.popPads),
                popStartup = o.optBoolean("popStartup", d.popStartup),
                popGpu = o.optBoolean("popGpu", d.popGpu),
            )
        }
    }
}

/**
 * The On screen switch each pop-up kind is on (mockup popups5m 2026-11-28, screen 6). The `when` has no else,
 * so a new kind can't be added without a place here; [Always] is the "Always shown" row's list.
 */
enum class PopSwitch {
    States, Screenshots, Reset, Hotkeys, Speed, Pads, StartUp, Gpu, RetroAchievements, Always;

    companion object {
        fun of(k: com.joeysretro.joey64.launcher.ingame.InGamePopup.Kind): PopSwitch {
            return when (k) {
                K.Saved, K.Loaded, K.Slot, K.Undo -> States
                K.Screenshot -> Screenshots
                K.Reset -> Reset
                K.Volume, K.Mute, K.Resolution, K.Shader, K.Hdr, K.TexPackToggle, K.Turbo, K.TurboOff, K.Stats, K.DPadSwap -> Hotkeys
                K.SlowMotion, K.FastForward, K.Rewind -> Speed
                K.PadConnected -> Pads
                K.TexPack, K.Sides, K.PlayNote, K.NoSticks -> StartUp
                K.GpuOk, K.GpuFaster, K.GpuBack -> Gpu
                K.Achievement, K.Game, K.Progress, K.ChallengeFailed, K.Leaderboard, K.LeaderboardResult -> RetroAchievements
                K.Problem, K.Paused, K.Held, K.NetWait, K.NetBlocked, K.Hardcore, K.HardcoreOff, K.Account, K.AchievementsOff,
                K.NoAchievements, K.TexPackNote, K.GpuNote, K.InterpOff, K.MicOff, K.Reported, K.Disk -> Always
            }
        }

        /** The kinds with no switch (the "Always shown" row's count): Report a problem's only while it is offered. */
        val always get() = com.joeysretro.joey64.launcher.ingame.InGamePopup.Kind.entries.filter {
            of(it) == Always && (it != com.joeysretro.joey64.launcher.ingame.InGamePopup.Kind.Reported || com.joeysretro.joey64.reports.ProblemReports.OFFERED) }
    }
}

/** `files/onscreen/onscreen.json`, written whole (`.part`, then renamed). */
class OnScreenStore(private val dir: File) {
    constructor(context: Context) : this(File(context.filesDir, "onscreen"))

    private val file = File(dir, "onscreen.json")

    fun read(): OnScreen {
        if (!file.isFile) return OnScreen()
        return try { OnScreen.fromJson(JSONObject(file.readText())) } catch (e: Exception) { JLog.e(TAG, "can't read ${file.name}: $e"); OnScreen() }
    }

    fun save(o: OnScreen) {
        try {
            dir.mkdirs()
            val part = File(dir, file.name + ".part")
            part.writeText(o.toJson().toString(1))
            if (!part.renameTo(file)) { file.delete(); if (!part.renameTo(file)) throw java.io.IOException("can't rename ${part.name}") }
        } catch (e: Exception) {
            JLog.e(TAG, "can't write ${file.name}: $e")
        }
    }

    fun update(change: (OnScreen) -> OnScreen): OnScreen = change(read()).also { save(it) }

    private companion object { const val TAG = "Joey64OnScreen" }
}
