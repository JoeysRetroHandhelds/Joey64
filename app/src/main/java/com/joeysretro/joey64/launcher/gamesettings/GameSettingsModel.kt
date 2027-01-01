package com.joeysretro.joey64.launcher.gamesettings

import android.content.Context
import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.audio.AudioChoices
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioSettings
import com.joeysretro.joey64.audio.AudioStore
import com.joeysretro.joey64.controls.ControlsStore
import com.joeysretro.joey64.controls.InputNames
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.PlayerSetup
import com.joeysretro.joey64.controls.StickFeel
import com.joeysretro.joey64.emulation.EmuChoices
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuSettings
import com.joeysretro.joey64.emulation.EmuStore
import com.joeysretro.joey64.launcher.text.ContextWords
import com.joeysretro.joey64.launcher.text.Words
import com.joeysretro.joey64.launcher.screens.feelLabel
import com.joeysretro.joey64.launcher.screens.feelValue
import com.joeysretro.joey64.launcher.screens.sharpenValue
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import com.joeysretro.joey64.video.VideoStore
import java.io.File

/** The parts a game can have its own settings in. */
enum class GamePart(@StringRes val label: Int) { Video(R.string.settings_tab_video), Emulation(R.string.settings_tab_emulation), Audio(R.string.settings_tab_audio), Controls(R.string.rail_controls) }

/**
 * One row a game changed (Game settings' right column, mockup 2026-11-07): [row] is where
 * A takes you: a Video tab row id ("res", "col", "adv:renderer", "filters:look"), an [EmuKey]'s or
 * [AudioKey]'s name, or "p<player>" for Controls, whose row there is called [label].
 */
data class GameChange(val part: GamePart, val name: String, val value: String, val allGames: String, val row: String, val label: String? = null)

data class GameSummary(val changes: List<GameChange>, private val words: Words) {
    fun count(p: GamePart) = changes.count { it.part == p }
    val total get() = changes.size
    /** The library's and pause menu's value: "3 changed", or "Global" (2026-11-13: was "Same as All games"). */
    val label get() = changed(total)
    fun partLabel(p: GamePart) = changed(count(p))
    private fun changed(n: Int) = if (n == 0) words.get(R.string.settings_global) else words.plural(R.plurals.game_settings_changed, n, n)
}

/**
 * Game settings (mockup 2026-11-07: scratchpad build_gameset.py): what a game has of its own
 * in Video, Audio and Controls, Reset to All games, Copy to another game. Pure over the three
 * stores, so it's tested on the JVM. Cheats, saves and states are never touched.
 */
