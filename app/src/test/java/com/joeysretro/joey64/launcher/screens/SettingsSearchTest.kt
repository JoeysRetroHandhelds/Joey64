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
            (listOf(r.label) + r.also).any { "\"$it\"" !in s } || (r.section.isNotEmpty() && "SectionLabel(\"${r.section}\")" !in s)
        }.map { "${it.tab} › ${it.section} › ${it.label}" }
        assertEquals(emptyList<String>(), missing)
    }

    /**
     * Release audit 0.2.13, S6: a game's Video tab names two rows differently ("Texture pack"; "50 fps" on a PAL game), and
     * the jump only found a row named exactly as the result, so it landed nowhere.
     */
    @Test fun jumpFindsAGamesOwnRowNames() {
        val tex = SettingsSearch.rows.first { it.label == "Texture packs" }
        val fps = SettingsSearch.rows.first { it.label == "60 fps" }
        val seek = com.joeysretro.joey64.launcher.components.RowSeek()
        seek.seek(tex.label, tex.also)
        assertTrue(seek.wants("Texture pack"))
        assertTrue(seek.wants("Texture packs"))
        assertTrue(!seek.wants("Shader"))
        seek.seek(fps.label, fps.also)
        assertTrue(seek.wants("50 fps"))
        assertTrue(!seek.wants("Texture pack"))
        // A PAL game's own name is found too, shown as the matched name.
        val pal = SettingsSearch.search("50 fps", gameOnly = true)
        assertEquals(listOf("60 fps"), pal.map { it.row.label })
        assertEquals("50 fps", pal.first().choice)
        assertTrue(!com.joeysretro.joey64.launcher.components.RowSeek().wants("60 fps"))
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

    /** Release audit 0.2.13, M2: a game on Settings' chip leaves out the game tabs' rows it can't have; other tabs stay. */
    @Test fun chipGameKeepsOtherTabs() {
        val chip = SettingsSearch.search("e", gameOnly = true, otherTabs = true)
        assertTrue(chip.none { it.row.tab in SettingsSearch.GAME_TABS && !it.row.perGame })
        assertTrue(SettingsSearch.search("thermal", gameOnly = true, otherTabs = true).isEmpty())
        assertTrue(SettingsSearch.search("mute", gameOnly = true, otherTabs = true).isEmpty())
        assertEquals(listOf("Theme"), SettingsSearch.search("theme", gameOnly = true, otherTabs = true).map { it.row.label })
        assertTrue(SettingsSearch.search("theme", gameOnly = true).isEmpty())
        assertTrue(SettingsSearch.search("latency", gameOnly = true, otherTabs = true).isNotEmpty())
    }

    /** Release audit 0.2.13, M4: inside a row's choices Y is neither shown nor taken. */
    @Test fun noSearchInsideChoices() {
        assertTrue(insideChoices(listOf(Hint("A", "Pick"), Hint("◀", "Back to the list"), Hint("B", "Back"))))
        assertTrue(!insideChoices(listOf(Hint("A", "Change"), Hint("B", "Back"))))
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
