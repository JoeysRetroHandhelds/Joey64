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
    private fun src(tab: SettingsTab): String {
        val name = when (tab) {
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

    @Test fun everyRowIsStillOnItsTab() {
        // A renamed or moved row fails here instead of going missing from search.
        // Each row's and section's name is the same string resource the tab writes it with.
        val missing = rows.filter { r ->
            val s = src(r.tab)
            "R.string.${name(r.labelRes)}" !in s || (r.sectionRes != 0 && "SectionLabel(stringResource(R.string.${name(r.sectionRes)}))" !in s)
        }.map { "${it.tab} › ${it.section} › ${it.label}" }
        assertEquals(emptyList<String>(), missing)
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
}
