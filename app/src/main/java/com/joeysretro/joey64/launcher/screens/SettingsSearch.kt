package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.audio.AudioChoices
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioSettings
import com.joeysretro.joey64.emulation.EmuChoices
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuSettings
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings

/**
 * Settings search (approved setsearch mockup 2026-12-06, joey64-notes docs/img/setsearch.png, Joey: "Approve as drawn";
 * "Y is Search everywhere"): every row on the Settings tabs, found by its name or by one of its choices' names, with its
 * tab and section, and its value now where the row has one in a store.
 *
 * The list is kept by hand beside the tabs: SettingsSearchTest checks that each [label] and [section] is still written in
 * its tab's source, so a renamed or moved row fails the build's tests instead of going missing from search.
 */
class SearchRow(
    val tab: SettingsTab,
    val section: String,
    val label: String,
    val choices: List<String> = emptyList(),
    /** A game can have its own (Game settings lists only these). */
    val perGame: Boolean = false,
    val video: ((VideoSettings) -> String)? = null,
    val emu: ((EmuSettings) -> String)? = null,
    val audio: ((AudioSettings) -> String)? = null,
    /**
     * The row's other names on screen: a game's Video row is "Texture pack", a PAL game's "50 fps" (release audit 0.2.13,
     * S6). The jump lands on a row with any of them, and search finds them too.
     */
    val also: List<String> = emptyList(),
)

/** A result: the row, and where the words matched (in the label, or in [choice]). */
class SearchHit(val row: SearchRow, val labelMatch: IntRange?, val choice: String?, val choiceMatch: IntRange?, val rank: Int)

object SettingsSearch {
    private fun vk(k: VideoKey) = VideoChoices.of(k).map { it.label }
    private fun ek(k: EmuKey) = EmuChoices.of(k).map { it.label }
    private fun ak(k: AudioKey) = AudioChoices.of(k).map { it.label }
    private val onOff = listOf("On", "Off")

    private fun v(section: String, label: String, k: VideoKey, choices: List<String> = vk(k)) =
        SearchRow(SettingsTab.Video, section, label, choices, perGame = true, video = { VideoChoices.label(k, it[k]) })
    private fun e(section: String, label: String, k: EmuKey, perGame: Boolean = true) =
        SearchRow(SettingsTab.Emulation, section, label, ek(k), perGame = perGame, emu = { EmuChoices.label(k, it[k]) })
    private fun a(section: String, label: String, k: AudioKey) =
        SearchRow(SettingsTab.Audio, section, label, ak(k), perGame = k in AudioKey.PER_GAME, audio = { AudioChoices.label(k, it[k]) })
    private fun r(tab: SettingsTab, section: String, label: String, choices: List<String> = emptyList()) = SearchRow(tab, section, label, choices)

