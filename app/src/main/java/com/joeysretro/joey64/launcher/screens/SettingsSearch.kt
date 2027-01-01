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
 * tab and page, and its value now where the row has one in a store.
 *
 * The list is kept by hand beside the tabs: rows are the tabs' own string resources, and SettingsSearchTest
 * checks that each one is still used in its tab's source, so a renamed or moved row fails the build's tests instead of
 * going missing from search.
 */
class SearchRow(
    /** Null: a row of Controls ([controls]). */
    val tab: SettingsTab?,
    /** The page of the tab it's on; null: on the tab itself. */
    val page: SettingsPage?,
    /** The row's name as the tab writes it. */
    @StringRes val labelRes: Int,
    /** [labelRes] and where it is after the tab's name (a page's name, or ""), read through the [Words] the list was made with. */
    val label: String,
    val where: String,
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
    /** The name it had before the seven-tab layout: found by it too. */
    val was: List<String> = emptyList(),
    /** Where in Controls it is; null: in Settings. */
    val controls: ControlsPlace? = null,
    val experimental: Boolean = false,
)

/** A result: the row, and where the words matched (in the label, or in [choice]). */
class SearchHit(val row: SearchRow, val labelMatch: IntRange?, val choice: String?, val choiceMatch: IntRange?, val rank: Int)

object SettingsSearch {
    private fun vk(words: Words, k: VideoKey) = VideoChoices.of(k).map { it.label(words) }
    private fun ek(words: Words, k: EmuKey) = EmuChoices.of(k).map { it.label(words) }
    private fun ak(words: Words, k: AudioKey) = AudioChoices.of(k).map { it.label(words) }

