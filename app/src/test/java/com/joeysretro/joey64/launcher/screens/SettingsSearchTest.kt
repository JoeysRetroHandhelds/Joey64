package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.R
import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.launcher.components.Hint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsSearchTest {
    private val rows = SettingsSearch.rows(TestWords)
    private fun w(id: Int) = TestWords.get(id)
    private fun name(id: Int) = R.string::class.java.fields.first { it.type == Int::class.javaPrimitiveType && it.getInt(null) == id }.name
    private fun read(name: String): String =
        // Gradle runs unit tests in the module folder (app/).
        listOf(File("src/main/java/com/joeysretro/joey64/launcher/screens/$name.kt"),
            File("app/src/main/java/com/joeysretro/joey64/launcher/screens/$name.kt")).first { it.isFile }.readText()
    /** The source that draws [r]: its page's, or its tab's. */
    private fun src(r: SearchRow): String = r.controls?.let {
            read(if (it.tab == ControlsPlace.TOUCH) "TouchScreens" else "ControlsScreen") + if (it.tab == ControlsPlace.HOTKEYS) hotkeyLabels else "" }
        ?: when (r.page) { SettingsPage.Overlay, SettingsPage.Notifications -> read("OnScreenTab"); SettingsPage.About -> read("SettingsScreen"); else -> src(r.tab!!) }
    private val hotkeyLabels = com.joeysretro.joey64.controls.HotkeyAction.entries.joinToString { "R.string.${name(it.label)}" }
    private fun src(tab: SettingsTab) = read(when (tab) { SettingsTab.RetroAchievements -> "RaTab"; else -> "${tab.name}Tab" })

    /** Every row there was before the seven tabs. */
    private val before = """
        appearance_row_language appearance_row_keyboard big_downloads_title appearance_row_theme appearance_row_colours appearance_row_popups video_row_resolution
        video_row_aspect video_row_crop video_row_widescreen video_row_60fps video_row_interp video_row_interp_to
        video_row_ls_file video_row_integer video_row_orientation video_row_tv video_row_companion video_row_swap video_row_cutout video_row_colour
        video_row_sharpening video_row_shader video_row_texture_packs video_row_sides video_row_overlay video_row_hdr
        video_row_hdr_calibrate video_row_hdr_peak video_row_hdr_white video_row_bfi video_row_renderer video_row_driver
        video_row_pacing video_row_filters emulation_row_expansion_pak emulation_row_save_type emulation_row_ff_speed emulation_row_ff_mode
        emulation_row_slow_speed emulation_row_slow_mode emulation_row_rewind emulation_row_rewind_back emulation_row_thermal emulation_row_run_ahead
        emulation_row_run_ahead_method emulation_row_frame_skip emulation_row_overclock emulation_row_cpu_core emulation_row_vi_refresh audio_row_volume
        audio_row_mute audio_row_mono audio_row_apps audio_row_ff_sound audio_row_keep_pitch audio_row_latency
        onscreen_row_stats onscreen_row_background onscreen_row_graph onscreen_row_position onscreen_row_size onscreen_row_lines
        onscreen_row_save_states onscreen_row_screenshots onscreen_row_reset onscreen_row_hotkeys onscreen_row_speed onscreen_row_controller
        onscreen_row_startup onscreen_row_gpu_notes onscreen_row_ach_unlocks onscreen_row_ach_progress onscreen_row_start_banner onscreen_row_always
        saves_row_auto_state saves_row_continue saves_row_continue_from saves_row_keep saves_row_increment saves_row_increment_keep
        saves_row_back_up_saves saves_row_back_up_joey64 saves_row_restore saves_row_import_ra saves_row_import_fz save_copy_row
        saves_row_data_folder saves_row_game_saves storage_title save_format_row saves_row_recovery saves_row_timed library_tab_row_sort
        library_tab_row_regions library_tab_row_hidden library_tab_row_cover_size library_tab_row_names library_tab_row_name_style library_tab_row_tidy
        library_tab_row_rom_folders library_tab_row_look_for library_tab_row_look_now library_tab_row_bios_64dd library_tab_row_dl_box_art library_tab_row_box_art_quality
        library_tab_row_dl_cheats ra_row_achievements ra_row_offline ra_row_web_key ra_row_sign_out ra_row_hardcore
        ra_row_encore ra_row_spectator ra_row_unofficial ra_row_screenshot ra_row_badges ra_row_rich_presence
        ra_row_unlocks ra_row_progress ra_row_challenge ra_row_leaderboards ra_row_start_summary ra_row_warning
        ra_row_popup_place ra_row_badge_place ra_row_stay ra_row_unlock_sound ra_row_volume about_row_check
        about_row_copy about_row_share_logs about_row_send_reports about_row_ask_states about_row_source about_row_oss
        controls_row_controller controls_group_dpad controls_row_c_buttons controls_row_stick controls_row_dead_zone controls_row_stick_feel
        controls_row_pak controls_row_rumble_on controls_row_rumble_strength controls_row_tap controls_row_turbo controls_row_macros
        second_pad
    """.trim().split(Regex("\\s+"))

    @Test fun everyRowThereWasIsStillThereAndFound() {
        assertEquals(149, before.size)
        for (key in before + "video_row_hud_position") {
            val row = rows.firstOrNull { name(it.labelRes) == key }
            assertTrue("$key is gone", row != null)
            for (name in listOf(row!!.label) + row.was) assertTrue("$name doesn't find $key", SettingsSearch.search(name, rows).any { it.row === row })
        }
        // A renamed row has both names.
        for ((now, was) in SettingsSearch.WAS) {
            assertTrue(name(now), w(now) != w(was))
            assertTrue(name(now), rows.any { it.labelRes == now && it.was == listOf(w(was)) })
        }
    }

    @Test fun everyPageHasItsRows() {
        for (p in SettingsPage.entries) assertTrue(p.name, rows.any { it.page == p })
        assertTrue(rows.all { it.page == null || it.page!!.tab == it.tab })
        assertTrue(rows.all { (it.tab == null) == (it.controls != null) })
    }

    @Test fun hdrHotkeyIsBesideShaderAndSearchOpensPicture() {
        val actions = HotkeyPage.Picture.actions
        val hdr = com.joeysretro.joey64.controls.HotkeyAction.HdrToggle
        assertEquals(hdr, actions[actions.indexOf(com.joeysretro.joey64.controls.HotkeyAction.ShaderToggle) + 1])
        val at = SettingsSearch.search(w(hdr.label), rows, gameOnly = true).first { it.row.labelRes == hdr.label }.row.controls!!
        assertEquals(ControlsPlace.HOTKEYS to HotkeyPage.Picture, at.tab to at.hotkeys)
    }

    @Test fun everyHotkeyIsOnOnePlace() {
        val all = HotkeyPage.EVERYDAY + HotkeyPage.entries.flatMap { it.actions }
        assertEquals(com.joeysretro.joey64.controls.HotkeyAction.entries.toSet(), all.toSet())
        assertEquals(all.size, all.toSet().size)
        for (a in all) assertEquals(a.name, 1, rows.count { it.labelRes == a.label && it.controls?.tab == ControlsPlace.HOTKEYS })
    }

    @Test fun rowsThatArentThereAreNotListed() {
        fun here(tv: Boolean = false, touch: Boolean = true, play: Boolean = false) = SettingsSearch.here(rows, hdr = true, on = true, tv = tv, touch = touch, play = play)
        // The whole Screens page and its own row, TV output seen once or not.
        assertEquals(rows.filter { it.labelRes == R.string.touch_row_page_size || it.page == SettingsPage.Screens || it.labelRes == SettingsPage.Screens.label }.toSet(), (rows - here(tv = true).toSet()).toSet())
        assertEquals(9, (rows - here(tv = true).toSet()).size)
        assertTrue((here() - here(touch = false).toSet()).let { gone -> gone.isNotEmpty() && gone.all { it.controls?.tab == ControlsPlace.TOUCH } })
        assertEquals(listOf(R.string.about_row_check), (here() - here(play = true).toSet()).map { it.labelRes })
        assertEquals(ControlsPlace.tabs(touch = true) - ControlsPlace.TOUCH, ControlsPlace.tabs(touch = false))
    }

    /** A page is found by its name and leads to the row that opens it; Game settings only finds the ones a game has. */
    @Test fun pagesAreFoundByName() {
        for (p in SettingsPage.entries)
            assertTrue(p.name, SettingsSearch.search(w(p.label), rows).any { it.row.labelRes == p.label && it.row.tab == p.tab && it.row.page == null && it.labelMatch != null })
        for (p in HotkeyPage.entries)
            assertTrue(p.name, SettingsSearch.search(w(p.label), rows).any { it.row.labelRes == p.label && it.row.controls?.tab == ControlsPlace.HOTKEYS && it.row.controls?.hotkeys == null })
        assertEquals(SettingsPage.entries.filter { it.tab == SettingsTab.Video } + SettingsPage.EmulationAdvanced,
            SettingsPage.entries.filter { p -> rows.any { it.labelRes == p.label && it.tab == p.tab && it.perGame } })
    }

    @Test fun nativeDetailChoicesFindFiltersEvenForOneGame() {
        for (id in listOf(R.string.video_choice_auto, R.string.common_on, R.string.common_off)) {
            assertTrue(name(id), SettingsSearch.search(w(id), rows, gameOnly = true).any { it.row.labelRes == R.string.video_row_filters })
        }
    }

    @Test fun everyFilterIsFound() {
        for (id in listOf(R.string.video_filter_aa, R.string.video_filter_bil, R.string.video_filter_dith, R.string.video_filter_div, R.string.video_filter_gd,
                R.string.video_filter_di, R.string.video_filter_ss, R.string.video_filter_lod, R.string.video_filter_tr))
            assertTrue(name(id), SettingsSearch.search(w(id), rows, gameOnly = true).any { it.row.labelRes == R.string.video_row_filters })
    }

    /** A hotkey keeps the page it is on: Game settings opens that one (it took only the tab, so Frame advance wasn't there). */
    @Test fun aHotkeyResultHasItsPage() {
        val at = SettingsSearch.search(w(com.joeysretro.joey64.controls.HotkeyAction.FrameAdvance.label), rows, gameOnly = true).first().row.controls!!
        assertEquals(ControlsPlace.HOTKEYS to HotkeyPage.Speed, at.tab to at.hotkeys)
        assertEquals(w(R.string.controls_tab_hotkeys), controlsTabName(TestWords, at.tab))
        assertEquals(w(R.string.controls_tab_connecting), controlsTabName(TestWords, ControlsPlace.CONNECTING))
        assertEquals(ControlsPlace.CONNECTING, SettingsSearch.search(w(R.string.controls_tab_connecting), rows, gameOnly = true).first().row.controls?.tab)
    }

    /** A row that isn't there for what's chosen: the result goes to the row it depends on. */
    @Test fun aHiddenRowLeadsToTheOneItDependsOn() {
        fun to(label: Int, game: Boolean, from: Boolean) = SettingsSearch.landsOn(TestWords, rows.first { it.labelRes == label }, game, from).first
        assertEquals(w(R.string.settings_for), to(R.string.emulation_row_save_type, game = false, from = false))
        assertEquals(w(R.string.emulation_row_save_type), to(R.string.emulation_row_save_type, game = true, from = false))
        assertEquals(w(R.string.saves_row_continue), to(R.string.saves_row_continue_from, game = false, from = false))
        assertEquals(w(R.string.saves_row_continue_from), to(R.string.saves_row_continue_from, game = false, from = true))
    }

    @Test fun controlsAreAvailableInAllSearchContexts() {
        for ((game, chip) in listOf(false to false, false to true, true to false, true to true)) {
            val hits = SettingsSearch.search("rumble", rows, game, chip).map { it.row }.filter { it.tab == null }
            assertEquals(listOf(R.string.controls_row_rumble_on, R.string.controls_row_rumble_strength), hits.map { it.labelRes })
            assertEquals("Controls › Pak", SettingsSearch.place(TestWords, hits.first()))
            for (q in listOf("dead zone", "stick feel", "pak"))
                assertTrue(SettingsSearch.search(q, rows, game, chip).any { it.row.tab == null })
        }
    }

    @Test fun everyRowIsStillOnItsTab() {
        // A renamed or moved row fails here instead of going missing from search.
        val pages = SettingsPage.entries.map { it.label } + HotkeyPage.entries.map { it.label } // drawn from the lists themselves
        val missing = rows.filter { r -> r.labelRes !in pages && "R.string.${name(r.labelRes)}" !in src(r) }.map { "${it.tab} › ${it.where} › ${it.label}" }
        assertEquals(emptyList<String>(), missing)
    }

    /**
     * The reverse check (options gap audit 2026-12-11, settings audit 2026-12-10): every row a Settings tab draws
     * (its R.string.<tab>_row_ names) is in the search list, so a new row without its line fails here. Left out on
     * purpose: rows drawn only under another row's choice, where a jump would land nowhere.
     */
    @Test fun everyTabRowIsSearchable() {
        val notListed = setOf(
            "video_row_50fps", // the 60 fps row's name on a PAL game, found as its SearchRow.also
        )
        val listed = rows.map { name(it.labelRes) }.toSet()
        val missing = SettingsTab.entries.map { it.name to src(it) }.plus(listOf("On screen" to read("OnScreenTab"), "About" to read("SettingsScreen"))).flatMap { (tab, source) ->
            Regex("""R\.string\.([a-z0-9]+_row_[a-z0-9_]+)""").findAll(source).map { it.groupValues[1] }
                .filter { it !in listed && it !in notListed }.distinct().map { "$tab › $it" }.toList()
        }
        assertEquals(emptyList<String>(), missing)
    }

    /**
     * Release audit 0.2.13, S6: a game's Video tab names two rows differently ("Texture pack"; "50 fps" on a PAL game), and
     * the jump only found a row named exactly as the result, so it landed nowhere.
     */
    @Test fun jumpFindsAGamesOwnRowNames() {
        val tex = rows.first { it.label == "Texture packs" }
        val fps = rows.first { it.label == "60 fps" }
        val seek = com.joeysretro.joey64.launcher.components.RowSeek()
        seek.seek(tex.label, tex.also)
        assertTrue(seek.wants("Texture pack"))
        assertTrue(seek.wants("Texture packs"))
        assertTrue(!seek.wants("Shader"))
        seek.seek(fps.label, fps.also)
        assertTrue(seek.wants("50 fps"))
        assertTrue(!seek.wants("Texture pack"))
        // A PAL game's own name is found too, shown as the matched name.
        val pal = SettingsSearch.search("50 fps", rows, gameOnly = true)
        assertEquals(listOf("60 fps"), pal.map { it.row.label })
        assertEquals("50 fps", pal.first().choice)
        assertTrue(!com.joeysretro.joey64.launcher.components.RowSeek().wants("60 fps"))
    }

    /** The rows' other names ([SearchRow.also]) are the ones the game's Video tab writes (lost in the main merge, review 2026-12-06). */
    @Test fun otherNamesAreOnTheVideoTab() {
        val video = src(SettingsTab.Video)
        assertTrue("R.string.video_row_50fps" in video)
        assertTrue("R.string.texpack_title_one" in video)
        assertEquals(listOf(w(R.string.video_row_50fps)), rows.first { it.labelRes == R.string.video_row_60fps }.also)
        assertEquals(listOf(w(R.string.texpack_title_one)), rows.first { it.labelRes == R.string.video_row_texture_packs }.also)
    }

    @Test fun importedShaderResolutionLeadsToShader() {
        for (text in listOf(R.string.shader_resolution, R.string.shader_resolution_selected, R.string.shader_resolution_native)) {
            assertTrue(SettingsSearch.search(w(text), rows).any { it.row.labelRes == R.string.video_row_shader && it.row.perGame })
        }
    }

    @Test fun findsByNameAndChoice() {
        val hits = SettingsSearch.search("sha", rows)
        val names = hits.map { it.row.label }
        assertEquals(listOf(w(R.string.about_row_share_logs), w(R.string.video_row_shader), w(R.string.video_row_sharpening)), names.take(3))
        assertTrue(w(R.string.video_row_filters) in names)
        assertTrue(w(R.string.about_row_share_logs) in names)
        val filters = hits.first { it.row.labelRes == R.string.video_row_filters }
        assertEquals("Sharp", filters.choice)
        assertEquals(0..2, filters.choiceMatch)
        assertEquals(0..2, hits.first().labelMatch)
        assertTrue(names.indexOf(w(R.string.about_row_share_logs)) < names.indexOf(w(R.string.video_row_filters))) // tab order, as drawn
    }

    @Test fun emptyAndGameOnly() {
        assertTrue(SettingsSearch.search("   ", rows).isEmpty())
        val game = SettingsSearch.search("e", rows, gameOnly = true)
        assertTrue(game.isNotEmpty())
        assertTrue(game.all { it.row.perGame || it.row.controls != null })
        assertTrue(SettingsSearch.search("thermal", rows, gameOnly = true).isEmpty())
        assertTrue(SettingsSearch.search("latency", rows, gameOnly = true).isNotEmpty())
    }

    /** Release audit 0.2.13, M2: a game on Settings' chip leaves out the game tabs' rows it can't have; other tabs stay. */
    @Test fun chipGameKeepsOtherTabs() {
        val chip = SettingsSearch.search("e", rows, gameOnly = true, otherTabs = true)
        assertTrue(chip.none { it.row.tab in SettingsSearch.GAME_TABS && !it.row.perGame })
        assertTrue(SettingsSearch.search("thermal", rows, gameOnly = true, otherTabs = true).isEmpty())
        assertEquals(listOf(ControlsPlace.HOTKEYS), SettingsSearch.search("mute", rows, gameOnly = true, otherTabs = true).map { it.row.controls?.tab })
        assertEquals(listOf("Theme", "Theme colour", "Theme"), SettingsSearch.search("theme", rows, gameOnly = true, otherTabs = true).map { it.row.label })
        assertTrue(SettingsSearch.search("theme", rows, gameOnly = true).isEmpty())
        assertTrue(SettingsSearch.search("latency", rows, gameOnly = true, otherTabs = true).isNotEmpty())
    }

    /** Release audit 0.2.13, M4: inside a row's choices Y is neither shown nor taken. */
    @Test fun noSearchInsideChoices() {
        assertTrue(insideChoices(TestWords, listOf(Hint("A", w(R.string.hint_pick)), Hint("◀", w(R.string.hint_back_to_the_list)), Hint("B", w(R.string.hint_back)))))
        assertTrue(!insideChoices(TestWords, listOf(Hint("A", w(R.string.hint_change)), Hint("B", w(R.string.hint_back)))))
    }

    @Test fun placeNamesTabAndPage() {
        fun place(label: Int) = SettingsSearch.place(TestWords, rows.first { it.labelRes == label })
        assertEquals("Video", place(R.string.video_row_shader))
        assertEquals("Video › Frame rate", place(R.string.video_row_bfi))
        assertEquals("General › About", place(R.string.about_row_share_logs))
        assertEquals("Controls › Touch", place(R.string.touch_row_opacity))
        assertEquals("Controls › Save slots and undo", place(R.string.hotkeys_action_next_slot))
    }

    @Test fun hintsMoveResetToX() {
        val change = Hint("A", w(R.string.hint_change))
        val back = Hint("B", w(R.string.hint_back))
        val search = Hint("Y", w(R.string.hint_search_settings))
        assertEquals(listOf(change, search, Hint("X", w(R.string.hint_reset_to_default)), back),
            withSearchHint(TestWords, listOf(change, Hint("Y", w(R.string.hint_reset_to_default)), back)))
        assertEquals(listOf(search, back), withSearchHint(TestWords, listOf(back)))
        val inside = listOf(Hint("A", w(R.string.hint_pick)), Hint("◀", w(R.string.hint_back_to_the_list)), back)
        assertEquals(inside, withSearchHint(TestWords, inside))
    }

    @Test fun theHdrRowsAreFoundOnlyWhenTheyAreThere() {
        fun hdr(screen: Boolean, on: Boolean) = SettingsSearch.here(rows, screen, on).count { it.labelRes != SettingsPage.Colour.label && ("HDR" in w(it.labelRes) || it.labelRes == R.string.video_row_hdr_peak || it.labelRes == R.string.video_row_hdr_white) }
        assertEquals(listOf(0, 0, 2, 5), listOf(hdr(false, false), hdr(false, true), hdr(true, false), hdr(true, true)))
        assertEquals(rows.filterNot { it.labelRes == R.string.video_row_portrait_page || it.labelRes == R.string.touch_row_page_size }, SettingsSearch.here(rows, hdr = true, on = true))
        // Other screen's row is only there with a second screen or a TV, now or once.
        assertEquals(3, rows.size - SettingsSearch.here(rows, hdr = true, on = true, tvRow = false).size)
        assertEquals(3, rows.size - SettingsSearch.here(rows, hdr = true, on = true, twoScreens = false).size)
        val single = SettingsSearch.here(rows, hdr = true, on = true, twoScreens = false)
        val enabled = SettingsSearch.here(rows, hdr = true, on = true, twoScreens = false, pageSize = true)
        assertEquals(listOf(R.string.touch_row_page_size), (enabled - single.toSet()).map { it.labelRes })
        assertTrue(single.any { it.labelRes == R.string.video_row_portrait_page })
        assertTrue(single.none { it.labelRes == R.string.video_row_companion })
        assertTrue(single.any { it.labelRes == R.string.video_row_hints })
        // A build without a page from a game: no Companion screen.
        assertEquals(listOf(R.string.video_row_companion, R.string.video_row_portrait_page, R.string.video_row_hints, R.string.touch_row_page_size), (rows - SettingsSearch.here(rows, hdr = true, on = true, pages = false).toSet()).map { it.labelRes })
    }
}