    val rows: List<SearchRow> by lazy { listOf(
        r(SettingsTab.Appearance, "Theme", "Theme", com.joeysretro.joey64.launcher.theme.ThemeChoice.entries.map { it.label }),
        r(SettingsTab.Appearance, "During play", "Pop-ups"),

        v("Picture", "Resolution", VideoKey.Resolution),
        v("Picture", "Aspect ratio", VideoKey.Aspect),
        SearchRow(SettingsTab.Video, "Picture", "Crop edges", listOf("Off", "Thin", "Normal", "Wide", "Widest", "Exact"), perGame = true),
        SearchRow(SettingsTab.Video, "Picture", "Widescreen", perGame = true),
        SearchRow(SettingsTab.Video, "Picture", "60 fps", perGame = true, also = listOf("50 fps")),
        v("Picture", "Integer scaling", VideoKey.Integer),
        v("Picture", "Screen orientation", VideoKey.Orientation),
        v("Picture", "Fill the camera cutout", VideoKey.Cutout),
        SearchRow(SettingsTab.Video, "Look", "Colour", listOf("Brightness", "Contrast", "Saturation", "Gamma", "Colour-blind help"), perGame = true,
            video = { s -> if (COLOUR_ROW_KEYS.all { s[it] == it.default }) "Default" else "Changed" }),
        SearchRow(SettingsTab.Video, "Look", "Sharpening", vk(VideoKey.Sharpen), perGame = true, video = { VideoChoices.label(VideoKey.Sharpen, it[VideoKey.Sharpen]) }),
        SearchRow(SettingsTab.Video, "Look", "Shader", listOf("Sharp pixels", "Smooth", "CRT light", "CRT heavy", "LCD grid", "NTSC composite",
            "Your presets", "Your own RetroArch preset"), perGame = true, video = { com.joeysretro.joey64.video.Picture.rowLabel(it, emptySet()) }),
        SearchRow(SettingsTab.Video, "Look", "Texture packs", perGame = true, also = listOf("Texture pack")),
        SearchRow(SettingsTab.Video, "Look", "Sides of the picture", listOf("Blurred game", "Joey64 frame", "Your own image", "RetroArch overlay"), perGame = true,
            video = { com.joeysretro.joey64.video.Picture.sidesLabel(it, false) }),
        SearchRow(SettingsTab.Video, "Look", "Overlay", perGame = true, video = { com.joeysretro.joey64.video.Picture.overlayLabel(it) }),
        v("Look", "Black frame insertion", VideoKey.Bfi),
        v("Advanced", "Renderer", VideoKey.Renderer),
        v("Advanced", "GPU driver", VideoKey.Driver),
        v("Advanced", "Frame pacing", VideoKey.Pacing),
        SearchRow(SettingsTab.Video, "Advanced", "N64 video filters", VideoChoices.look.map { it.label } + listOf("Deinterlace", "Supersampling"),
            perGame = true, video = { it.lookLabel() }),

        e("Console", "Expansion Pak", EmuKey.ExpansionPak),
        r(SettingsTab.Emulation, "Speed", "Fast-forward speed"),
        r(SettingsTab.Emulation, "Speed", "Slow motion speed"),
        e("Speed", "Thermal fallback", EmuKey.Thermal, perGame = false),
        e("Advanced", "Run-ahead", EmuKey.RunAhead),
        e("Advanced", "Frame skip", EmuKey.FrameSkip),
        e("Advanced", "Overclock", EmuKey.Overclock),
        e("Advanced", "CPU core", EmuKey.CpuCore),

        SearchRow(SettingsTab.Audio, "Sound", "Volume", perGame = true, audio = { "${it.volume}%" }),
        a("Sound", "Mute", AudioKey.Mute),
        a("Sound", "Mono", AudioKey.Mono),
        a("Sound", "Play alongside other apps", AudioKey.Apps),
        a("Fast-forward", "Fast-forward sound", AudioKey.FfSound),
        a("Advanced", "Latency", AudioKey.Latency),

        r(SettingsTab.OnScreen, "Stats overlay", "Stats", com.joeysretro.joey64.onscreen.StatsMode.entries.map { it.label }),
        r(SettingsTab.OnScreen, "Stats overlay", "Layout", com.joeysretro.joey64.onscreen.StatsLayout.entries.map { it.label }),
        r(SettingsTab.OnScreen, "Stats overlay", "Graph", com.joeysretro.joey64.onscreen.StatsGraph.entries.map { it.label }),
        r(SettingsTab.OnScreen, "Stats overlay", "Position", com.joeysretro.joey64.onscreen.StatsCorner.entries.map { it.label }),
        r(SettingsTab.OnScreen, "Stats overlay", "Size", com.joeysretro.joey64.onscreen.StatsSize.entries.map { it.label }),
        r(SettingsTab.OnScreen, "Stats overlay", "What it shows"),
        r(SettingsTab.OnScreen, "Pop-ups", "Save states", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Screenshots", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Reset", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Hotkey changes", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Speed", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Controller connected", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Start-up notes", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "GPU driver notes", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Achievement unlocks", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Achievement progress", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Game start banner", onOff),
        r(SettingsTab.OnScreen, "Pop-ups", "Always shown"),

        r(SettingsTab.Saves, "When you quit and play", "Auto save state on quit", onOff),
        r(SettingsTab.Saves, "When you quit and play", "Continue on Play", com.joeysretro.joey64.saves.ContinueOnPlay.entries.map { it.label }),
        r(SettingsTab.Saves, "When you quit and play", "Auto save states to keep"),
        r(SettingsTab.Saves, "Save backups", "Back up saves", com.joeysretro.joey64.saves.BackupWhen.entries.map { it.label }),
        r(SettingsTab.Saves, "Your data", "Back up Joey64"),
        r(SettingsTab.Saves, "Your data", "Restore a backup"),
        r(SettingsTab.Saves, "Your data", "Import from RetroArch"),
        r(SettingsTab.Saves, "Your data", "Import from M64Plus FZ"),
        r(SettingsTab.Saves, "Your data", "Data folder"),
        r(SettingsTab.Saves, "Advanced", "Recovery state"),

        r(SettingsTab.Library, "Show", "Sort by", listOf("Name", "Recently played", "Most played", "Recently added", "Favourites first")),
        r(SettingsTab.Library, "Show", "Regions", listOf("USA", "Europe", "Japan", "One version per game", "Betas and demos")),
        r(SettingsTab.Library, "Show", "Hidden games"),
        r(SettingsTab.Library, "Covers", "Cover size", listOf("Small", "Medium", "Large")),
        r(SettingsTab.Library, "Covers", "Names"),
        r(SettingsTab.Library, "Covers", "Name style", listOf("Short", "Full")),
        r(SettingsTab.Library, "Covers", "Tidy names", onOff),
        r(SettingsTab.Library, "Games", "ROM folders"),
        r(SettingsTab.Library, "Games", "Look for new games"),
        r(SettingsTab.Library, "Games", "Look now"),
        r(SettingsTab.Library, "BIOS", "64DD BIOS"),
        r(SettingsTab.Library, "Downloads", "Download box art", onOff),
        r(SettingsTab.Library, "Downloads", "Box art quality", listOf("High", "Low")),
        r(SettingsTab.Library, "Downloads", "Download cheats", onOff),

        r(SettingsTab.RetroAchievements, "Account", "Achievements", onOff),
        r(SettingsTab.RetroAchievements, "Account", "Offline unlocks", listOf("Joey64", "RAOfflineProxy")),
        r(SettingsTab.RetroAchievements, "Account", "Sign out"),
        r(SettingsTab.RetroAchievements, "Play", "Hardcore", onOff),
        r(SettingsTab.RetroAchievements, "Play", "Encore mode", onOff),
        r(SettingsTab.RetroAchievements, "Play", "Spectator mode", onOff),
        r(SettingsTab.RetroAchievements, "Play", "Unofficial achievements", onOff),
        r(SettingsTab.RetroAchievements, "More", "Screenshot on unlock", onOff),
        r(SettingsTab.RetroAchievements, "More", "Save badges for offline", onOff),
        r(SettingsTab.RetroAchievements, "More", "Rich presence", onOff),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Unlocks", onOff),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Progress", onOff),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Challenge badges", onOff),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Leaderboards", onOff),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Game start summary", onOff),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Pop-up place"),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Badge place"),
        r(SettingsTab.RetroAchievements, "Pop-ups", "Pop-ups stay for"),
        r(SettingsTab.RetroAchievements, "Sound", "Unlock sound", listOf("None", "Joey64 chime", "Soft ping", "Coin", "Your own sound")),
        r(SettingsTab.RetroAchievements, "Sound", "Volume"),