class GameSettingsModel(private val video: VideoStore, private val emu: EmuStore, private val audio: AudioStore, private val controls: ControlsStore,
                        /** Touch controls are part of Controls (touch controls mockup 2026-11-09). */
                        private val touch: com.joeysretro.joey64.touch.TouchStore,
                        /** The words the change list is written in. */
                        private val words: Words) {
    constructor(context: Context) : this(VideoStore(context), EmuStore(context), AudioStore(context), ControlsStore(context), com.joeysretro.joey64.touch.TouchStore(context), ContextWords(context))
    constructor(dir: File, words: Words) : this(VideoStore(File(dir, "video")), EmuStore(File(dir, "emulation"), File(dir, "video")), AudioStore(File(dir, "audio")),
        ControlsStore(File(dir, "controls")), com.joeysretro.joey64.touch.TouchStore(File(File(dir, "controls"), "touch")), words)

    fun summary(saveName: String): GameSummary =
        GameSummary(videoChanges(saveName) + emuChanges(saveName) + audioChanges(saveName) + controlsChanges(saveName), words)

    /** The parts [saveName] has of its own. */
    fun parts(saveName: String): Set<GamePart> = buildSet {
        if (!video.game(saveName).isNullOrEmpty()) add(GamePart.Video)
        if (!emu.game(saveName).isNullOrEmpty()) add(GamePart.Emulation)
        if (!audio.game(saveName).isNullOrEmpty()) add(GamePart.Audio)
        if (controlsChanges(saveName).isNotEmpty()) add(GamePart.Controls)
    }

    /** Reset to All games: the game's own Video, Emulation, Audio and Controls files go. */
    fun reset(saveName: String) {
        video.removeGame(saveName); emu.removeGame(saveName); audio.removeGame(saveName); controls.removeGame(saveName); touch.removeGame(saveName)
    }

    /** Copy to another game: each part in [parts] replaces [to]'s (no mixing); a part [from] has none of clears [to]'s. */
    fun copy(from: String, to: String, parts: Set<GamePart>) {
        if (from == to) return
        if (GamePart.Video in parts) video.saveGame(to, video.game(from).orEmpty())
        if (GamePart.Emulation in parts) emu.saveGame(to, emu.game(from).orEmpty())
        if (GamePart.Audio in parts) audio.saveGame(to, audio.game(from).orEmpty())
        if (GamePart.Controls in parts) controls.game(from)?.let { controls.saveGame(to, it, from = from) } ?: controls.removeGame(to)
        if (GamePart.Controls in parts) touch.game(from)?.let { touch.saveGame(to, it, from = from) } ?: touch.removeGame(to)
    }

    // ---- what changed ----

    internal fun videoChanges(save: String, global: Map<VideoKey, String> = video.all()): List<GameChange> {
        val own = video.game(save).orEmpty()
        if (own.isEmpty()) return emptyList()
        val all = VideoSettings.resolve(global, null)
        val g = VideoSettings.resolve(global, own)
        val out = ArrayList<GameChange>()
        fun one(k: VideoKey, @StringRes name: Int, row: String) {
            if (k in own) out += GameChange(GamePart.Video, words.get(name), VideoChoices.label(words, k, g[k]), VideoChoices.label(words, k, all[k]), row)
        }
        one(VideoKey.Resolution, R.string.video_row_resolution, "res")
        one(VideoKey.Aspect, R.string.video_row_aspect, "asp")
        one(VideoKey.Crop, R.string.video_row_crop, "crop")
        one(VideoKey.Trim, R.string.crop_trim, "crop")
        one(VideoKey.CropHow, R.string.crop_how, "crop")
        one(VideoKey.Zoom, R.string.crop_how_zoom, "crop")
        one(VideoKey.Widescreen, R.string.video_row_widescreen, "ws")
        one(VideoKey.HudPosition, R.string.video_row_hud_position, "hud")
        one(VideoKey.Fps, R.string.video_row_60fps, "fps")
        one(VideoKey.Interp, R.string.video_row_interp, "interp")
        one(VideoKey.InterpTo, R.string.video_row_interp_to, "interpto")
        one(VideoKey.Integer, R.string.video_row_integer, "int")
        one(VideoKey.Orientation, R.string.video_row_orientation, "ori")
        one(VideoKey.Hints, R.string.video_row_hints, "hints")
        one(VideoKey.Cutout, R.string.video_row_cutout, "cut")
        if (COLOUR.any { it in own }) out += GameChange(GamePart.Video, words.get(R.string.video_row_colour), colour(g), colour(all), "col")
        // The Picture rows (settings audit 2026-12-10: a game's own shader, sides or overlay wasn't listed, so the page
        // said Global and Reset / Copy were greyed while the game played with its own).
        if (SHADER.any { it in own }) out += GameChange(GamePart.Video, words.get(R.string.video_row_shader),
            com.joeysretro.joey64.video.Picture.rowLabel(words, g), com.joeysretro.joey64.video.Picture.rowLabel(words, all), "sh")
        if (SIDES.any { it in own }) out += GameChange(GamePart.Video, words.get(R.string.video_row_sides),
            com.joeysretro.joey64.video.Picture.sidesLabel(words, g, false), com.joeysretro.joey64.video.Picture.sidesLabel(words, all, false), "sd")
        if (OVERLAY.any { it in own }) out += GameChange(GamePart.Video, words.get(R.string.video_row_overlay),
            com.joeysretro.joey64.video.Picture.overlayLabel(words, g), com.joeysretro.joey64.video.Picture.overlayLabel(words, all), "ov")
        if (VideoKey.Sharpen in own || VideoKey.SharpenStrength in own) out += GameChange(GamePart.Video, words.get(R.string.video_row_sharpening), sharpenValue(words, g), sharpenValue(words, all), "shp")
        if (VideoKey.TexPack in own) out += GameChange(GamePart.Video, words.get(R.string.texpack_title_one),
            words.get(when { g[VideoKey.TexPack] == "off" -> R.string.texpack_none; g[VideoKey.TexPack] == "on" -> R.string.texpack_auto; else -> R.string.game_settings_pack_picked }),
            words.get(if (all[VideoKey.TexPack] == "off") R.string.common_off else R.string.common_on), "tex")
        one(VideoKey.Hdr, R.string.video_row_hdr, "hdr")
        one(VideoKey.Bfi, R.string.video_row_bfi, "bfi")
        one(VideoKey.Renderer, R.string.video_row_renderer, "adv:renderer")
        one(VideoKey.Driver, R.string.video_row_driver, "adv:driver")
        one(VideoKey.Pacing, R.string.video_row_pacing, "adv:pacing")
        // Look is one row, though it sets several filters (mockup screen 2).
        if (VideoKey.LOOK_KEYS.any { it in own }) out += GameChange(GamePart.Video, words.get(R.string.video_look), look(g), look(all), "filters:look")
        one(VideoKey.Deinterlace, R.string.video_filter_di, "filters:di")
        one(VideoKey.Supersample, R.string.video_filter_ss, "filters:ss")
        one(VideoKey.NativeTexLod, R.string.video_filter_lod, "filters:lod")
        one(VideoKey.NativeTexRect, R.string.video_filter_tr_row, "filters:tr")
        return out
    }

    private fun emuChanges(save: String): List<GameChange> {
        val own = emu.game(save).orEmpty()
        val all = EmuSettings.resolve(emu.all(), null)
        return EmuKey.entries.filter { it in own }.map { k ->
            GameChange(GamePart.Emulation, words.get(when (k) {
                EmuKey.Overclock -> R.string.emulation_row_overclock; EmuKey.CpuCore -> R.string.emulation_row_cpu_core
                EmuKey.ExpansionPak -> R.string.emulation_row_expansion_pak; EmuKey.Thermal -> R.string.emulation_row_thermal
                EmuKey.RunAhead -> R.string.emulation_row_run_ahead; EmuKey.FrameSkip -> R.string.emulation_row_frame_skip
                EmuKey.RunAheadMethod -> R.string.emulation_row_run_ahead_method
                EmuKey.ViRefresh -> R.string.emulation_row_vi_refresh
                EmuKey.SaveType -> R.string.emulation_row_save_type
            }), EmuChoices.label(words, k, own.getValue(k)), EmuChoices.label(words, k, all[k]), k.name)
        }
    }

    private fun audioChanges(save: String): List<GameChange> {
        val own = audio.game(save).orEmpty()
        val all = AudioSettings.resolve(audio.all(), null)
        return AudioKey.PER_GAME.filter { it in own }.map { k ->
            GameChange(GamePart.Audio, words.get(if (k == AudioKey.Volume) R.string.audio_row_volume else R.string.audio_row_latency),
                AudioChoices.label(words, k, own.getValue(k)), AudioChoices.label(words, k, all[k]), k.name)
        }
    }

    private fun controlsChanges(save: String): List<GameChange> {
        val out = ArrayList<GameChange>()
        touch.game(save)?.let { t -> out += touchChanges(t, touch.all(), touch.ownRows(save)) }
        val g = controls.game(save) ?: return out
        val all = controls.all()
        val own = controls.ownRows(save)
        for (p in 0..3) {
            val mine = g.players[p].copy(device = all.players[p].device)
            val base = all.players[p]
            // Saved as the game's, the same as All games' now or not: it stays when All games changes.
            val rows = own[p]
            for (r in rows) out += GameChange(GamePart.Controls, words.get(R.string.game_settings_player_row, p + 1, rowName(r)), rowValue(mine, r), rowValue(base, r), "p$p", shownAs(r))
        }
        return out
    }

    private fun touchChanges(t: com.joeysretro.joey64.touch.TouchSettings, all: com.joeysretro.joey64.touch.TouchSettings, ch: Set<String>): List<GameChange> {
        fun v(s: com.joeysretro.joey64.touch.TouchSettings, row: String) = when (row) {
            com.joeysretro.joey64.touch.TouchSettings.ROW_PAGE -> words.get(s.pageSize.label)
            com.joeysretro.joey64.touch.TouchSettings.ROW_SHOW -> words.get(s.show.label)
            com.joeysretro.joey64.touch.TouchSettings.ROW_OPACITY -> pct(s.opacity)
            com.joeysretro.joey64.touch.TouchSettings.ROW_COLOURS -> words.get(s.colours.label)
            com.joeysretro.joey64.touch.TouchSettings.ROW_HAPTICS -> onOff(s.haptics)
            com.joeysretro.joey64.touch.TouchSettings.ROW_HIDE -> com.joeysretro.joey64.touch.TouchSettings.hideLabel(words, s.hideAfter)
            com.joeysretro.joey64.touch.TouchSettings.ROW_STICK -> words.get(s.stick.label)
            com.joeysretro.joey64.touch.TouchSettings.ROW_SENS -> pct(s.sensitivity)
            com.joeysretro.joey64.touch.TouchSettings.ROW_DEAD -> pct(s.deadZone)
            com.joeysretro.joey64.touch.TouchSettings.ROW_FULL -> pct(s.fullAt)
            com.joeysretro.joey64.touch.TouchSettings.ROW_SLIDE -> onOff(s.slide)
            else -> words.get(if (s === t) R.string.picture_its_own else R.string.settings_global)
        }
        val names = listOf(com.joeysretro.joey64.touch.TouchSettings.ROW_SHOW to R.string.touch_row_show, com.joeysretro.joey64.touch.TouchSettings.ROW_OPACITY to R.string.touch_row_opacity,
            com.joeysretro.joey64.touch.TouchSettings.ROW_COLOURS to R.string.touch_row_colours,
            com.joeysretro.joey64.touch.TouchSettings.ROW_HAPTICS to R.string.touch_row_haptics, com.joeysretro.joey64.touch.TouchSettings.ROW_HIDE to R.string.touch_row_hide,
            com.joeysretro.joey64.touch.TouchSettings.ROW_LANDSCAPE to R.string.touch_row_landscape, com.joeysretro.joey64.touch.TouchSettings.ROW_PORTRAIT to R.string.touch_row_portrait,
            com.joeysretro.joey64.touch.TouchSettings.ROW_PAGE to R.string.touch_row_page_size,
            com.joeysretro.joey64.touch.TouchSettings.ROW_STICK to R.string.touch_row_stick, com.joeysretro.joey64.touch.TouchSettings.ROW_SENS to R.string.touch_row_sensitivity,
            com.joeysretro.joey64.touch.TouchSettings.ROW_DEAD to R.string.touch_row_dead_zone, com.joeysretro.joey64.touch.TouchSettings.ROW_FULL to R.string.touch_row_full_speed,
            com.joeysretro.joey64.touch.TouchSettings.ROW_SLIDE to R.string.touch_row_slide)
        return names.filter { it.first in ch }.map { (row, name) -> GameChange(GamePart.Controls, words.get(R.string.game_settings_touch_row, words.get(name)), v(t, row), v(all, row), TOUCH_CHANGE + row, words.get(name)) }
    }

    /** The row of a player's page [r] is on, by its name there: a direction's is its group, a Stick feel setting's is Stick feel. */
    private fun shownAs(r: String): String {
        val b = N64Button.entries.firstOrNull { it.name == r }
        return when {
            r in StickFeel.ROWS -> words.get(R.string.controls_row_stick_feel)
            b != null && b in N64Button.DPAD -> words.get(R.string.controls_group_dpad)
            b != null && b in N64Button.C -> words.get(R.string.controls_row_c_buttons)
            else -> rowName(r)
        }
    }

    private fun rowName(r: String) = when (r) {
        "Stick" -> words.get(R.string.controls_row_stick); "DeadZone" -> words.get(R.string.controls_row_dead_zone); "Pak" -> words.get(R.string.controls_row_pak)
        "RumbleOn" -> words.get(R.string.controls_row_rumble_on); "RumbleStrength" -> words.get(R.string.controls_row_rumble_strength)
        "Tap" -> words.get(R.string.controls_row_tap); "Turbo" -> words.get(R.string.controls_row_turbo); "Macros" -> words.get(R.string.controls_row_macros)
        "CHold" -> words.get(R.string.controls_row_c_hold); "Second" -> words.get(R.string.second_pad)
        in StickFeel.ROWS -> words.get(R.string.game_settings_stick_feel_row, feelLabel(words, r))
        else -> N64Button.entries.firstOrNull { it.name == r }?.let { b ->
            // The D-pad and C directions by their row's own word ("Up"), as before; the letters and Start are the N64's.
            when (b) {
                N64Button.DUp, N64Button.CUp -> words.get(R.string.controls_dir_up); N64Button.DDown, N64Button.CDown -> words.get(R.string.controls_dir_down)
                N64Button.DLeft, N64Button.CLeft -> words.get(R.string.controls_dir_left); N64Button.DRight, N64Button.CRight -> words.get(R.string.controls_dir_right)
                else -> b.label
            }
        } ?: r
    }

    private fun rowValue(s: PlayerSetup, r: String) = when (r) {
        "Stick" -> words.get(s.stick.label); "DeadZone" -> pct(s.deadZone); "Pak" -> words.get(s.pak.label)
        in StickFeel.ROWS -> feelValue(words, s.feel, r)
        else -> OwnSettings.controlValue(words, s, r)
    }

    private fun colour(v: VideoSettings) = words.get(if (COLOUR.all { v[it] == it.default }) R.string.video_colour_default else R.string.video_colour_changed)
    private fun pct(n: Int) = words.get(R.string.game_settings_percent, n)
    private fun onOff(on: Boolean) = words.get(if (on) R.string.common_on else R.string.common_off)
    private fun look(v: VideoSettings) = v.lookLabel(words)

    private companion object {
        // Colour-blind help sits in the Colour row (VideoTab.COLOUR_ROW_KEYS).
        val COLOUR = listOf(VideoKey.Brightness, VideoKey.Contrast, VideoKey.Saturation, VideoKey.Gamma, VideoKey.ColourBlind)
        val SHADER = listOf(VideoKey.Shader, VideoKey.ShaderParams, VideoKey.ShaderScale, VideoKey.ShaderResolution, VideoKey.SlangParams)
        val SIDES = listOf(VideoKey.Sides, VideoKey.SidesImage, VideoKey.SidesPlace, VideoKey.SidesRa, VideoKey.SidesRaOther)
        val OVERLAY = listOf(VideoKey.Overlay, VideoKey.OverlayImage, VideoKey.OverlayOpacity)
    }
}

/** A game the Game settings page is for: its save name (the files' name) and the title shown. */
data class GameRef(val saveName: String, val title: String)

/** A changed touch row's [GameChange.row]: this and the row's own id. */
internal const val TOUCH_CHANGE = "touch:"
