package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtherScreenTest {
    private val tv = 5
    private val second = 2
    private fun plan(want: ScreenWants, tv: Int? = null, second: Int? = null, pages: Boolean = true) = OtherScreen.plan(want, tv, second, pages)

    @Test fun theGameGoesToATvByItself() {
        val on = ScreenWants()
        assertEquals(mapOf(tv to ScreenRole.Game), plan(on, tv = tv))
        // The device's second screen isn't a TV, and a TV isn't the second screen.
        assertEquals(emptyMap<Int, ScreenRole>(), plan(on, second = second))
        assertEquals(mapOf(tv to ScreenRole.Game), plan(on, tv, second))
        assertEquals(emptyMap<Int, ScreenRole>(), plan(ScreenWants(OtherScreen.MIRROR), tv = tv))
        assertEquals(on, ScreenWants.of(VideoSettings.resolve(emptyMap(), null)))
    }

    @Test fun aTvAndTheSecondScreenWorkAtTheSameTime() {
        assertEquals(mapOf(tv to ScreenRole.Game, second to ScreenRole.Page), plan(ScreenWants(OtherScreen.INFO), tv, second))
        // On a device with one screen the page is the device's own to show.
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(OtherScreen.INFO), tv))
        // Until the pages are there it is TV only.
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(OtherScreen.INFO), tv, second, pages = false))
    }

    @Test fun companionIsForNoTvOrMirror() {
        assertEquals(mapOf(second to ScreenRole.Page), plan(ScreenWants(companion = true), second = second))
        assertEquals(mapOf(second to ScreenRole.Page), plan(ScreenWants(OtherScreen.MIRROR, companion = true), tv, second))
        // With the game on a TV, TV output alone decides.
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(companion = true), tv, second))
        assertEquals(emptyMap<Int, ScreenRole>(), plan(ScreenWants(companion = true), second = second, pages = false))
    }

    @Test fun swapRestsWhileATvIsConnected() {
        assertEquals(mapOf(second to ScreenRole.Game), plan(ScreenWants(swap = true), second = second))
        assertEquals(mapOf(second to ScreenRole.Game), plan(ScreenWants(companion = true, swap = true), second = second))
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(swap = true), tv, second))
        // Mirror: the game stays on the main screen.
        assertEquals(emptyMap<Int, ScreenRole>(), plan(ScreenWants(OtherScreen.MIRROR, swap = true), tv, second))
        assertEquals(emptyMap<Int, ScreenRole>(), plan(ScreenWants(swap = true)))
    }

    private fun onSecond(away: Boolean, farPad: Boolean, pad: Int, players: Collection<Int>, about: Int? = null, touch: Boolean = false) =
        OtherScreen.menuThere(away, tv = false, touch, farPad, pad, players, about)
    private fun onTv(farPad: Boolean, touch: Boolean = false, pad: Int = 7, players: Collection<Int> = listOf(7), away: Boolean = true) =
        OtherScreen.menuThere(away, tv = true, touch, farPad, pad, players)

    @Test fun onTheSecondScreenTheMenuIsWhereItsControllerIs() {
        assertFalse(onSecond(away = true, farPad = false, pad = 7, players = listOf(7)))
        assertTrue(onSecond(away = true, farPad = true, pad = 7, players = listOf(7)))
        // A connected controller no player has: its menu button pauses, on the device.
        assertFalse(onSecond(away = true, farPad = true, pad = 7, players = emptyList()))
        assertFalse(onSecond(away = true, farPad = true, pad = 7, players = listOf(9)))
        // The card that asks about it, new or just gone, is where its player looks.
        assertTrue(onSecond(away = true, farPad = true, pad = 7, players = emptyList(), about = 7))
        assertFalse(onSecond(away = true, farPad = true, pad = 7, players = emptyList(), about = 9))
        // The game is on the device: so is its menu.
        assertFalse(onSecond(away = false, farPad = true, pad = 7, players = listOf(7)))
        // Nor for the device's own controls or a finger there.
        assertFalse(onSecond(away = true, farPad = false, pad = OtherScreen.NOBODY, players = emptyList(), touch = true))
    }

    @Test fun onATvTheMenuIsThereUnlessAFingerAskedForIt() {
        assertTrue(onTv(farPad = false))                                  // the device's own controls
        assertTrue(onTv(farPad = false, pad = OtherScreen.NOBODY, players = emptyList())) // nothing pressed yet: a start's cards
        assertTrue(onTv(farPad = true))                                   // a separate controller
        assertTrue(onTv(farPad = true, players = emptyList()))            // one no player has
        assertFalse(onTv(farPad = false, touch = true))
        assertFalse(onTv(farPad = false, touch = true, players = emptyList()))
        // The game is on the device: so is its menu.
        assertFalse(onTv(farPad = false, away = false))
    }

    @Test fun onATvTheStatsAreThereWhoeverPlays() {
        val s = OtherScreen.StatsPlace()
        s.press(farPad = false, now = 100)
        assertTrue(OtherScreen.statsThere(tv = true, s))
        assertFalse(OtherScreen.statsThere(tv = false, s))
        s.press(farPad = true, now = 200)
        assertTrue(OtherScreen.statsThere(tv = true, s)); assertTrue(OtherScreen.statsThere(tv = false, s))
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
        // The controller went: the next screen starts with the stats on the device, also right after that controller played.
        s.farGone(); assertFalse(s.there)
        s.reset(far = false, any = true, now = 10_650); assertFalse(s.there)
        s.press(farPad = false, now = 10_700); assertFalse(s.there)
        s.press(farPad = true, now = 10_800); assertTrue(s.there)
    }

    @Test fun aSeparateControllerThatPlaysHasTheStatsThereAtOnce() {
        val s = OtherScreen.StatsPlace()
        s.reset(far = true, any = true, now = 19_000); assertTrue(s.there)
        // The device's own controls take them back with their first press: that controller hasn't been used here yet.
        s.press(farPad = false, now = 20_000); assertFalse(s.there)
    }

    @Test fun noPlayerWithAControllerEndsTheQuietTime() {
        val s = OtherScreen.StatsPlace()
        s.press(farPad = true, now = 19_000)
        s.reset(far = false, any = false, now = 19_500); assertFalse(s.there)
        s.reset(far = false, any = true, now = 19_600); assertFalse(s.there)
    }

    @Test fun aNewWindowKeepsTheQuietTime() {
        val s = OtherScreen.StatsPlace()
        s.press(farPad = true, now = 19_000)
        s.reset(far = true, any = true, now = 19_500)
        s.press(farPad = false, now = 20_000); assertTrue(s.there)
        // Two players, the device's own controls were last: the separate one was used a moment ago.
        s.reset(far = false, any = true, now = 21_000); assertTrue(s.there)
        s.press(farPad = false, now = 24_000); assertFalse(s.there)
        s.reset(far = false, any = true, now = 24_100); assertFalse(s.there)
    }

    @Test fun onlyAPlayersControllerThatIsThereCounts() {
        assertFalse(OtherScreen.farPlays(OtherScreen.NOBODY, emptyList())) // one left out has no player
        assertTrue(OtherScreen.farPlays(OtherScreen.NOBODY, listOf(7)))
        assertTrue(OtherScreen.farPlays(7, listOf(7)))
        assertFalse(OtherScreen.farPlays(7, emptyList()))                  // it went
        assertTrue(OtherScreen.farPlays(7, listOf(9)))                     // another player's is still there
        assertFalse(OtherScreen.farPlays(OtherScreen.OWN, listOf(7)))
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
        assertFalse(small(1600, 1200, 40f, 30f)); assertFalse(small(1600, 1200, 10f, 10f)); assertFalse(small(1920, 1080, 16f, 9f))
        assertTrue(small(640, 480, 64f, 48f))         // 3.1 inches
    }

    @Test fun theChoicesWithoutPages() {
        val w = com.joeysretro.joey64.TestWords
        assertFalse(OtherScreen.pages)
        assertEquals(listOf("TV only", "Mirror"), VideoChoices.of(VideoKey.TvOutput).map { it.label(w) })
        assertEquals("tv", VideoKey.TvOutput.default)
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
