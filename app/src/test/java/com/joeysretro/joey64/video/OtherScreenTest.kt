package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtherScreenTest {
    private fun there(choice: String, second: Boolean = false, far: Boolean = false, touched: Boolean = false) =
        OtherScreen.menuThere(choice, touchable = second, farPad = far, touched = touched)

    @Test fun menuGoesToTheHandsThatPressed() {
        assertFalse(there(OtherScreen.GAME))
        assertFalse(there(OtherScreen.GAME, touched = true))
        assertTrue(there(OtherScreen.GAME, far = true))
        assertFalse(there(OtherScreen.GAME, second = true))
    }

    @Test fun menuAndStatsPutsTheMenuThere() {
        assertTrue(there(OtherScreen.MENU))
        assertTrue(there(OtherScreen.MENU, second = true, touched = true))
        // A TV can't be touched: a finger on the phone gets the menu on the phone.
        assertFalse(there(OtherScreen.MENU, touched = true))
    }

    @Test fun theStatsFollowWhoPlays() {
        val s = OtherScreen.StatsPlace()
        s.press(farPad = false, now = 100); assertFalse(s.there)
        s.press(farPad = true, now = 1_000); assertTrue(s.there)
        // Two players: the separate controller was used a moment ago, so they stay on the TV.
        s.press(farPad = false, now = 2_000); assertTrue(s.there)
        s.press(farPad = true, now = 5_500)
        s.press(farPad = false, now = 10_499); assertTrue(s.there)
        // It is quiet: the device's own controls take them back, and the controller takes them again at once.
        s.press(farPad = false, now = 10_500); assertFalse(s.there)
        s.press(farPad = true, now = 10_600); assertTrue(s.there)
        // Unplugged: the next one starts with the stats on the device, also right after that controller played.
        s.reset(); assertFalse(s.there)
        s.press(farPad = false, now = 10_700); assertFalse(s.there)
        s.press(farPad = true, now = 10_800); assertTrue(s.there)
    }

    @Test fun aSeparateControllerThatPlaysHasTheStatsThereAtOnce() {
        val s = OtherScreen.StatsPlace()
        s.reset(far = true); assertTrue(s.there)
        // The device's own controls take them back with their first press: that controller hasn't been used here yet.
        s.press(farPad = false, now = 20_000); assertFalse(s.there)
    }

    @Test fun aSmallScreenOnACableIsTheDevicesOwnSecondOne() {
        fun dpi(px: Int, mm: Float) = px / (mm / 25.4f)
        fun small(w: Int, h: Int, wMm: Float, hMm: Float) = OtherScreen.clipOn(w, h, dpi(w, wMm), dpi(h, hMm))
        assertTrue(small(1920, 1080, 121.8f, 68.5f))  // 5.5 inches
        assertTrue(small(1080, 1920, 68.5f, 121.8f))  // the same, built upright
        assertTrue(small(1240, 1080, 74f, 64f))       // 3.9 inches
        assertTrue(small(1920, 1200, 193.8f, 121.1f)) // 9.0 inches
        assertFalse(small(1920, 1080, 222f, 125f))    // 10 inches
        assertFalse(small(1920, 1080, 344f, 194f))    // 15.6 inches
        assertFalse(small(3840, 2160, 1210f, 680f))   // 55 inches
        // No size: a TV, also with the round density Android gives such a screen, which would make it 7 inches.
        for (d in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) assertFalse(OtherScreen.clipOn(1920, 1080, d, d))
        assertFalse(OtherScreen.clipOn(1920, 1080, 320f, 320f)); assertFalse(OtherScreen.clipOn(1280, 720, 213f, 213f))
        assertFalse(OtherScreen.clipOn(3840, 2160, 640f, 640f)); assertFalse(OtherScreen.clipOn(0, 0, 400f, 400f))
        // Its shape instead of its size, as some TVs give it.
        assertFalse(small(1920, 1080, 160f, 90f)); assertFalse(small(1280, 800, 160f, 100f))
    }

    @Test fun offIsMirrorOnATv() {
        assertFalse(OtherScreen.second)
        val w = com.joeysretro.joey64.TestWords
        assertEquals("Mirror this screen", VideoChoices.label(w, VideoKey.OtherScreen, OtherScreen.OFF))
        assertEquals("Only the game", VideoChoices.label(w, VideoKey.OtherScreen, OtherScreen.GAME))
        assertEquals("Menu and stats", VideoChoices.label(w, VideoKey.OtherScreen, OtherScreen.MENU))
    }

    @Test fun offIsNeverThere() {
        for (f in listOf(false, true)) for (s in listOf(false, true)) assertFalse(there(OtherScreen.OFF, second = s, far = f))
    }

    @Test fun onlyScreensSomebodyCanSee() {
        for (t in listOf(OtherScreen.INTERNAL, OtherScreen.CABLE, OtherScreen.WIFI)) assertTrue(OtherScreen.seen(t, private = false, product = false))
        // The simulated display of the developer options (4), a recording or another app's window (5).
        for (t in listOf(4, 5, 6)) for (p in listOf(false, true)) assertFalse(OtherScreen.seen(t, private = false, product = p))
        for (t in 0..5) assertFalse(OtherScreen.seen(t, private = true, product = true))
        assertTrue(OtherScreen.seen(0, private = false, product = true)); assertFalse(OtherScreen.seen(0, private = false, product = false))
    }

    @Test fun pictureNames() {
        assertEquals("1080p, 60 Hz", OtherScreen.picture(1920, 1080, 59.94f))
        assertEquals("4K, 120 Hz", OtherScreen.picture(3840, 2160, 120f))
        assertEquals("960 x 720, 60 Hz", OtherScreen.picture(960, 720, 60.1f))
    }

    @Test fun rowIsOffUntilPicked() {
        assertEquals(OtherScreen.OFF, VideoSettings.resolve(emptyMap(), null)[VideoKey.OtherScreen])
        assertEquals(listOf(OtherScreen.OFF, OtherScreen.GAME, OtherScreen.MENU), VideoChoices.of(VideoKey.OtherScreen).map { it.value })
    }

    @Test fun aScreenBackBeforeTheSaveEndsStillLeavesThePauseOwed() {
        val p = LostPause()
        p.lost(menuThere = false) // the picker is hidden, the save runs
        // the game's surface comes back on the other screen: nothing here
        p.closed(seen = false) // the save ends
        assertTrue(p.owed)
        p.shown()
        assertFalse(p.owed)
    }
    @Test fun aMenuThatWasThereIsThePause() {
        val p = LostPause()
        p.lost(menuThere = true)
        assertFalse(p.owed)
        p.lost(menuThere = false)
        p.closed(seen = true)
        assertFalse(p.owed)
    }
}