    /** Every row, in tab order, with its names read through [words] (the tabs' own string resources). */
    fun rows(words: Words, pageSizes: List<com.joeysretro.joey64.touch.PortraitSize> = com.joeysretro.joey64.touch.PortraitSize.entries): List<SearchRow> {
        fun t(@StringRes id: Int) = words.get(id)
        val onOff = listOf(t(R.string.common_on), t(R.string.common_off))
        fun row(tab: SettingsTab?, page: SettingsPage?, label: Int, choices: List<String> = emptyList(), perGame: Boolean = false,
                      video: ((VideoSettings) -> String)? = null, emu: ((EmuSettings) -> String)? = null, audio: ((AudioSettings) -> String)? = null,
                      also: List<String> = emptyList()) =
            SearchRow(tab, page, label, t(label), page?.let { t(it.label) } ?: "", choices, perGame, video, emu, audio, also, listOfNotNull(WAS[label]?.let { t(it) }))
        fun v(page: SettingsPage?, label: Int, k: VideoKey, choices: List<String> = vk(words, k)) =
            row(SettingsTab.Video, page, label, choices, perGame = true, video = { VideoChoices.label(words, k, it[k]) })
        fun e(page: SettingsPage?, label: Int, k: EmuKey, perGame: Boolean = true) =
            row(SettingsTab.Emulation, page, label, ek(words, k), perGame = perGame, emu = { EmuChoices.label(words, k, it[k]) })
        fun a(page: SettingsPage?, label: Int, k: AudioKey) =
            row(page?.tab ?: SettingsTab.Audio, page, label, ak(words, k), perGame = k in AudioKey.PER_GAME, audio = { AudioChoices.label(words, k, it[k]) })
        fun r(tab: SettingsTab, page: SettingsPage?, label: Int, choices: List<String> = emptyList()) = row(tab, page, label, choices)
        fun c(at: ControlsPlace, place: String, label: Int, choices: List<String> = emptyList()) =
            SearchRow(null, null, label, t(label), place, choices, was = listOfNotNull(WAS[label]?.let { t(it) }), controls = at)

        val rows = listOf(
            r(SettingsTab.General, null, R.string.appearance_row_language,
                listOf(t(R.string.appearance_choice_language_system)) +
                    com.joeysretro.joey64.launcher.text.AppLanguage.choices().drop(1).map { com.joeysretro.joey64.launcher.text.AppLanguage.name(it) }),
            r(SettingsTab.General, null, R.string.big_downloads_title, com.joeysretro.joey64.launcher.BigDownloadsChoice.entries.map { t(it.label) }),
            r(SettingsTab.General, null, R.string.appearance_row_keyboard, com.joeysretro.joey64.launcher.components.KeyboardChoice.entries.map { t(it.label) }),
            r(SettingsTab.General, null, R.string.appearance_row_theme, com.joeysretro.joey64.launcher.theme.ThemeChoice.entries.map { t(it.label) }),
            r(SettingsTab.General, null, R.string.appearance_row_colours, ConsoleColour.entries.map { it.title }),
            r(SettingsTab.General, null, R.string.about_row_check),
            r(SettingsTab.General, SettingsPage.Overlay, R.string.onscreen_row_stats, com.joeysretro.joey64.onscreen.StatsMode.entries.map { t(it.label) }),
            r(SettingsTab.General, SettingsPage.Overlay, R.string.onscreen_row_background, com.joeysretro.joey64.onscreen.StatsBackground.entries.map { t(it.label) }),
            r(SettingsTab.General, SettingsPage.Overlay, R.string.onscreen_row_graph, com.joeysretro.joey64.onscreen.StatsGraph.entries.map { t(it.label) }),
            r(SettingsTab.General, SettingsPage.Overlay, R.string.onscreen_row_position, com.joeysretro.joey64.onscreen.StatsCorner.entries.map { t(it.label) }),
            r(SettingsTab.General, SettingsPage.Overlay, R.string.onscreen_row_size, com.joeysretro.joey64.onscreen.StatsSize.entries.map { t(it.label) }),
            r(SettingsTab.General, SettingsPage.Overlay, R.string.onscreen_row_lines),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.ra_row_popup_place),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.appearance_row_popups),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_save_states, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_screenshots, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_reset, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_hotkeys, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_speed, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_controller, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_startup, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_gpu_notes, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_ach_unlocks, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_ach_progress, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_start_banner, onOff),
            r(SettingsTab.General, SettingsPage.Notifications, R.string.onscreen_row_always),
            r(SettingsTab.General, SettingsPage.About, R.string.about_row_copy),
            r(SettingsTab.General, SettingsPage.About, R.string.about_row_share_logs),
            r(SettingsTab.General, SettingsPage.About, R.string.about_row_send_reports, onOff),
            r(SettingsTab.General, SettingsPage.About, R.string.about_row_ask_states, onOff),
            r(SettingsTab.General, SettingsPage.About, R.string.about_row_source),
            r(SettingsTab.General, SettingsPage.About, R.string.about_row_oss),

            v(null, R.string.video_row_resolution, VideoKey.Resolution),
            v(null, R.string.video_row_aspect, VideoKey.Aspect),
            row(SettingsTab.Video, null, R.string.video_row_widescreen, perGame = true),
            v(null, R.string.video_row_hud_position, VideoKey.HudPosition),
            row(SettingsTab.Video, null, R.string.video_row_shader, listOf(t(R.string.settings_search_choice_sharp_pixels), t(R.string.settings_search_choice_smooth), t(R.string.settings_search_choice_crt_light), t(R.string.settings_search_choice_crt_heavy), t(R.string.settings_search_choice_lcd_grid), t(R.string.settings_search_choice_ntsc),
                t(R.string.picture_your_presets), t(R.string.picture_your_own_preset), t(R.string.shader_resolution),
                t(R.string.shader_resolution_native), t(R.string.shader_resolution_selected)), perGame = true, video = { com.joeysretro.joey64.video.Picture.rowLabel(words, it, emptySet()) }),
            row(SettingsTab.Video, null, R.string.video_row_texture_packs, perGame = true, also = listOf(t(R.string.texpack_title_one))),
            row(SettingsTab.Video, SettingsPage.FrameRate, R.string.video_row_60fps, perGame = true, also = listOf(t(R.string.video_row_50fps))),
            v(SettingsPage.FrameRate, R.string.video_row_interp, VideoKey.Interp),
            v(SettingsPage.FrameRate, R.string.video_row_interp_to, VideoKey.InterpTo),
            row(SettingsTab.Video, SettingsPage.FrameRate, R.string.video_row_ls_file, perGame = true),
            v(SettingsPage.FrameRate, R.string.video_row_bfi, VideoKey.Bfi),
            row(SettingsTab.Video, SettingsPage.Size, R.string.video_row_crop, listOf(t(R.string.common_off), t(R.string.settings_search_choice_thin), t(R.string.settings_search_choice_normal), t(R.string.settings_search_choice_wide), t(R.string.settings_search_choice_widest), t(R.string.crop_exact), t(R.string.crop_how_zoom)), perGame = true),
            v(SettingsPage.Size, R.string.video_row_integer, VideoKey.Integer),
            row(SettingsTab.Video, SettingsPage.Size, R.string.video_row_sides, listOf(t(R.string.picture_sides_blur), t(R.string.picture_sides_frame), t(R.string.picture_your_own_image), t(R.string.picture_sides_retroarch)), perGame = true,
                video = { com.joeysretro.joey64.video.Picture.sidesLabel(words, it, false) }),
            row(SettingsTab.Video, SettingsPage.Size, R.string.video_row_overlay, perGame = true, video = { com.joeysretro.joey64.video.Picture.overlayLabel(words, it) }),
            row(SettingsTab.Video, SettingsPage.Colour, R.string.video_row_colour, listOf(t(R.string.video_brightness), t(R.string.video_contrast), t(R.string.video_saturation), t(R.string.video_gamma), t(R.string.video_colour_blind)), perGame = true,
                video = { s -> t(if (COLOUR_ROW_KEYS.all { s[it] == it.default }) R.string.video_colour_default else R.string.video_colour_changed) }),
            row(SettingsTab.Video, SettingsPage.Colour, R.string.video_row_sharpening, vk(words, VideoKey.Sharpen), perGame = true, video = { VideoChoices.label(words, VideoKey.Sharpen, it[VideoKey.Sharpen]) }),
            row(SettingsTab.Video, SettingsPage.Colour, R.string.video_row_filters, VideoChoices.look.map { it.label(words) } + listOf(t(R.string.settings_search_choice_deinterlace)) +
                    listOf(R.string.video_filter_aa_row, R.string.video_filter_bil_row, R.string.video_filter_dith, R.string.video_filter_div, R.string.video_filter_gd, R.string.video_filter_di,
                        R.string.video_filter_ss, R.string.video_filter_lod, R.string.video_filter_tr_row).map { t(it) } + vk(words, VideoKey.NativeTexLod),
                perGame = true, video = { it.lookLabel(words) }),
            v(SettingsPage.Colour, R.string.video_row_hdr, VideoKey.Hdr),
            r(SettingsTab.Video, SettingsPage.Colour, R.string.video_row_hdr_calibrate),
            r(SettingsTab.Video, SettingsPage.Colour, R.string.video_row_hdr_peak),
            r(SettingsTab.Video, SettingsPage.Colour, R.string.video_row_hdr_white),
            // Every game's, on a game's page too.
            v(SettingsPage.Screens, R.string.video_row_tv, VideoKey.TvOutput),
            v(SettingsPage.Screens, R.string.video_row_companion, VideoKey.CompanionScreen),
            v(SettingsPage.Screens, R.string.video_row_portrait_page, VideoKey.PortraitPage),
            v(SettingsPage.Screens, R.string.video_row_hints, VideoKey.Hints),
            v(SettingsPage.Screens, R.string.video_row_swap, VideoKey.SwapScreens),
            v(SettingsPage.Screens, R.string.video_row_orientation, VideoKey.Orientation),
            v(SettingsPage.Screens, R.string.video_row_cutout, VideoKey.Cutout),
            v(SettingsPage.VideoAdvanced, R.string.video_row_renderer, VideoKey.Renderer),
            v(SettingsPage.VideoAdvanced, R.string.video_row_driver, VideoKey.Driver),
            v(SettingsPage.VideoAdvanced, R.string.video_row_pacing, VideoKey.Pacing),

            e(null, R.string.emulation_row_frame_skip, EmuKey.FrameSkip),
            e(null, R.string.emulation_row_overclock, EmuKey.Overclock),
            e(null, R.string.emulation_row_run_ahead, EmuKey.RunAhead),
            e(null, R.string.emulation_row_expansion_pak, EmuKey.ExpansionPak),
            e(null, R.string.emulation_row_save_type, EmuKey.SaveType),
            r(SettingsTab.Emulation, SettingsPage.FastForward, R.string.emulation_row_ff_speed),
            r(SettingsTab.Emulation, SettingsPage.FastForward, R.string.emulation_row_ff_mode, com.joeysretro.joey64.controls.FastForwardMode.entries.map { t(it.label) }),
            r(SettingsTab.Emulation, SettingsPage.FastForward, R.string.emulation_row_slow_speed),
            r(SettingsTab.Emulation, SettingsPage.FastForward, R.string.emulation_row_slow_mode, com.joeysretro.joey64.controls.SlowMode.entries.map { t(it.label) }),
            a(SettingsPage.FastForward, R.string.audio_row_ff_sound, AudioKey.FfSound),
            a(SettingsPage.FastForward, R.string.audio_row_keep_pitch, AudioKey.KeepPitch),
            e(SettingsPage.FastForward, R.string.emulation_row_thermal, EmuKey.Thermal, perGame = false),
            r(SettingsTab.Emulation, SettingsPage.FastForward, R.string.emulation_row_rewind, onOff),
            r(SettingsTab.Emulation, SettingsPage.FastForward, R.string.emulation_row_rewind_back),
            e(SettingsPage.EmulationAdvanced, R.string.emulation_row_run_ahead_method, EmuKey.RunAheadMethod),
            e(SettingsPage.EmulationAdvanced, R.string.emulation_row_cpu_core, EmuKey.CpuCore),
            e(SettingsPage.EmulationAdvanced, R.string.emulation_row_vi_refresh, EmuKey.ViRefresh),

            row(SettingsTab.Audio, null, R.string.audio_row_volume, perGame = true, audio = { "${it.volume}%" }),
            a(null, R.string.audio_row_mute, AudioKey.Mute),
            a(null, R.string.audio_row_mono, AudioKey.Mono),
            a(null, R.string.audio_row_apps, AudioKey.Apps),
            a(null, R.string.audio_row_latency, AudioKey.Latency),

            r(SettingsTab.Saves, null, R.string.saves_row_auto_state, onOff),
            r(SettingsTab.Saves, null, R.string.saves_row_continue, com.joeysretro.joey64.saves.ContinueOnPlay.entries.map { t(it.label) }),
            r(SettingsTab.Saves, null, R.string.saves_row_continue_from, com.joeysretro.joey64.saves.ContinueFrom.entries.map { t(it.label) }),
            SearchRow(SettingsTab.Saves, null, R.string.sync_title, t(R.string.sync_title), "", experimental = true),
            r(SettingsTab.Saves, null, R.string.saves_row_data_folder),
            r(SettingsTab.Saves, null, R.string.saves_row_game_saves, listOf(t(R.string.game_saves_joey64), t(R.string.game_saves_retroarch))),
            r(SettingsTab.Saves, null, R.string.storage_title),
            r(SettingsTab.Saves, SettingsPage.SaveStates, R.string.saves_row_increment, onOff),
            r(SettingsTab.Saves, SettingsPage.SaveStates, R.string.saves_row_increment_keep),
            r(SettingsTab.Saves, SettingsPage.SaveStates, R.string.saves_row_keep),
            r(SettingsTab.Saves, SettingsPage.SaveStates, R.string.saves_row_timed),
            r(SettingsTab.Saves, SettingsPage.SaveStates, R.string.saves_row_recovery),
            r(SettingsTab.Saves, SettingsPage.Backup, R.string.saves_row_back_up_saves, com.joeysretro.joey64.saves.BackupWhen.entries.map { t(it.label) }),
            r(SettingsTab.Saves, SettingsPage.Backup, R.string.saves_row_back_up_joey64),
            r(SettingsTab.Saves, SettingsPage.Backup, R.string.saves_row_restore),
            r(SettingsTab.Saves, SettingsPage.ImportExport, R.string.saves_row_import_ra),
            r(SettingsTab.Saves, SettingsPage.ImportExport, R.string.saves_row_import_fz),
            r(SettingsTab.Saves, SettingsPage.ImportExport, R.string.save_copy_row),
            r(SettingsTab.Saves, SettingsPage.ImportExport, R.string.save_format_row, listOf(t(R.string.save_format_ra), t(R.string.save_format_rmg))),

            r(SettingsTab.Library, null, R.string.library_tab_row_rom_folders),
            r(SettingsTab.Library, null, R.string.library_tab_row_look_now),
            r(SettingsTab.Library, null, R.string.library_tab_row_look_for),
            r(SettingsTab.Library, null, R.string.library_tab_row_sort, listOf(t(R.string.library_sort_name), t(R.string.library_sort_recently_played), t(R.string.library_sort_most_played), t(R.string.library_sort_recently_added), t(R.string.library_tab_favourites_first))),
            r(SettingsTab.Library, null, R.string.library_tab_row_regions, listOf(t(R.string.settings_search_choice_usa), t(R.string.settings_search_choice_europe), t(R.string.settings_search_choice_japan), t(R.string.library_tab_one_version), t(R.string.library_tab_betas))),
            r(SettingsTab.Library, null, R.string.library_tab_row_hidden),
            r(SettingsTab.Library, null, R.string.library_tab_row_bios_64dd),
            r(SettingsTab.Library, null, R.string.library_tab_row_dl_cheats, onOff),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_cover_size, listOf(t(R.string.settings_search_choice_small), t(R.string.settings_search_choice_medium), t(R.string.settings_search_choice_large))),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_names),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_name_style, listOf(t(R.string.settings_search_choice_short), t(R.string.settings_search_choice_full))),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_tidy, onOff),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_dl_box_art, onOff),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_box_art_quality, listOf(t(R.string.library_tab_quality_high), t(R.string.library_tab_quality_low))),
            r(SettingsTab.Library, SettingsPage.Covers, R.string.library_tab_row_art_folder, listOf("ES-DE")),

            r(SettingsTab.RetroAchievements, null, R.string.ra_row_achievements, onOff),
            r(SettingsTab.RetroAchievements, null, R.string.ra_row_hardcore, onOff),
            r(SettingsTab.RetroAchievements, null, R.string.ra_row_encore, onOff),
            r(SettingsTab.RetroAchievements, null, R.string.ra_row_spectator, onOff),
            r(SettingsTab.RetroAchievements, null, R.string.ra_row_unofficial, onOff),
            r(SettingsTab.RetroAchievements, null, R.string.ra_row_screenshot, onOff),
            r(SettingsTab.RetroAchievements, null, R.string.ra_row_rich_presence, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_unlocks, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_progress, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_challenge, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_leaderboards, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_start_summary, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_warning, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_badge_place),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_stay),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_unlock_sound, listOf(t(R.string.settings_search_choice_sound_none), t(R.string.settings_search_choice_chime), t(R.string.settings_search_choice_soft_ping), t(R.string.settings_search_choice_coin), t(R.string.settings_search_choice_own_sound))),
            r(SettingsTab.RetroAchievements, SettingsPage.RaNotifications, R.string.ra_row_volume),
            r(SettingsTab.RetroAchievements, SettingsPage.RaAccount, R.string.ra_row_offline, listOf("Joey64", "RAOfflineProxy")),
            r(SettingsTab.RetroAchievements, SettingsPage.RaAccount, R.string.ra_row_badges, onOff),
            r(SettingsTab.RetroAchievements, SettingsPage.RaAccount, R.string.ra_row_web_key),
            r(SettingsTab.RetroAchievements, SettingsPage.RaAccount, R.string.ra_row_sign_out),

            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_controller), R.string.controls_row_controller),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_dpad_c), R.string.controls_group_dpad),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_dpad_c), R.string.controls_row_c_buttons),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_stick), R.string.controls_row_stick),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_stick), R.string.controls_row_dead_zone),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_stick), R.string.controls_row_stick_feel),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_pak), R.string.controls_row_pak),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_pak), R.string.controls_row_rumble_on),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_pak), R.string.controls_row_rumble_strength),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_extras), R.string.controls_row_tap),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_extras), R.string.controls_row_turbo),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_extras), R.string.controls_row_macros),
            c(ControlsPlace(ControlsPlace.PLAYER), t(R.string.controls_section_extras), R.string.second_pad),

            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_show),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_opacity),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_colours, com.joeysretro.joey64.touch.TouchColours.entries.map { t(it.label) }),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_haptics),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_hide),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_preset_land),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_preset_port),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_landscape),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_portrait),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_page_size,
                pageSizes.map { t(it.label) }),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_reset_layouts),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_stick),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_sensitivity),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_dead_zone),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_full_speed),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_slide),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_tap),
            c(TOUCH_AT, t(R.string.controls_tab_touch), R.string.touch_row_macros),

            c(ControlsPlace(ControlsPlace.HOTKEYS), t(R.string.controls_tab_hotkeys), R.string.hotkeys_for),
            c(ControlsPlace(ControlsPlace.HOTKEYS), t(R.string.controls_tab_hotkeys), R.string.hotkeys_button_title),
        ) + (listOf<HotkeyPage?>(null) + HotkeyPage.entries).flatMap { p ->
            (p?.actions ?: HotkeyPage.EVERYDAY).map { c(ControlsPlace(ControlsPlace.HOTKEYS, p), t(p?.label ?: R.string.controls_tab_hotkeys), it.label) }
        } + listOf(
            c(ControlsPlace(ControlsPlace.CONNECTING), t(R.string.controls_tab_connecting), R.string.connecting_row_ask, com.joeysretro.joey64.controls.AskWhen.entries.map { t(it.label) } + t(R.string.controls_tab_connecting)), // found by its tab too
            c(ControlsPlace(ControlsPlace.CONNECTING), t(R.string.controls_tab_connecting), R.string.connecting_row_builtin, com.joeysretro.joey64.controls.BuiltInTaken.entries.map { t(it.label) }),
        )
        // The rows that open a page, by the page's name.
        return rows + SettingsPage.entries.map { p -> row(p.tab, null, p.label, perGame = rows.any { it.page == p && it.perGame }) } +
            HotkeyPage.entries.map { c(ControlsPlace(ControlsPlace.HOTKEYS), t(R.string.controls_tab_hotkeys), it.label) }
    }

    /** The tabs a game can have its own of (the chip's tabs). */
    val GAME_TABS = setOf(SettingsTab.Video, SettingsTab.Emulation, SettingsTab.Audio)

    private val TOUCH_AT = ControlsPlace(ControlsPlace.TOUCH)

    /** Renamed rows' names before that. */
    val WAS: Map<Int, Int> = mapOf(
        R.string.video_row_resolution to R.string.was_video_row_resolution,
        R.string.hotkeys_action_upscale_up to R.string.was_hotkeys_action_upscale_up,
        R.string.hotkeys_action_upscale_down to R.string.was_hotkeys_action_upscale_down,
        R.string.video_row_cutout to R.string.was_video_row_cutout,
        R.string.video_row_tv to R.string.was_video_row_other,
        R.string.video_row_companion to R.string.was_video_row_other,
        R.string.video_row_swap to R.string.was_video_row_other,
        R.string.video_row_crop to R.string.was_video_row_crop,
        R.string.emulation_row_overclock to R.string.was_emulation_row_overclock,
        R.string.audio_row_keep_pitch to R.string.was_audio_row_keep_pitch,
        R.string.audio_row_latency to R.string.was_audio_row_latency,
        R.string.hotkeys_action_stats to R.string.was_hotkeys_action_stats,
        R.string.onscreen_row_stats to R.string.was_onscreen_row_stats,
        R.string.appearance_row_popups to R.string.was_appearance_row_popups,
        R.string.video_row_colour to R.string.was_video_row_colour,
        R.string.appearance_row_colours to R.string.was_appearance_row_colours,
        R.string.video_row_interp to R.string.was_video_row_interp,
        R.string.video_row_interp_to to R.string.was_video_row_interp_to,
        R.string.video_row_sides to R.string.was_video_row_sides,
        R.string.emulation_row_thermal to R.string.was_emulation_row_thermal,
        R.string.emulation_row_rewind_back to R.string.was_emulation_row_rewind_back,
        R.string.saves_row_recovery to R.string.was_saves_row_recovery,
        R.string.saves_row_timed to R.string.was_saves_row_timed,
        R.string.saves_row_back_up_saves to R.string.was_saves_row_back_up_saves,
        R.string.saves_row_back_up_joey64 to R.string.was_saves_row_back_up_joey64,
        R.string.library_tab_row_look_for to R.string.was_library_tab_row_look_for,
        R.string.library_tab_row_look_now to R.string.was_library_tab_row_look_now,
        R.string.connecting_row_ask to R.string.was_controls_tab_connecting,
        R.string.connecting_row_builtin to R.string.was_controls_tab_connecting,
        R.string.ra_row_badge_place to R.string.was_ra_row_badge_place,
        R.string.ra_row_popup_place to R.string.was_ra_row_popup_place,
        R.string.ra_row_stay to R.string.was_ra_row_stay,
        R.string.ra_row_volume to R.string.was_ra_row_volume,
        R.string.audio_row_ff_sound to R.string.was_audio_row_ff_sound,
    )

    private val HDR_ROWS = setOf(R.string.video_row_hdr, R.string.video_row_hdr_calibrate, R.string.video_row_hdr_peak, R.string.video_row_hdr_white)

    /** The rows there are now: HDR's only on a screen that takes it, and the three under it only while it's [on]; no Screens page on a
     * [tv], no Touch rows without a touchscreen, no update check in a [play] build. */
    fun here(rows: List<SearchRow>, hdr: Boolean, on: Boolean, tvRow: Boolean = true, twoScreens: Boolean = true, pages: Boolean = true, tv: Boolean = false, touch: Boolean = true, play: Boolean = false, pageSize: Boolean = false): List<SearchRow> =
        rows.filter { (hdr || it.labelRes != R.string.hotkeys_action_hdr_toggle) &&
            (it.labelRes !in HDR_ROWS || (hdr && (on || it.labelRes == R.string.video_row_hdr))) && (tvRow || it.labelRes != R.string.video_row_tv) &&
            (twoScreens || it.labelRes != R.string.video_row_swap) && (twoScreens && pages || it.labelRes != R.string.video_row_companion) &&
            (pageSize || it.labelRes != R.string.touch_row_page_size) &&
            (!twoScreens && pages || it.labelRes != R.string.video_row_portrait_page) && (pages || it.labelRes != R.string.video_row_hints) &&
            !(tv && (it.page == SettingsPage.Screens || it.labelRes == SettingsPage.Screens.label)) && (touch || it.controls?.tab != ControlsPlace.TOUCH) && !(play && it.labelRes == R.string.about_row_check) }

    /**
     * The row name a result goes to, and the other names that row can have: its own, or the row it depends on while it isn't
     * there. Expansion Pak and Save type are a game's: every game's list ([game] false) has Settings for. Continue from is
     * there only with Continue on Play on Always ([continueFrom]).
     */
    fun landsOn(words: Words, row: SearchRow, game: Boolean, continueFrom: Boolean): Pair<String, List<String>> = when {
        !game && (row.labelRes == R.string.emulation_row_expansion_pak || row.labelRes == R.string.emulation_row_save_type) -> words.get(R.string.settings_for) to emptyList()
        !continueFrom && row.labelRes == R.string.saves_row_continue_from -> words.get(R.string.saves_row_continue) to emptyList()
        // A game's page says it is every game's.
        row.labelRes == R.string.controls_row_controller -> row.label to row.also + words.get(R.string.controls_row_controller_global)
        else -> row.label to row.also
    }

    /** "Video › Frame rate", or the tab alone for its own rows. */
    fun place(words: Words, row: SearchRow) = if (row.where.isEmpty()) words.get(row.tab?.label ?: R.string.rail_controls)
        else words.get(R.string.settings_search_place, words.get(row.tab?.label ?: R.string.rail_controls), row.where)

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
            if (gameOnly && row.tab != null && !row.perGame && (!otherTabs || row.tab in GAME_TABS)) continue
            val at = row.label.indexOf(q, ignoreCase = true)
            if (at >= 0) {
                val rank = when { at == 0 -> 0; row.label[at - 1] == ' ' -> 1; else -> 2 }
                hits.add(SearchHit(row, at until at + q.length, null, null, (row.tab?.ordinal ?: SettingsTab.entries.size) * 100_000 + rank * 1000 + i))
                continue
            }
            var best: SearchHit? = null
            // Another name the row has on screen (a PAL game's "50 fps"): ranked as a name, shown as a choice line is.
            for (name in row.also + row.was) {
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
