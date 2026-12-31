package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OtherScreenTest {
    private val tv = 5
    private val second = 2
    private fun plan(want: ScreenWants, tv: Int? = null, second: Int? = null, page: Boolean = true) = OtherScreen.plan(want, tv, second, page)

    @Test fun theGameGoesToATvByItself() {
        val on = ScreenWants()
        assertEquals(mapOf(tv to ScreenRole.Game), plan(on, tv = tv))
        // The device's second screen isn't a TV, and a TV isn't the second screen.
        assertEquals(emptyMap<Int, ScreenRole>(), plan(on, second = second))
        assertEquals(mapOf(tv to ScreenRole.Game), plan(on, tv, second))
        assertEquals(emptyMap<Int, ScreenRole>(), plan(ScreenWants(OtherScreen.MIRROR), tv = tv))
        assertEquals(on.copy(companion = true), ScreenWants.of(VideoSettings.resolve(emptyMap(), null)))
    }

    @Test fun aTvAndTheSecondScreenWorkAtTheSameTime() {
        assertEquals(mapOf(tv to ScreenRole.Game, second to ScreenRole.Page), plan(ScreenWants(OtherScreen.INFO), tv, second))
        // On a device with one screen the page is the device's own to show.
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(OtherScreen.INFO), tv))
        // A game without a page: as TV only.
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(OtherScreen.INFO), tv, second, page = false))
    }

    @Test fun companionIsForNoTvOrMirror() {
        assertEquals(mapOf(second to ScreenRole.Page), plan(ScreenWants(companion = true), second = second))
        assertEquals(mapOf(second to ScreenRole.Page), plan(ScreenWants(OtherScreen.MIRROR, companion = true), tv, second))
        // With the game on a TV, TV output alone decides.
        assertEquals(mapOf(tv to ScreenRole.Game), plan(ScreenWants(companion = true), tv, second))
        assertEquals(emptyMap<Int, ScreenRole>(), plan(ScreenWants(companion = true), second = second, page = false))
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

    @Test fun thePageIsHereOnlyWhileTheGameIsAway() {
        assertTrue(OtherScreen.pageHere(ScreenWants(OtherScreen.INFO), tv, null))
        assertFalse(OtherScreen.pageHere(ScreenWants(OtherScreen.INFO), tv, second)) // on the second screen
        assertTrue(OtherScreen.pageHere(ScreenWants(companion = true, swap = true), null, second))
        assertFalse(OtherScreen.pageHere(ScreenWants(swap = true), null, second))
        assertFalse(OtherScreen.pageHere(ScreenWants(companion = true), null, second))
        // Swap screens rests while a TV is connected, and nothing is away without another screen.
        assertFalse(OtherScreen.pageHere(ScreenWants(OtherScreen.MIRROR, companion = true, swap = true), tv, second))
        assertFalse(OtherScreen.pageHere(ScreenWants(companion = true, swap = true), tv, second))
        for (w in listOf(ScreenWants(OtherScreen.INFO), ScreenWants(companion = true, swap = true))) assertFalse(OtherScreen.pageHere(w, null, null))
    }

    /** The defaults ask for no page with any screens connected, so none is made. */
    @Test fun offAsksForNoPage() {
        for (t in listOf(null, tv)) for (s in listOf(null, second)) {
            assertFalse(ScreenRole.Page in plan(ScreenWants(), t, s).values)
            assertFalse(OtherScreen.pageHere(ScreenWants(), t, s))
        }
    }

    @Test fun theChoices() {
        val w = com.joeysretro.joey64.TestWords
        val tv = VideoChoices.of(VideoKey.TvOutput)
        assertEquals(listOf("TV only", "TV + Game info", "Mirror"), tv.map { it.label(w) })
        assertEquals(listOf("info"), tv.filter { it.experimental }.map { it.value })
        assertEquals("tv", VideoKey.TvOutput.default)
        assertEquals("on", VideoKey.CompanionScreen.default)
        assertEquals("off", VideoKey.PortraitPage.default)
        assertEquals("off", VideoKey.SwapScreens.default)
    }

    @Test fun companionDefaultsToOnButHonoursAnExplicitOffFromAnOlderVersion() {
        val key = VideoKey.CompanionScreen
        val previous = VideoSettings.toJson(mapOf(key to "off", VideoKey.PortraitPage to "off"))
        assertEquals("off", previous.getString("companion_screen"))
        val saved = VideoSettings.fromJson(previous)
        fun wants(values: Map<VideoKey, String>) = ScreenWants.of(VideoSettings.resolve(values, null))
        assertFalse(wants(saved).companion)
        assertTrue(plan(wants(saved), second = second).isEmpty())
        val fresh = wants(emptyMap())
        assertEquals(fresh, wants(saved - key))
        assertEquals(mapOf(second to ScreenRole.Page), plan(fresh, second = second))
        assertTrue(plan(fresh, second = second, page = false).isEmpty())
        assertEquals(mapOf(tv to ScreenRole.Game), plan(fresh, tv, second))
        val swap = wants(mapOf(VideoKey.SwapScreens to "on"))
        assertEquals(mapOf(second to ScreenRole.Game), plan(swap, second = second))
        assertTrue(OtherScreen.pageHere(swap, null, second))
    }

    @Test fun aPageIsOnlyWantedWhereItCanShow() {
        val swapped = ScreenWants(companion = true, swap = true)
        for (w in listOf(ScreenWants(companion = true), swapped)) {
            assertTrue(OtherScreen.pageWanted(w, null, 5)); assertFalse(OtherScreen.pageWanted(w, null, null))
            assertFalse(OtherScreen.pageWanted(w, null, 5, refused = setOf(5)))
        }
        val info = ScreenWants(OtherScreen.INFO)
        for (w in listOf(info, ScreenWants(companion = true))) assertFalse("no page in the build", OtherScreen.pageWanted(w, null, 5, pages = false) || OtherScreen.pageWanted(w, 7, 5, pages = false))
        assertTrue(OtherScreen.pageWanted(info, 7, null)); assertTrue(OtherScreen.pageWanted(info, 7, 5))
        assertFalse(OtherScreen.pageWanted(info, 7, null, refused = setOf(7))); assertFalse(OtherScreen.pageWanted(info, 7, 5, refused = setOf(5)))
        for (w in listOf(ScreenWants(), ScreenWants(swap = true), ScreenWants(OtherScreen.MIRROR))) assertFalse(OtherScreen.pageWanted(w, 7, 5))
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

    @Test fun menusOnATvAreTheLibrarysSize() {
        fun at(w: Int, h: Int, dpi: Int, own: Int) = tvDensity(w, h, dpi, own)
        // Android's own values stay, and so does a TV that draws larger.
        org.junit.Assert.assertEquals(320, at(1920, 1080, 320, 468))
        org.junit.Assert.assertEquals(640, at(3840, 2160, 640, 468))
        org.junit.Assert.assertEquals(213, at(1280, 720, 213, 468))
        org.junit.Assert.assertEquals(480, at(1920, 1080, 480, 468))
        // 213 dpi at 1080p beside a 1080p screen at 369 dpi: the mirrored library's size.
        org.junit.Assert.assertEquals(369, at(1920, 1080, 213, 468))
        org.junit.Assert.assertEquals(738, at(3840, 2160, 213, 468))
        // A tablet's or unfolded screen, or one that says nothing: a usual TV's size.
        org.junit.Assert.assertEquals(320, at(1920, 1080, 213, 800))
        org.junit.Assert.assertEquals(320, at(1920, 1080, 213, 0))
    }
}
