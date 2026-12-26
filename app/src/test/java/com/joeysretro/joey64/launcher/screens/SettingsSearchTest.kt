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
    private fun src(tab: SettingsTab?): String {
        val name = when (tab) {
            null -> "ControlsScreen"
            SettingsTab.Appearance -> "AppearanceTab"
            SettingsTab.Video -> "VideoTab"
            SettingsTab.Emulation -> "EmulationTab"
            SettingsTab.Audio -> "AudioTab"
            SettingsTab.OnScreen -> "OnScreenTab"
            SettingsTab.Saves -> "SavesTab"
            SettingsTab.Library -> "LibraryTab"
            SettingsTab.RetroAchievements -> "RaTab"
            SettingsTab.About -> "SettingsScreen"
        }
        // Gradle runs unit tests in the module folder (app/).
        val f = listOf(File("src/main/java/com/joeysretro/joey64/launcher/screens/$name.kt"),
            File("app/src/main/java/com/joeysretro/joey64/launcher/screens/$name.kt")).first { it.isFile }
        return f.readText()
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
        // Each row's and section's name is the same string resource the tab writes it with.
        val missing = rows.filter { r ->
            val s = src(r.tab)
            "R.string.${name(r.labelRes)}" !in s || (r.sectionRes != 0 && "SectionLabel(stringResource(R.string.${name(r.sectionRes)}))" !in s)
        }.map { "${it.tab} › ${it.section} › ${it.label}" }
        assertEquals(emptyList<String>(), missing)
    }

    /**
     * The reverse check (options gap audit 2026-12-11, settings audit 2026-12-10): every row a Settings tab draws
     * (its R.string.<tab>_row_ names) is in the search list, so a new row without its line fails here. Left out on
     * purpose: rows drawn only under another row's choice, where a jump would land nowhere.
     */
    @Test fun everyTabRowIsSearchable() {
        val notListed = setOf(
            "saves_row_continue_from", // only with Continue on Play = Always
            "video_row_50fps", // the 60 fps row's name on a PAL game, found as its SearchRow.also
        )
        val listed = rows.map { name(it.labelRes) }.toSet()
        val missing = SettingsTab.entries.flatMap { tab ->
            Regex("""R\.string\.([a-z0-9]+_row_[a-z0-9_]+)""").findAll(src(tab)).map { it.groupValues[1] }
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

    @Test fun findsByNameAndChoice() {
        val hits = SettingsSearch.search("sha", rows)
        val names = hits.map { it.row.label }
        assertEquals(listOf(w(R.string.video_row_sharpening), w(R.string.video_row_shader)), names.take(2))
        assertTrue(w(R.string.video_row_filters) in names)
        assertTrue(w(R.string.about_row_share_logs) in names)
        val filters = hits.first { it.row.labelRes == R.string.video_row_filters }
        assertEquals("Sharp", filters.choice)
        assertEquals(0..2, filters.choiceMatch)
        assertEquals(0..2, hits.first().labelMatch)
        assertTrue(names.indexOf(w(R.string.video_row_filters)) < names.indexOf(w(R.string.about_row_share_logs))) // tab order, as drawn
    }

    @Test fun emptyAndGameOnly() {
        assertTrue(SettingsSearch.search("   ", rows).isEmpty())
        val game = SettingsSearch.search("e", rows, gameOnly = true)
        assertTrue(game.isNotEmpty())
        assertTrue(game.all { it.row.perGame })
        assertTrue(SettingsSearch.search("thermal", rows, gameOnly = true).isEmpty())
        assertTrue(SettingsSearch.search("latency", rows, gameOnly = true).isNotEmpty())
    }

    /** Release audit 0.2.13, M2: a game on Settings' chip leaves out the game tabs' rows it can't have; other tabs stay. */
    @Test fun chipGameKeepsOtherTabs() {
        val chip = SettingsSearch.search("e", rows, gameOnly = true, otherTabs = true)
        assertTrue(chip.none { it.row.tab in SettingsSearch.GAME_TABS && !it.row.perGame })
        assertTrue(SettingsSearch.search("thermal", rows, gameOnly = true, otherTabs = true).isEmpty())
        assertTrue(SettingsSearch.search("mute", rows, gameOnly = true, otherTabs = true).isEmpty())
        assertEquals(listOf("Theme"), SettingsSearch.search("theme", rows, gameOnly = true, otherTabs = true).map { it.row.label })
        assertTrue(SettingsSearch.search("theme", rows, gameOnly = true).isEmpty())
        assertTrue(SettingsSearch.search("latency", rows, gameOnly = true, otherTabs = true).isNotEmpty())
    }

    /** Release audit 0.2.13, M4: inside a row's choices Y is neither shown nor taken. */
    @Test fun noSearchInsideChoices() {
        assertTrue(insideChoices(TestWords, listOf(Hint("A", w(R.string.hint_pick)), Hint("◀", w(R.string.hint_back_to_the_list)), Hint("B", w(R.string.hint_back)))))
        assertTrue(!insideChoices(TestWords, listOf(Hint("A", w(R.string.hint_change)), Hint("B", w(R.string.hint_back)))))
    }

    @Test fun placeNamesTabAndSection() {
        val shader = rows.first { it.labelRes == R.string.video_row_shader }
        assertEquals("Video › Look", SettingsSearch.place(TestWords, shader))
        assertEquals("About", SettingsSearch.place(TestWords, rows.first { it.labelRes == R.string.about_row_share_logs }))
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
        fun hdr(screen: Boolean, on: Boolean) = SettingsSearch.here(rows, screen, on).count { "HDR" in w(it.labelRes) || it.labelRes == R.string.video_row_hdr_peak || it.labelRes == R.string.video_row_hdr_white }
        assertEquals(listOf(0, 0, 1, 4), listOf(hdr(false, false), hdr(false, true), hdr(true, false), hdr(true, true)))
        assertEquals(rows, SettingsSearch.here(rows, hdr = true, on = true))
        // Other screen's row is only there with a second screen or a TV, now or once.
        assertEquals(1, rows.size - SettingsSearch.here(rows, hdr = true, on = true, otherScreen = false).size)
    }
}
