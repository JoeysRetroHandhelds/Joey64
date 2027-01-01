package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.R
import com.joeysretro.joey64.TestWords
import com.joeysretro.joey64.emulation.EmuKey
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.RowArrow
import com.joeysretro.joey64.onscreen.OnScreen
import com.joeysretro.joey64.onscreen.StatsMode
import com.joeysretro.joey64.saves.SavesOptions
import com.joeysretro.joey64.video.VideoKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Start on a page inside a settings tab puts back that page's rows and nothing else. */
class PageResetTest {
    private val video = SettingsPage.entries.filter { it.tab == SettingsTab.Video }

    @Test fun everyVideoPageHasItsOwnKeys() {
        for (p in video) assertTrue(p.name, pageVideoKeys(p).isNotEmpty())
        val all = video.flatMap { pageVideoKeys(it) }
        assertEquals(all.size, all.toSet().size)
        // The tab's own rows are on no page.
        for (k in listOf(VideoKey.Resolution, VideoKey.Aspect, VideoKey.Widescreen, VideoKey.Shader, VideoKey.TexPack)) assertFalse(k.name, k in all)
    }

    @Test fun emulationKeys() {
        assertEquals(setOf(EmuKey.Thermal), pageEmuKeys(SettingsPage.FastForward))
        assertEquals(setOf(EmuKey.RunAheadMethod, EmuKey.CpuCore, EmuKey.ViRefresh), pageEmuKeys(SettingsPage.EmulationAdvanced))
    }

    @Test fun overlayAndNotificationsLeaveEachOtherAlone() {
        val mine = OnScreen(stats = StatsMode.Full, popStates = false)
        assertEquals(OnScreen(popStates = false), mine.pageDefaults(SettingsPage.Overlay))
        assertEquals(OnScreen(stats = StatsMode.Full), mine.pageDefaults(SettingsPage.Notifications))
    }

    @Test fun savesPages() {
        val mine = SavesOptions(saveOnQuit = false, quitSaves = 3, backupsKeep = 10, increment = true, timedMinutes = 5)
        assertEquals(SavesOptions(saveOnQuit = false, backupsKeep = 10), mine.pageDefaults(SettingsPage.SaveStates))
        assertEquals(mine.copy(backupsKeep = SavesOptions().backupsKeep), mine.pageDefaults(SettingsPage.Backup))
    }

    @Test fun pagesWithNothingToPutBack() {
        for (p in listOf(SettingsPage.About, SettingsPage.ImportExport, SettingsPage.Covers, SettingsPage.RaAccount)) assertFalse(p.name, pageResets(p, false))
        assertTrue(pageResets(SettingsPage.FastForward, false))
        assertFalse(pageResets(SettingsPage.FastForward, true))
    }

    @Test fun theHintNamesThePage() {
        val h = withResetHint(TestWords, listOf(Hint("A", "Change"), Hint("B", "Back")), page = true)
        assertEquals(Hint("Start", TestWords.get(R.string.touch_hint_reset_page)), h[1])
        assertEquals("Reset page", h[1].action)
    }

    @Test fun settingsHelpFollowsTheSelectedScope() {
        fun help(game: Boolean): String {
            val nav = PageNav(null, null, ForGame(if (game) "Example" else "Global", game) {}) {}
            return navPanel(TestWords, nav, PageNav.FOR) { emptyList() }!!.help
        }
        assertEquals(TestWords.get(R.string.settings_chip_help), help(false))
        assertEquals(TestWords.get(R.string.game_settings_for_game_help, "Example"), help(true))
    }

    @Test fun theArrowOnlyWhereSomethingOpens() {
        assertEquals("Dark", RowArrow.of("Dark  ›", false))
        assertEquals("Dark", RowArrow.of("Dark  ▾", false))
        assertEquals("Dark  ▾", RowArrow.of("Dark", true))
        assertEquals("Dark  ▾", RowArrow.of("Dark  ›", true))
    }
}
