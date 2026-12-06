package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.launcher.components.Hint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SettingsSearchTest {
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
        val missing = SettingsSearch.rows.filter { r ->
            val s = src(r.tab)
            val label = when (r.label) { "60 fps" -> "fpsTitle"; "Texture packs" -> "\"Texture packs\""; else -> "\"${r.label}\"" }
            label !in s || (r.section.isNotEmpty() && "SectionLabel(\"${r.section}\")" !in s)
        }.map { "${it.tab} › ${it.section} › ${it.label}" }
        assertEquals(emptyList<String>(), missing)
    }

    @Test fun findsByNameAndChoice() {
        val hits = SettingsSearch.search("sha")
        val names = hits.map { it.row.label }
        assertEquals(listOf("Sharpening", "Shader"), names.take(2))
        assertTrue("N64 video filters" in names)
        assertTrue("Share logs" in names)
        val filters = hits.first { it.row.label == "N64 video filters" }
        assertEquals("Sharp", filters.choice)
        assertEquals(0..2, filters.choiceMatch)
        assertEquals(0..2, hits.first().labelMatch)
        assertTrue(names.indexOf("N64 video filters") < names.indexOf("Share logs")) // tab order, as drawn
    }

    @Test fun emptyAndGameOnly() {
        assertTrue(SettingsSearch.search("   ").isEmpty())
        val game = SettingsSearch.search("e", gameOnly = true)
        assertTrue(game.isNotEmpty())
        assertTrue(game.all { it.row.perGame })
        assertTrue(SettingsSearch.search("thermal", gameOnly = true).isEmpty())
        assertTrue(SettingsSearch.search("latency", gameOnly = true).isNotEmpty())
    }

    @Test fun placeNamesTabAndSection() {
        val shader = SettingsSearch.rows.first { it.label == "Shader" }
        assertEquals("Video › Look", SettingsSearch.place(shader))
        assertEquals("About", SettingsSearch.place(SettingsSearch.rows.first { it.label == "Share logs" }))
    }

    @Test fun hintsMoveResetToX() {
        assertEquals(listOf(Hint("A", "Change"), Hint("Y", "Search settings"), Hint("X", "Reset to default"), Hint("B", "Back")),
            withSearchHint(listOf(Hint("A", "Change"), Hint("Y", "Reset to default"), Hint("B", "Back"))))
        assertEquals(listOf(Hint("Y", "Search settings"), Hint("B", "Back")), withSearchHint(listOf(Hint("B", "Back"))))
        val inside = listOf(Hint("A", "Pick"), Hint("◀", "Back to the list"), Hint("B", "Back"))
        assertEquals(inside, withSearchHint(inside))
    }
}
