package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.theme.ConsoleColour
import com.joeysretro.joey64.audio.AudioChoices
import com.joeysretro.joey64.audio.AudioKey
import com.joeysretro.joey64.audio.AudioSettings
import com.joeysretro.joey64.emulation.EmuChoices
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.emulation.EmuSettings
import com.joeysretro.joey64.video.VideoChoices
import com.joeysretro.joey64.video.VideoKey
import com.joeysretro.joey64.video.VideoSettings
import androidx.annotation.StringRes
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/**
 * Settings search (setsearch mockup 2026-12-06, joey64-notes docs/img/setsearch.png,
 * Y is Search everywhere): every row on the Settings tabs, found by its name or by one of its choices' names, with its
 * tab and section, and its value now where the row has one in a store.
 *
 * The list is kept by hand beside the tabs: rows and sections are the tabs' own string resources, and SettingsSearchTest
 * checks that each one is still used in its tab's source, so a renamed or moved row fails the build's tests instead of
 * going missing from search.
 */
class SearchRow(
    /** Null routes to the player page in Controls, outside the Settings tabs. */
    val tab: SettingsTab?,
    /** The section's and the row's names as the tab writes them (0: above any section). */
    @StringRes val sectionRes: Int,
    @StringRes val labelRes: Int,
    /** [sectionRes] and [labelRes] read through the [Words] the list was made with. */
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
    private fun vk(words: Words, k: VideoKey) = VideoChoices.of(k).map { it.label(words) }
    private fun ek(words: Words, k: EmuKey) = EmuChoices.of(k).map { it.label(words) }
    private fun ak(words: Words, k: AudioKey) = AudioChoices.of(k).map { it.label(words) }

    /** Every row, in tab order, with its names read through [words] (the tabs' own string resources). */
    fun rows(words: Words): List<SearchRow> {
        fun t(@StringRes id: Int) = words.get(id)
        val onOff = listOf(t(R.string.common_on), t(R.string.common_off))
        fun row(tab: SettingsTab?, section: Int, label: Int, choices: List<String> = emptyList(), perGame: Boolean = false,
                      video: ((VideoSettings) -> String)? = null, emu: ((EmuSettings) -> String)? = null, audio: ((AudioSettings) -> String)? = null,
                      also: List<String> = emptyList()) =
            SearchRow(tab, section, label, if (section == 0) "" else t(section), t(label), choices, perGame, video, emu, audio, also)
        fun v(section: Int, label: Int, k: VideoKey, choices: List<String> = vk(words, k)) =
            row(SettingsTab.Video, section, label, choices, perGame = true, video = { VideoChoices.label(words, k, it[k]) })
        fun e(section: Int, label: Int, k: EmuKey, perGame: Boolean = true) =
            row(SettingsTab.Emulation, section, label, ek(words, k), perGame = perGame, emu = { EmuChoices.label(words, k, it[k]) })
        fun a(section: Int, label: Int, k: AudioKey) =
            row(SettingsTab.Audio, section, label, ak(words, k), perGame = k in AudioKey.PER_GAME, audio = { AudioChoices.label(words, k, it[k]) })
        fun r(tab: SettingsTab, section: Int, label: Int, choices: List<String> = emptyList()) = row(tab, section, label, choices)

        return listOf(
            r(SettingsTab.Appearance, R.string.appearance_section_language, R.string.appearance_row_language,
                listOf(t(R.string.appearance_choice_language_system)) +
                    com.joeysretro.joey64.launcher.text.AppLanguage.choices().drop(1).map { com.joeysretro.joey64.launcher.text.AppLanguage.name(it) }),
            r(SettingsTab.Appearance, R.string.appearance_section_language, R.string.appearance_row_keyboard, com.joeysretro.joey64.launcher.components.KeyboardChoice.entries.map { t(it.label) }),
            r(SettingsTab.Appearance, R.string.appearance_section_theme, R.string.appearance_row_theme, com.joeysretro.joey64.launcher.theme.ThemeChoice.entries.map { t(it.label) }),
            r(SettingsTab.Appearance, R.string.appearance_section_theme, R.string.appearance_row_colours, ConsoleColour.entries.map { it.title }),
            r(SettingsTab.Appearance, R.string.appearance_section_during_play, R.string.appearance_row_popups),

            v(R.string.video_section_picture, R.string.video_row_resolution, VideoKey.Resolution),
            v(R.string.video_section_picture, R.string.video_row_aspect, VideoKey.Aspect),
            row(SettingsTab.Video, R.string.video_section_picture, R.string.video_row_crop, listOf(t(R.string.common_off), t(R.string.settings_search_choice_thin), t(R.string.settings_search_choice_normal), t(R.string.settings_search_choice_wide), t(R.string.settings_search_choice_widest), t(R.string.crop_exact), t(R.string.crop_how_zoom)), perGame = true),
            row(SettingsTab.Video, R.string.video_section_picture, R.string.video_row_widescreen, perGame = true),
            row(SettingsTab.Video, R.string.video_section_picture, R.string.video_row_60fps, perGame = true, also = listOf(t(R.string.video_row_50fps))),
            v(R.string.video_section_picture, R.string.video_row_interp, VideoKey.Interp),
            v(R.string.video_section_picture, R.string.video_row_interp_to, VideoKey.InterpTo),
            row(SettingsTab.Video, R.string.video_section_picture, R.string.video_row_ls_file, perGame = true),
            v(R.string.video_section_picture, R.string.video_row_integer, VideoKey.Integer),
            v(R.string.video_section_picture, R.string.video_row_orientation, VideoKey.Orientation),
            row(SettingsTab.Video, R.string.video_section_picture, R.string.video_row_other, vk(words, VideoKey.OtherScreen),
                video = { VideoChoices.label(words, VideoKey.OtherScreen, it[VideoKey.OtherScreen]) }),
            v(R.string.video_section_picture, R.string.video_row_cutout, VideoKey.Cutout),
            row(SettingsTab.Video, R.string.video_section_look, R.string.video_row_colour, listOf(t(R.string.video_brightness), t(R.string.video_contrast), t(R.string.video_saturation), t(R.string.video_gamma), t(R.string.video_colour_blind)), perGame = true,
                video = { s -> t(if (COLOUR_ROW_KEYS.all { s[it] == it.default }) R.string.video_colour_default else R.string.video_colour_changed) }),
            row(SettingsTab.Video, R.string.video_section_look, R.string.video_row_sharpening, vk(words, VideoKey.Sharpen), perGame = true, video = { VideoChoices.label(words, VideoKey.Sharpen, it[VideoKey.Sharpen]) }),
            row(SettingsTab.Video, R.string.video_section_look, R.string.video_row_shader, listOf(t(R.string.settings_search_choice_sharp_pixels), t(R.string.settings_search_choice_smooth), t(R.string.settings_search_choice_crt_light), t(R.string.settings_search_choice_crt_heavy), t(R.string.settings_search_choice_lcd_grid), t(R.string.settings_search_choice_ntsc),
                t(R.string.picture_your_presets), t(R.string.picture_your_own_preset)), perGame = true, video = { com.joeysretro.joey64.video.Picture.rowLabel(words, it, emptySet()) }),
            row(SettingsTab.Video, R.string.video_section_look, R.string.video_row_texture_packs, perGame = true, also = listOf(t(R.string.texpack_title_one))),
            row(SettingsTab.Video, R.string.video_section_look, R.string.video_row_sides, listOf(t(R.string.picture_sides_blur), t(R.string.picture_sides_frame), t(R.string.picture_your_own_image), t(R.string.picture_sides_retroarch)), perGame = true,
                video = { com.joeysretro.joey64.video.Picture.sidesLabel(words, it, false) }),
            row(SettingsTab.Video, R.string.video_section_look, R.string.video_row_overlay, perGame = true, video = { com.joeysretro.joey64.video.Picture.overlayLabel(words, it) }),
            v(R.string.video_section_look, R.string.video_row_hdr, VideoKey.Hdr),
            r(SettingsTab.Video, R.string.video_section_look, R.string.video_row_hdr_calibrate),
            r(SettingsTab.Video, R.string.video_section_look, R.string.video_row_hdr_peak),
            r(SettingsTab.Video, R.string.video_section_look, R.string.video_row_hdr_white),
            v(R.string.video_section_look, R.string.video_row_bfi, VideoKey.Bfi),
            v(R.string.video_section_advanced, R.string.video_row_renderer, VideoKey.Renderer),
            v(R.string.video_section_advanced, R.string.video_row_driver, VideoKey.Driver),
            v(R.string.video_section_advanced, R.string.video_row_pacing, VideoKey.Pacing),
            row(SettingsTab.Video, R.string.video_section_advanced, R.string.video_row_filters, VideoChoices.look.map { it.label(words) } + listOf(t(R.string.settings_search_choice_deinterlace), t(R.string.video_filter_ss)),
                perGame = true, video = { it.lookLabel(words) }),

            e(R.string.emulation_section_console, R.string.emulation_row_expansion_pak, EmuKey.ExpansionPak),
            e(R.string.emulation_section_console, R.string.emulation_row_save_type, EmuKey.SaveType),
            r(SettingsTab.Emulation, R.string.emulation_section_speed, R.string.emulation_row_ff_speed),
            r(SettingsTab.Emulation, R.string.emulation_section_speed, R.string.emulation_row_ff_mode, com.joeysretro.joey64.controls.FastForwardMode.entries.map { t(it.label) }),
            r(SettingsTab.Emulation, R.string.emulation_section_speed, R.string.emulation_row_slow_speed),
            r(SettingsTab.Emulation, R.string.emulation_section_speed, R.string.emulation_row_slow_mode, com.joeysretro.joey64.controls.SlowMode.entries.map { t(it.label) }),
            r(SettingsTab.Emulation, R.string.emulation_section_speed, R.string.emulation_row_rewind, onOff),
            r(SettingsTab.Emulation, R.string.emulation_section_speed, R.string.emulation_row_rewind_back),
            e(R.string.emulation_section_speed, R.string.emulation_row_thermal, EmuKey.Thermal, perGame = false),
            e(R.string.emulation_section_advanced, R.string.emulation_row_run_ahead, EmuKey.RunAhead),
            e(R.string.emulation_section_advanced, R.string.emulation_row_run_ahead_method, EmuKey.RunAheadMethod),
            e(R.string.emulation_section_advanced, R.string.emulation_row_frame_skip, EmuKey.FrameSkip),
            e(R.string.emulation_section_advanced, R.string.emulation_row_overclock, EmuKey.Overclock),
            e(R.string.emulation_section_advanced, R.string.emulation_row_cpu_core, EmuKey.CpuCore),
            e(R.string.emulation_section_advanced, R.string.emulation_row_vi_refresh, EmuKey.ViRefresh),

            row(SettingsTab.Audio, R.string.audio_section_sound, R.string.audio_row_volume, perGame = true, audio = { "${it.volume}%" }),
            a(R.string.audio_section_sound, R.string.audio_row_mute, AudioKey.Mute),
            a(R.string.audio_section_sound, R.string.audio_row_mono, AudioKey.Mono),
            a(R.string.audio_section_sound, R.string.audio_row_apps, AudioKey.Apps),
            a(R.string.audio_section_fast_forward, R.string.audio_row_ff_sound, AudioKey.FfSound),
            a(R.string.audio_section_fast_forward, R.string.audio_row_keep_pitch, AudioKey.KeepPitch),
            a(R.string.audio_section_advanced, R.string.audio_row_latency, AudioKey.Latency),

            r(SettingsTab.OnScreen, R.string.onscreen_section_stats, R.string.onscreen_row_stats, com.joeysretro.joey64.onscreen.StatsMode.entries.map { t(it.label) }),
            r(SettingsTab.OnScreen, R.string.onscreen_section_stats, R.string.onscreen_row_background, com.joeysretro.joey64.onscreen.StatsBackground.entries.map { t(it.label) }),
            r(SettingsTab.OnScreen, R.string.onscreen_section_stats, R.string.onscreen_row_graph, com.joeysretro.joey64.onscreen.StatsGraph.entries.map { t(it.label) }),
            r(SettingsTab.OnScreen, R.string.onscreen_section_stats, R.string.onscreen_row_position, com.joeysretro.joey64.onscreen.StatsCorner.entries.map { t(it.label) }),
            r(SettingsTab.OnScreen, R.string.onscreen_section_stats, R.string.onscreen_row_size, com.joeysretro.joey64.onscreen.StatsSize.entries.map { t(it.label) }),
            r(SettingsTab.OnScreen, R.string.onscreen_section_stats, R.string.onscreen_row_lines),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_save_states, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_screenshots, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_reset, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_hotkeys, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_speed, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_controller, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_startup, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_gpu_notes, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_ach_unlocks, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_ach_progress, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_start_banner, onOff),
            r(SettingsTab.OnScreen, R.string.onscreen_section_popups, R.string.onscreen_row_always),

            r(SettingsTab.Saves, R.string.saves_section_quit, R.string.saves_row_auto_state, onOff),
            r(SettingsTab.Saves, R.string.saves_section_quit, R.string.saves_row_continue, com.joeysretro.joey64.saves.ContinueOnPlay.entries.map { t(it.label) }),
            r(SettingsTab.Saves, R.string.saves_section_quit, R.string.saves_row_keep),
            r(SettingsTab.Saves, R.string.saves_section_states, R.string.saves_row_increment, onOff),
            r(SettingsTab.Saves, R.string.saves_section_states, R.string.saves_row_increment_keep),
            r(SettingsTab.Saves, R.string.saves_section_backups, R.string.saves_row_back_up_saves, com.joeysretro.joey64.saves.BackupWhen.entries.map { t(it.label) }),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.saves_row_back_up_joey64),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.saves_row_restore),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.saves_row_import_ra),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.saves_row_import_fz),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.save_copy_row),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.saves_row_data_folder),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.storage_title),
            r(SettingsTab.Saves, R.string.saves_section_data, R.string.save_format_row, listOf(t(R.string.save_format_ra), t(R.string.save_format_rmg))),
            r(SettingsTab.Saves, R.string.saves_section_advanced, R.string.saves_row_recovery),
            r(SettingsTab.Saves, R.string.saves_section_advanced, R.string.saves_row_timed),

            r(SettingsTab.Library, R.string.library_tab_section_show, R.string.library_tab_row_sort, listOf(t(R.string.library_sort_name), t(R.string.library_sort_recently_played), t(R.string.library_sort_most_played), t(R.string.library_sort_recently_added), t(R.string.library_tab_favourites_first))),
            r(SettingsTab.Library, R.string.library_tab_section_show, R.string.library_tab_row_regions, listOf(t(R.string.settings_search_choice_usa), t(R.string.settings_search_choice_europe), t(R.string.settings_search_choice_japan), t(R.string.library_tab_one_version), t(R.string.library_tab_betas))),
            r(SettingsTab.Library, R.string.library_tab_section_show, R.string.library_tab_row_hidden),
            r(SettingsTab.Library, R.string.library_tab_section_covers, R.string.library_tab_row_cover_size, listOf(t(R.string.settings_search_choice_small), t(R.string.settings_search_choice_medium), t(R.string.settings_search_choice_large))),
            r(SettingsTab.Library, R.string.library_tab_section_covers, R.string.library_tab_row_names),
            r(SettingsTab.Library, R.string.library_tab_section_covers, R.string.library_tab_row_name_style, listOf(t(R.string.settings_search_choice_short), t(R.string.settings_search_choice_full))),
            r(SettingsTab.Library, R.string.library_tab_section_covers, R.string.library_tab_row_tidy, onOff),
            r(SettingsTab.Library, R.string.library_tab_section_games, R.string.library_tab_row_rom_folders),
            r(SettingsTab.Library, R.string.library_tab_section_games, R.string.library_tab_row_look_for),
            r(SettingsTab.Library, R.string.library_tab_section_games, R.string.library_tab_row_look_now),
            r(SettingsTab.Library, R.string.library_tab_section_bios, R.string.library_tab_row_bios_64dd),
            r(SettingsTab.Library, R.string.library_tab_section_downloads, R.string.library_tab_row_dl_box_art, onOff),
            r(SettingsTab.Library, R.string.library_tab_section_downloads, R.string.library_tab_row_box_art_quality, listOf(t(R.string.library_tab_quality_high), t(R.string.library_tab_quality_low))),
            r(SettingsTab.Library, R.string.library_tab_section_downloads, R.string.library_tab_row_dl_cheats, onOff),

            r(SettingsTab.RetroAchievements, R.string.ra_section_account, R.string.ra_row_achievements, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_account, R.string.ra_row_offline, listOf("Joey64", "RAOfflineProxy")),
            r(SettingsTab.RetroAchievements, R.string.ra_section_account, R.string.ra_row_web_key),
            r(SettingsTab.RetroAchievements, R.string.ra_section_account, R.string.ra_row_sign_out),
            r(SettingsTab.RetroAchievements, R.string.ra_section_play, R.string.ra_row_hardcore, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_play, R.string.ra_row_encore, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_play, R.string.ra_row_spectator, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_play, R.string.ra_row_unofficial, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_more, R.string.ra_row_screenshot, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_more, R.string.ra_row_badges, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_more, R.string.ra_row_rich_presence, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_unlocks, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_progress, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_challenge, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_leaderboards, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_start_summary, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_warning, onOff),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_popup_place),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_badge_place),
            r(SettingsTab.RetroAchievements, R.string.ra_section_popups, R.string.ra_row_stay),
            r(SettingsTab.RetroAchievements, R.string.ra_section_sound, R.string.ra_row_unlock_sound, listOf(t(R.string.settings_search_choice_sound_none), t(R.string.settings_search_choice_chime), t(R.string.settings_search_choice_soft_ping), t(R.string.settings_search_choice_coin), t(R.string.settings_search_choice_own_sound))),
            r(SettingsTab.RetroAchievements, R.string.ra_section_sound, R.string.ra_row_volume),

            r(SettingsTab.About, 0, R.string.about_row_check),
            r(SettingsTab.About, 0, R.string.about_row_copy),
            r(SettingsTab.About, 0, R.string.about_row_share_logs),
            r(SettingsTab.About, R.string.about_section_reports, R.string.about_row_send_reports, onOff),
            r(SettingsTab.About, R.string.about_section_reports, R.string.about_row_ask_states, onOff),
            r(SettingsTab.About, R.string.about_section_licence, R.string.about_row_source),
            r(SettingsTab.About, R.string.about_section_credits, R.string.about_row_oss),

            row(null, R.string.controls_section_controller, R.string.controls_row_controller, perGame = true),
            row(null, R.string.controls_section_dpad_c, R.string.controls_group_dpad, perGame = true),
            row(null, R.string.controls_section_dpad_c, R.string.controls_row_c_buttons, perGame = true),
            row(null, R.string.controls_section_stick, R.string.controls_row_stick, perGame = true),
            row(null, R.string.controls_section_stick, R.string.controls_row_dead_zone, perGame = true),
            row(null, R.string.controls_section_stick, R.string.controls_row_stick_feel, perGame = true),
            row(null, R.string.controls_section_pak, R.string.controls_row_pak, perGame = true),
            row(null, R.string.controls_section_pak, R.string.controls_row_rumble_on, perGame = true),
            row(null, R.string.controls_section_pak, R.string.controls_row_rumble_strength, perGame = true),
            row(null, R.string.controls_section_extras, R.string.controls_row_tap, perGame = true),
            row(null, R.string.controls_section_extras, R.string.controls_row_turbo, perGame = true),
            row(null, R.string.controls_section_extras, R.string.controls_row_macros, perGame = true),
            row(null, R.string.controls_section_extras, R.string.second_pad, perGame = true),

        )
    }

    /** The tabs a game can have its own of (the chip's tabs). */
    val GAME_TABS = setOf(SettingsTab.Video, SettingsTab.Emulation, SettingsTab.Audio)

    private val HDR_ROWS = setOf(R.string.video_row_hdr, R.string.video_row_hdr_calibrate, R.string.video_row_hdr_peak, R.string.video_row_hdr_white)

    /** The rows there are now: HDR's only on a screen that takes it, and the three under it only while it's [on]. */
    fun here(rows: List<SearchRow>, hdr: Boolean, on: Boolean, otherScreen: Boolean = true): List<SearchRow> =
        rows.filter { (it.labelRes !in HDR_ROWS || (hdr && (on || it.labelRes == R.string.video_row_hdr))) && (otherScreen || it.labelRes != R.string.video_row_other) }

    /** "Video › Look", or the tab alone for rows above any section. */
    fun place(words: Words, row: SearchRow) = if (row.section.isEmpty()) words.get(row.tab?.label ?: R.string.rail_controls)
        else words.get(R.string.settings_search_place, words.get(row.tab?.label ?: R.string.rail_controls), row.section)

    /**
     * The rows whose name, or one of whose choices, holds [query] (any case, spaces at the ends dropped), in tab order (as
     * the mockup lists them), and in each tab best first: a name starting with it, a word in the name starting with it,
     * the name holding it, then a choice starting with it (a word of it), then a choice holding it; row order after that. [gameOnly]: only rows a game can have its own of.
     * [otherTabs] with [gameOnly]: only the game tabs' (Video, Emulation, Audio) rows are held to that; the rest are all
     * listed (Settings with a game on its chip, release audit 0.2.13, M2).
     */
    fun search(query: String, rows: List<SearchRow>, gameOnly: Boolean = false, otherTabs: Boolean = false): List<SearchHit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<SearchHit>()
        for ((i, row) in rows.withIndex()) {
            if (gameOnly && !row.perGame && (!otherTabs || row.tab in GAME_TABS)) continue
            val at = row.label.indexOf(q, ignoreCase = true)
            if (at >= 0) {
                val rank = when { at == 0 -> 0; row.label[at - 1] == ' ' -> 1; else -> 2 }
                hits.add(SearchHit(row, at until at + q.length, null, null, (row.tab?.ordinal ?: SettingsTab.entries.size) * 100_000 + rank * 1000 + i))
                continue
            }
            var best: SearchHit? = null
            // Another name the row has on screen (a PAL game's "50 fps"): ranked as a name, shown as a choice line is.
            for (name in row.also) {
                val c = name.indexOf(q, ignoreCase = true)
                if (c < 0) continue
                val rank = if (c == 0 || name[c - 1] == ' ') 1 else 2
                val score = (row.tab?.ordinal ?: SettingsTab.entries.size) * 100_000 + rank * 1000 + i
                if (best == null || score < best.rank) best = SearchHit(row, null, name, c until c + q.length, score)
            }
            if (best != null) { hits.add(best); continue }
            for (ch in row.choices) {
                val c = ch.indexOf(q, ignoreCase = true)
                if (c < 0) continue
                val rank = if (c == 0 || ch[c - 1] == ' ') 3 else 4
                val score = (row.tab?.ordinal ?: SettingsTab.entries.size) * 100_000 + rank * 1000 + i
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