        r(SettingsTab.About, "", "Check for updates"),
        r(SettingsTab.About, "", "Copy device info"),
        r(SettingsTab.About, "", "Share logs"),
        r(SettingsTab.About, "Reports", "Send reports", onOff),
        r(SettingsTab.About, "Reports", "Ask for save states", onOff),
        r(SettingsTab.About, "Licence", "Source code"),
        r(SettingsTab.About, "Credits", "Open-source licences"),
    ) }

    /** The tabs a game can have its own of (the chip's tabs). */
    val GAME_TABS = setOf(SettingsTab.Video, SettingsTab.Emulation, SettingsTab.Audio)

    /** "Video › Look", or the tab alone for rows above any section. */
    fun place(row: SearchRow) = if (row.section.isEmpty()) row.tab.label else "${row.tab.label} › ${row.section}"

    /**
     * The rows whose name, or one of whose choices, holds [query] (any case, spaces at the ends dropped), in tab order (as
     * the mockup lists them), and in each tab best first: a name starting with it, a word in the name starting with it,
     * the name holding it, then a choice starting with it (a word of it), then a choice holding it; row order after that. [gameOnly]: only rows a game can have its own of.
     * [otherTabs] with [gameOnly]: only the game tabs' (Video, Emulation, Audio) rows are held to that; the rest are all
     * listed (Settings with a game on its chip, release audit 0.2.13, M2).
     */
    fun search(query: String, gameOnly: Boolean = false, rows: List<SearchRow> = this.rows, otherTabs: Boolean = false): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<SearchHit>()
        for ((i, row) in rows.withIndex()) {
            if (gameOnly && !row.perGame && (!otherTabs || row.tab in GAME_TABS)) continue
            val at = row.label.indexOf(q, ignoreCase = true)
            if (at >= 0) {
                val rank = when { at == 0 -> 0; row.label[at - 1] == ' ' -> 1; else -> 2 }
                hits.add(SearchHit(row, at until at + q.length, null, null, row.tab.ordinal * 100_000 + rank * 1000 + i))
                continue
            }
            var best: SearchHit? = null
            // Another name the row has on screen (a PAL game's "50 fps"): ranked as a name, shown as a choice line is.
            for (name in row.also) {
                val c = name.indexOf(q, ignoreCase = true)
                if (c < 0) continue
                val rank = if (c == 0 || name[c - 1] == ' ') 1 else 2
                val score = row.tab.ordinal * 100_000 + rank * 1000 + i
                if (best == null || score < best.rank) best = SearchHit(row, null, name, c until c + q.length, score)
            }
            if (best != null) { hits.add(best); continue }
            for (ch in row.choices) {
                val c = ch.indexOf(q, ignoreCase = true)
                if (c < 0) continue
                val rank = if (c == 0 || ch[c - 1] == ' ') 3 else 4
                val score = row.tab.ordinal * 100_000 + rank * 1000 + i
                if (best == null || score < best.rank) best = SearchHit(row, null, ch, c until c + q.length, score)
            }
            best?.let(hits::add)
        }
        return hits.sortedBy { it.rank }
    }

    /** The row's value now (null for rows with none kept in a store). */
    fun value(row: SearchRow, video: VideoSettings?, emu: EmuSettings?, audio: AudioSettings?): String? = when {
        row.video != null && video != null -> row.video.invoke(video)
        row.emu != null && emu != null -> row.emu.invoke(emu)
        row.audio != null && audio != null -> row.audio.invoke(audio)
        else -> null
    }
}
