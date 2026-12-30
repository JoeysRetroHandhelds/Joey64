package com.joeysretro.joey64.touch

import com.joeysretro.joey64.controls.HotkeyAction
import com.joeysretro.joey64.controls.N64Button
import com.joeysretro.joey64.controls.PlayerInput
import com.joeysretro.joey64.launcher.gamesettings.GameSettingsModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs

class TouchTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun near(a: Float, b: Float, e: Float = 0.01f) = assertTrue("$a vs $b", abs(a - b) <= e)
    private fun placedOf(kind: TouchKind, w: Float, h: Float, portrait: Boolean = false, list: List<TouchControl> = if (portrait) TouchLayouts.PORTRAIT else TouchLayouts.LANDSCAPE) =
        TouchLayouts.place(list.first { it.kind == kind }, w, h, portrait)

    /** At the drawing's own size (832 x 374, one unit a pixel) every control is where the mockup draws it. */
    @Test fun rightAndBottomAnchorsSnapToTheDrawnGridOnOddSizes() {
        val c = TouchLayouts.LANDSCAPE.first { it.kind == TouchKind.A }
        for (portrait in listOf(false, true)) {
            val w = if (portrait) 374f else 835f
            val h = if (portrait) 835f else 374f
            val moved = TouchLayouts.moveTo(c, w - 110, h - 110, w, h, portrait, TouchLayouts.GRID)
            val placed = TouchLayouts.place(moved, w, h, portrait)
            near(placed.cx, if (portrait) 264f else 728f)
            near(placed.cy, if (portrait) 728f else 264f)
        }
    }

    @Test fun landscapeIsTheMockups() {
        val a = placedOf(TouchKind.A, 832f, 374f); near(a.cx, 774f); near(a.cy, 282f); near(a.w, 64f)
        val z = placedOf(TouchKind.Z, 832f, 374f); near(z.cx, 697f); near(z.cy, 308f)
        val l = placedOf(TouchKind.L, 832f, 374f); near(l.cx, 70f); near(l.cy, 29f)
        val st = placedOf(TouchKind.Stick, 832f, 374f); near(st.cx, 100f); near(st.cy, 262f); near(st.w, 150f)
    }

    /** On a 16:9 screen the right side keeps its distance from the right edge (mockup screen 2). */
    @Test fun sixteenNineKeepsTheRightSideOnTheRight() {
        val a = placedOf(TouchKind.A, 1920f, 1080f)
        val u = 1080f / 374f
        near(a.cx, 1920f - (832f - 774f) * u, 0.5f)
        near(placedOf(TouchKind.Stick, 1920f, 1080f).cx, 100f * u, 0.5f)
    }

    /** Portrait keeps the controls above the bottom edge: on the 1080 x 2400 phone, the mockup's places. */
    @Test fun portraitDefaultClearsPictureAndOtherTargets() {
        val original = TouchLayouts.PORTRAIT
        val saved = original.map { it.copy() }
        assertTrue(TouchLayouts.fit(saved, 1080f, 1920f) === saved)
        assertEquals(150f, TouchLayouts.fit(original, 1080f, 2400f).single { it.kind == TouchKind.Stick }.y, .01f)
        for (pixels in 1080..2400) {
            val h = pixels.toFloat()
            val controls = TouchLayouts.fit(original, 1080f, h)
            val placed = controls.map { TouchLayouts.place(it, 1080f, h, true) }
            val bottom = h * TouchLayouts.gameTop(1080f, h) / 1000f + 810f
            val shoulders = placed.filter { it.c.kind == TouchKind.L || it.c.kind == TouchKind.R }
            assertEquals(2, shoulders.size)
            assertEquals(TouchLayouts.detailScale(shoulders[0].c), TouchLayouts.detailScale(shoulders[1].c), 0.001f)
            for (shoulder in shoulders) {
                val glow = 6f * TouchLayouts.unit(1080f, h, true) * TouchLayouts.detailScale(shoulder.c)
                assertTrue("pressed $pixels", shoulder.cy - shoulder.h / 2 - glow > bottom)
            }
            for ((i, p) in placed.withIndex()) {
                assertTrue("$pixels ${p.c.kind}", p.cy - p.h / 2 > bottom + 3)
                assertTrue(p.cy + p.h / 2 < h)
                for (q in placed.take(i)) {
                    assertTrue("$pixels ${p.c.kind} ${q.c.kind}",
                        abs(p.cx - q.cx) >= (p.w + q.w) / 2 || abs(p.cy - q.cy) >= (p.h + q.h) / 2 ||
                            (p.c.kind == TouchKind.A && q.c.kind == TouchKind.B &&
                                kotlin.math.hypot(p.cx - q.cx, p.cy - q.cy) > p.r + q.r))
                }
            }
        }
    }

    @Test fun portraitTargetsFollowDrawingAndSurviveFirstEdit() {
        for (h in listOf(1081f, 1440f, 1920f, 2400f)) {
            val controls = TouchLayouts.fit(TouchLayouts.PORTRAIT, 1080f, h)
            val settings = TouchSettings(portrait = controls)
            val saved = TouchSettings.fromJson(JSONObject(settings.toJson().toString())).layout(true)
            assertEquals(controls, TouchLayouts.fit(saved, 1080f, h))
            val t = TouchInput(Events())
            t.setup(saved, 1080f, h, true, settings)
            for ((kind, button) in listOf(TouchKind.A to N64Button.A, TouchKind.B to N64Button.B,
                    TouchKind.L to N64Button.L, TouchKind.R to N64Button.R, TouchKind.Z to N64Button.Z)) {
                val p = placedOf(kind, 1080f, h, true, controls)
                t.down(0, p.cx, p.cy)
                assertEquals("$h $kind", bit(button), t.buttonBits())
                t.up(0)
            }
        }
    }

    @Test fun portraitIsTheMockups() {
        val u = 1080f / 374f
        val a = placedOf(TouchKind.A, 1080f, 2400f, portrait = true)
        near(a.cx, 322f * u, 0.5f); near(a.cy, 590f * u, 0.5f)
        val start = placedOf(TouchKind.Start, 1080f, 2400f, portrait = true)
        near(start.cy, 774f * u, 0.5f)
    }

    @Test fun movedControlLandsWhereDropped() {
        val c = TouchLayouts.LANDSCAPE.first { it.kind == TouchKind.Z }
        val moved = TouchLayouts.moveTo(c, 300f, 200f, 2400f, 1080f, false)
        val p = TouchLayouts.place(moved, 2400f, 1080f, false)
        near(p.cx, 300f, 0.5f); near(p.cy, 200f, 0.5f)
        assertFalse(moved.fromRight)
        val right = TouchLayouts.moveTo(c, 2000f, 900f, 2400f, 1080f, false)
        assertTrue(right.fromRight)
        near(TouchLayouts.place(right, 2400f, 1080f, false).cx, 2000f, 0.5f)
    }

    @Test fun grownControlsStayOnScreen() {
        val w = 1920f; val h = 1080f; val u = TouchLayouts.unit(w, h, false)
        for (size in listOf(100, 150, 200)) for (c in TouchLayouts.LANDSCAPE) {
            val p = TouchLayouts.place(c.copy(size = size), w, h, false)
            assertTrue("${c.kind} at $size% right", p.cx + p.w / 2 + u * size / 100f <= w + 0.01f)
            assertTrue("${c.kind} at $size% left", p.cx - p.w / 2 - u * size / 100f >= -0.01f)
            assertTrue("${c.kind} at $size% bottom", p.cy + p.h / 2 + u * size / 100f <= h + 0.01f)
            assertTrue("${c.kind} at $size% top", p.cy - p.h / 2 - u * size / 100f >= -0.01f)
        }
        // The editor's ring and handles stay whole too, at any size, a control dragged to a corner included.
        for (size in listOf(50, 100, 200)) {
            val c = TouchLayouts.moveTo(TouchLayouts.LANDSCAPE.first { it.kind == TouchKind.A }.copy(size = size), w, h, w, h, false)
            val p = TouchLayouts.place(c, w, h, false)
            assertTrue("marks right at $size%", p.cx + p.w / 2 + TouchLayouts.MARK * u <= w + 0.01f)
            assertTrue("marks bottom at $size%", p.cy + p.h / 2 + TouchLayouts.MARK * u <= h + 0.01f)
        }
        // At 100% nothing moves from the layout.
        near(TouchLayouts.place(TouchLayouts.LANDSCAPE.first { it.kind == TouchKind.A }, w, h, false).cx, w - (832f - 774f) * u, 0.5f)
    }

    @Test fun settingsKeepTheirRowsAndLayouts() {
        val lay = TouchLayouts.LANDSCAPE.map { if (it.kind == TouchKind.Z) it.copy(size = 120, opacity = 40) else it } +
            TouchLayouts.newControl(TouchKind.Macro, 2400f, 1080f, false, "Fast text")
        val t = TouchSettings(show = TouchShow.Always, opacity = 80, haptics = false, hideAfter = 10, stick = TouchStick.LeftHalf,
            sensitivity = 120, deadZone = 4, fullAt = 90, slide = false, landscape = lay)
        val back = TouchSettings.fromJson(JSONObject(t.toJson().toString()))
        assertEquals(t, back)
        assertEquals(TouchLayouts.PORTRAIT, back.layout(true))
    }

    @Test fun stickDeadZoneFullSpeedAndGate() {
        val s = TouchSettings(deadZone = 8, fullAt = 85, sensitivity = 100)
        assertEquals(0f to 0f, TouchMath.stick(5f, 0f, 100f, s))
        val (x, y) = TouchMath.stick(85f, 0f, 100f, s); near(x, 1f); near(y, 0f)
        val (x2, _) = TouchMath.stick(200f, 0f, 100f, s); near(x2, 1f)
        // Full tilt on a diagonal reaches the N64's 70, 70 of 80.
        val (dx, dy) = TouchMath.stick(100f, -100f, 100f, s); near(dx, 70f / 80f, 0.02f); near(dy, -70f / 80f, 0.02f)
        // Sensitivity 200%: half the travel is full tilt.
        val (hx, _) = TouchMath.stick(45f, 0f, 100f, s.copy(sensitivity = 200)); near(hx, 1f)
    }

    @Test fun dpadEightWays() {
        assertEquals(setOf(N64Button.DUp), TouchMath.dpad(0f, -50f, 50f))
        assertEquals(setOf(N64Button.DRight, N64Button.DDown), TouchMath.dpad(40f, 40f, 50f))
        assertEquals(emptySet<N64Button>(), TouchMath.dpad(2f, 2f, 50f))
    }

    private class Events : TouchInput.Listener {
        val log = ArrayList<String>()
        var presses = 0
        override fun onAction(c: TouchControl, down: Boolean) { log += "${c.kind}${if (down) " down" else " up"}" }
        override fun onPress() { presses++ }
    }

    private fun input(s: TouchSettings = TouchSettings(), list: List<TouchControl> = TouchLayouts.LANDSCAPE): Pair<TouchInput, Events> {
        val e = Events()
        return TouchInput(e).also { it.setup(list, 832f, 374f, false, s) } to e
    }

    private fun bit(b: N64Button) = 1 shl b.retroBit

    @Test fun fullTurnThenBPreservesTheEightSidedGate() {
        val stick = placedOf(TouchKind.Stick, 832f, 374f)
        val b = placedOf(TouchKind.B, 832f, 374f)
        val radius = (stick.r - 30f) * 0.85f
        for (mode in TouchStick.entries) for (direction in listOf(-1, 1)) {
            val (t, _) = input(TouchSettings(stick = mode))
            t.down(0, stick.cx, stick.cy)
            assertEquals(0f to 0f, t.stick())
            for (step in 0..64) {
                val angle = direction * step * Math.PI / 32
                val x = kotlin.math.cos(angle).toFloat()
                val y = kotlin.math.sin(angle).toFloat()
                t.move(0, stick.cx + radius * x, stick.cy + radius * y)
                val (sx, sy) = requireNotNull(t.stick())
                // In units of 80, the edge joins (80, 0) and (70, 70).
                val edge = maxOf(abs(sx), abs(sy)) + minOf(abs(sx), abs(sy)) / 7f
                assertEquals("$mode step $step", 1f, edge, 0.0001f)
                assertEquals(0f, sx * y - sy * x, 0.0001f)
                assertTrue(sx * x + sy * y > 0f)
                assertEquals(0, t.buttonBits())
            }
            t.down(1, b.cx, b.cy)
            assertEquals(bit(N64Button.B), t.buttonBits())
            assertEquals(1f, requireNotNull(t.stick()).first, 0.0001f)
            t.up(0)
            assertNull(t.stick())
            assertEquals(bit(N64Button.B), t.buttonBits())
            t.up(1)
            assertEquals(0, t.buttonBits())
        }
    }

    /** Mockup screen 1: the stick pushed up-right while A is held, two fingers at once. */
    @Test fun stickAndAAtOnce() {
        val (t, e) = input(TouchSettings(stick = TouchStick.Fixed))
        t.down(0, 100f, 262f)
        t.down(1, 774f, 282f)
        t.move(0, 140f, 222f)
        assertEquals(bit(N64Button.A), t.buttonBits())
        val (x, y) = t.stick()!!
        assertTrue(x > 0.5f && y < -0.5f)
        assertEquals(2, e.presses)
        t.up(1)
        assertEquals(0, t.buttonBits())
        assertNotNull(t.stick())
        t.up(0)
        assertNull(t.stick())
    }

    /** The D-pad in the default layouts (touch-dpad mockup 2026-11-30): where it's drawn, and it presses the N64 D-pad. */
    @Test fun defaultDPad() {
        val d = placedOf(TouchKind.DPad, 832f, 374f); near(d.cx, 100f); near(d.cy, 142f); near(d.w, 84f)
        val u = 1080f / 374f
        val pd = placedOf(TouchKind.DPad, 1080f, 2400f, portrait = true); near(pd.cx, 80f * u, 0.5f); near(pd.cy, 438f * u, 0.5f)
        for (stick in TouchStick.entries) {
            val (t, _) = input(TouchSettings(stick = stick))
            t.down(0, 100f, 142f - 30f)   // the D-pad's up arm
            assertEquals("$stick", bit(N64Button.DUp), t.buttonBits())
            assertNull("$stick", t.stick())
            t.up(0)
        }
    }

    @Test fun recentreMakesTheTouchTheCentre() {
        val (t, _) = input(TouchSettings(stick = TouchStick.Recentre))
        t.down(0, 130f, 262f)   // right of the stick's centre
        assertEquals(0f to 0f, t.stick())
        val (fx, _) = input(TouchSettings(stick = TouchStick.Fixed)).first.also { it.down(0, 130f, 262f) }.stick()!!
        assertTrue(fx > 0f)
    }

    @Test fun anywhereOnTheLeftHalf() {
        val (t, _) = input(TouchSettings(stick = TouchStick.LeftHalf))
        t.down(0, 300f, 150f)  // no control there
        t.move(0, 300f, 100f)
        assertTrue(t.stick()!!.second < -0.5f)
        assertEquals(300f to 150f, t.drawState().bases.values.single())
        val (r, _) = input(TouchSettings(stick = TouchStick.LeftHalf))
        r.down(0, 600f, 150f)  // right half: nothing
        assertNull(r.stick())
    }

    @Test fun slideBetweenButtons() {
        val (t, _) = input(TouchSettings(slide = true))
        t.down(0, 712f, 232f)          // B
        assertEquals(bit(N64Button.B), t.buttonBits())
        t.move(0, 774f, 282f)          // onto A
        assertEquals(bit(N64Button.A), t.buttonBits())
        val (off, _) = input(TouchSettings(slide = false))
        off.down(0, 712f, 232f); off.move(0, 774f, 282f)
        assertEquals(bit(N64Button.B), off.buttonBits())
    }

    /** Beside a button counts for the nearest one; the menu and the like take no more than before. */
    @Test fun besideAButtonCountsForTheNearest() {
        val (t, e) = input()
        fun at(x: Float, y: Float): Int { t.down(0, x, y); return t.buttonBits().also { t.up(0) } }
        assertEquals(bit(N64Button.A), at(774f, 335f))   // 21 under A
        assertEquals(bit(N64Button.B), at(668f, 222f))   // 18 left of B
        assertEquals(bit(N64Button.R), at(762f, 60f))
        assertEquals(0, at(600f, 200f))
        assertEquals(0, at(774f, 345f))                  // 31 under A
        e.log.clear()
        assertEquals(0, at(145f, 72f)); assertEquals(emptyList<String>(), e.log)   // 15 beside the menu: nothing
        at(136f, 72f); assertEquals(listOf("Menu down", "Menu up"), e.log)
        // The stick too, tilted at once when its place is fixed.
        val (f, _) = input(TouchSettings(stick = TouchStick.Fixed))
        f.down(0, 195f, 262f); near(f.stick()!!.first, 1f)
        // Anywhere on the left half: beside a control there is the stick's.
        val (l, _) = input(TouchSettings(stick = TouchStick.LeftHalf))
        l.down(0, 160f, 142f); assertEquals(0, l.buttonBits()); assertNotNull(l.stick())
        l.down(1, 774f, 335f); assertEquals(bit(N64Button.A), l.buttonBits())
    }

    /** A thumb in the gap between two buttons holds both; on either one, only that one; never Start. */
    @Test fun oneThumbOnTwoButtons() {
        val both = bit(N64Button.A) or bit(N64Button.B)
        val (t, e) = input()
        t.down(0, 740f, 255f)
        assertEquals(both, t.buttonBits())
        assertEquals(2, t.drawState().pressed.size); assertEquals(1, e.presses)
        t.move(0, 712f, 232f); assertEquals(bit(N64Button.B), t.buttonBits()); assertEquals(1, e.presses)
        t.move(0, 740f, 255f); assertEquals(both, t.buttonBits()); assertEquals(2, e.presses)
        t.move(0, 774f, 282f); assertEquals(bit(N64Button.A), t.buttonBits())
        t.up(0); assertEquals(0, t.buttonBits())
        // Just inside A's outline, towards B: A alone.
        t.down(0, 751f, 263f); assertEquals(bit(N64Button.A), t.buttonBits()); t.up(0)
        // Two C buttons beside each other; not in the middle of the four, and never two opposite ones.
        t.down(0, 767f, 119f); assertEquals(bit(N64Button.CUp) or bit(N64Button.CRight), t.buttonBits()); t.up(0)
        t.down(0, 753f, 134f); assertEquals(bit(N64Button.CRight), t.buttonBits()); t.up(0)
        // Between L and Start: the nearer one.
        t.down(0, 50f, 51f); assertEquals(bit(N64Button.L), t.buttonBits()); t.up(0)
        // Slide off: the two it came down on stay.
        val (off, _) = input(TouchSettings(slide = false))
        off.down(0, 740f, 255f); off.move(0, 712f, 232f); assertEquals(both, off.buttonBits())
    }

    /** Where Android's Back swipe is kept off: the controls by the sides, out to the side, and gaps left for the swipe. */
    @Test fun backSwipeLeavesTheControls() {
        val list = TouchLayouts.LANDSCAPE
        fun off(rects: List<FloatArray>, x: Float, y: Float) = rects.any { x >= it[0] && x < it[2] && y >= it[1] && y < it[3] }
        val r = TouchLayouts.backSwipeRects(list, 832f, 374f, false, TouchStick.Recentre)
        assertTrue(off(r, 0f, 262f)); assertTrue(off(r, 831f, 282f)); assertTrue(off(r, 831f, 134f)); assertTrue(off(r, 0f, 29f))
        assertFalse(off(r, 0f, 360f)); assertFalse(off(r, 831f, 200f)); assertFalse(off(r, 416f, 187f))
        val l = TouchLayouts.backSwipeRects(list, 832f, 374f, false, TouchStick.LeftHalf)
        assertTrue(off(l, 0f, 360f)); assertFalse(off(l, 831f, 200f)); assertTrue(off(l, 831f, 282f))
        assertTrue(TouchLayouts.backSwipeRects(list.map { it.copy(hidden = true) }, 832f, 374f, false, TouchStick.LeftHalf).isEmpty())
    }

    @Test fun cButtonsByTheNearestOne() {
        val (t, _) = input()
        t.down(0, 752f, 104f)
        assertEquals(bit(N64Button.CUp), t.buttonBits())
        t.move(0, 782f, 134f)
        assertEquals(bit(N64Button.CRight), t.buttonBits())
    }

    @Test fun aLidCancellationCannotSaveOrLoadAState() {
        for (kind in listOf(TouchKind.SaveState, TouchKind.LoadState)) {
            val (t, e) = input(list = listOf(TouchLayouts.newControl(kind, 832f, 374f, false)))
            t.down(1, 416f, 187f)
            assertTrue(e.log.isEmpty())
            t.cancel()
            t.up(1)
            assertTrue(e.log.isEmpty())
            t.down(2, 416f, 187f)
            t.up(2)
            assertEquals(listOf("$kind up"), e.log)
        }
    }

    @Test fun menuAndAddedControlsAreActions() {
        val list = TouchLayouts.LANDSCAPE + TouchLayouts.newControl(TouchKind.FastForward, 832f, 374f, false)
        val (t, e) = input(list = list)
        t.down(0, 112f, 72f); t.up(0)
        t.down(1, 416f, 187f); t.cancel()
        assertEquals(listOf("Menu down", "Menu up", "FastForward down", "FastForward up"), e.log)
        assertEquals(0, t.buttonBits())
    }

    /** Settings audit 2026-12-10, T3: a press taken away is a cancel, never a release (the menu would open on it). */
    @Test fun cancelIsNotARelease() {
        val log = ArrayList<String>()
        val t = TouchInput(object : TouchInput.Listener {
            override fun onAction(c: TouchControl, down: Boolean) { log += "${c.kind}${if (down) " down" else " up"}" }
            override fun onCancelled(c: TouchControl) { log += "${c.kind} cancelled" }
            override fun onPress() {}
        })
        t.setup(TouchLayouts.LANDSCAPE, 832f, 374f, false, TouchSettings())
        t.down(0, 112f, 72f); t.cancel()
        assertEquals(listOf("Menu down", "Menu cancelled"), log)
    }

    /** Report 1678: a release that cancels again (the layer hidden, the pause menu) must not break the loop. */
    @Test fun cancelFromAReleaseCallback() {
        val list = TouchLayouts.LANDSCAPE + TouchLayouts.newControl(TouchKind.FastForward, 832f, 374f, false)
        lateinit var t: TouchInput
        val log = ArrayList<String>()
        var again = false
        t = TouchInput(object : TouchInput.Listener {
            override fun onAction(c: TouchControl, down: Boolean) {
                log += "${c.kind}${if (down) " down" else " up"}"
                if (!down && !again) { again = true; t.down(9, 112f, 72f); t.cancel() }
            }
            override fun onPress() {}
        })
        t.setup(list, 832f, 374f, false, TouchSettings())
        t.down(0, 112f, 72f)
        t.down(1, 416f, 187f)
        log.clear()
        t.cancel()
        assertEquals(listOf("Menu up", "Menu down", "Menu up", "FastForward up"), log)
        assertFalse(t.holding)
    }

    @Test fun hiddenControlsTakeNothing() {
        val list = TouchLayouts.LANDSCAPE.map { if (it.kind == TouchKind.A) it.copy(hidden = true) else it }
        val (t, _) = input(list = list)
        t.down(0, 774f, 282f)
        assertEquals(0, t.buttonBits())
        assertTrue(t.holdsNothing(0))
    }

    @Test fun touchButtonsWorkWithTapToHold() {
        val p = PlayerInput(com.joeysretro.joey64.controls.ControlsSet.defaults().players[0].copy(latch = setOf(N64Button.Z)))
        p.touchBits = bit(N64Button.Z)
        assertEquals(bit(N64Button.Z), p.buttons())
        p.touchBits = 0
        assertEquals(bit(N64Button.Z), p.buttons()) // held by the tap
        p.touchStick = 0.5f to 0f
        assertEquals(0.5f to 0f, p.stick())
        p.release()
        assertNull(p.touchStick)
    }

    @Test fun gameFileGoesWhenItMatchesAllGames() {
        val store = TouchStore(File(tmp.root, "touch"))
        store.saveGame("Mario", TouchSettings(opacity = 80))
        assertEquals(listOf("Mario"), store.gamesWithOwn())
        assertEquals(1, store.changeCount("Mario"))
        store.saveGame("Mario", store.all())
        assertTrue(store.gamesWithOwn().isEmpty())
        assertEquals(TouchSettings(), store.forGame("Mario"))
    }

    @Test fun gameSettingsCountsAndResetsTouch() {
        TouchStore(File(File(tmp.root, "controls"), "touch")).saveGame("Mario", TouchSettings(stick = TouchStick.Fixed))
        val m = GameSettingsModel(tmp.root, com.joeysretro.joey64.TestWords)
        val ch = m.summary("Mario").changes
        assertEquals(listOf("Touch controls · Stick"), ch.map { it.name })
        m.reset("Mario")
        assertTrue(m.summary("Mario").changes.isEmpty())
    }

    /** Code audit 4, D-M3: Macro buttons follow a rename and go with a delete, in every file that reads those macros. */
    @Test fun macroButtonsFollowRenamesAndDeletes() {
        val store = TouchStore(tmp.newFolder("touch"))
        fun mac(name: String) = TouchControl(TouchKind.Macro, 10f, 10f, 40f, 20f, macro = name)
        val a = TouchControl(TouchKind.A, 300f, 100f, 40f, 40f)
        store.saveAll(TouchSettings(landscape = listOf(a, mac("Jump"), mac("Spin"))))
        // A game with its own macros that still has "Jump" keeps its button.
        store.saveGame("Mario", TouchSettings(landscape = listOf(mac("Jump"))))
        store.macrosChanged(listOf("Jump", "Spin"), listOf("Hop", "Spin"), macrosFor = { s -> if (s == null) listOf("Hop", "Spin") else listOf("Jump") })
        assertEquals(listOf(null, "Hop", "Spin"), store.all().landscape!!.map { it.macro })
        assertEquals(listOf("Jump"), store.game("Mario")!!.landscape!!.map { it.macro })
        store.macrosChanged(listOf("Hop", "Spin"), listOf("Hop"), macrosFor = { s -> if (s == null) listOf("Hop") else listOf("Jump") })
        assertEquals(listOf(null, "Hop"), store.all().landscape!!.map { it.macro })
        // The default layout (no file of its own) is left alone.
        assertNull(TouchSettings().withMacros(mapOf("Hop" to "X"), setOf("Spin"), emptySet()).landscape)
    }

    // ---- Buttons for the hotkeys' actions (touch-actions mockup 2026-12-26) ----

    private fun action(a: HotkeyAction) = TouchLayouts.newControl(TouchKind.Action, 832f, 374f, false, action = a)

    @Test fun aLayoutSavedBeforeActionsLoadsUnchanged() {
        val save = JSONObject("""{"kind":"SaveState","x":300.0,"y":40.0,"w":72.0,"h":28.0,"right":false,"bottom":false,"size":120}""")
        val c = TouchControl.fromJson(save)!!
        assertEquals(TouchShape.Pill, c.shape); assertEquals(TouchShows.Name, c.face)
        assertNull(c.shows); assertNull(c.action)
        // Written back it has nothing new, so an older version reads it too.
        assertEquals(save.keys().asSequence().toSet(), c.toJson().keys().asSequence().toSet())
        for (l in TouchLayouts.LANDSCAPE + TouchLayouts.PORTRAIT) assertEquals(l, TouchControl.fromJson(JSONObject(l.toJson().toString())))
    }

    @Test fun anActionButtonIsKeptAndAnUnknownOneIsLeftOut() {
        val c = action(HotkeyAction.SlowMotion)
        assertEquals(TouchShape.Circle, c.shape); assertEquals(TouchShows.Icon, c.face)
        assertEquals(c, TouchControl.fromJson(JSONObject(c.toJson().toString())))
        val named = c.showing(TouchShows.Name, "Slow motion")
        assertEquals(TouchShape.Pill, named.shape); assertTrue(named.w > c.w)
        assertEquals(c.x to c.y, named.x to named.y)
        assertEquals(c.copy(shows = TouchShows.Icon), named.showing(TouchShows.Icon, "Slow motion"))
        assertNull(TouchControl.fromJson(c.toJson().put("action", "SomethingNewer")))
        assertFalse(c.sameAs(action(HotkeyAction.Mute))); assertTrue(c.sameAs(named))
    }

    @Test fun everyActionIsInOneGroupAndTheFirstListsAreNot() {
        val listed = TouchActions.groups.flatMap { it.second }
        assertEquals(listed.size, listed.toSet().size)
        val first = setOf(HotkeyAction.Save, HotkeyAction.Load, HotkeyAction.Screenshot, HotkeyAction.FastForward, HotkeyAction.FastForwardHold, HotkeyAction.PauseMenu)
        assertEquals(HotkeyAction.entries.toSet(), listed.toSet() + first)
        assertTrue(listed.none { it in first })
    }

    @Test fun aTapActsOnReleaseAndHeldOnesFollowTheFinger() {
        fun run(a: HotkeyAction, also: HotkeyAction? = null, body: (TouchInput, Placed) -> Unit): List<String> {
            val log = ArrayList<String>()
            val c = action(a)
            val t = TouchInput(object : TouchInput.Listener {
                override fun onAction(c: TouchControl, down: Boolean) { log += if (down) "down" else "up" }
                override fun onCancelled(c: TouchControl) { log += "cancelled" }
                override fun follows(a: HotkeyAction?) = a == also || TouchActions.edges(a)
                override fun onPress() {}
            })
            t.setup(listOf(c), 832f, 374f, false, TouchSettings())
            body(t, TouchLayouts.place(c, 832f, 374f, false))
            return log
        }
        val tap = { t: TouchInput, p: Placed -> t.down(0, p.cx, p.cy); t.up(0) }
        val lost = { t: TouchInput, p: Placed -> t.down(0, p.cx, p.cy); t.cancel() }
        assertEquals(listOf("up"), run(HotkeyAction.Mute, null, tap)); assertEquals(emptyList<String>(), run(HotkeyAction.Mute, null, lost))
        for (a in listOf(HotkeyAction.Rewind, HotkeyAction.GameShark, HotkeyAction.VolumeUp, HotkeyAction.Reset, HotkeyAction.Quit)) {
            assertEquals(listOf("down", "up"), run(a, null, tap)); assertEquals(listOf("down", "cancelled"), run(a, null, lost))
        }
        // Two fingers on one button are one press, from the first down to the last up.
        val two = { t: TouchInput, p: Placed -> t.down(0, p.cx, p.cy); t.down(1, p.cx, p.cy); t.up(1); t.down(2, p.cx, p.cy); t.up(0); t.up(2) }
        assertEquals(listOf("up"), run(HotkeyAction.Mute, null, two))
        for (a in listOf(HotkeyAction.Rewind, HotkeyAction.VolumeUp, HotkeyAction.Reset)) assertEquals(listOf("down", "up"), run(a, null, two))
        assertEquals(listOf("down", "cancelled"), run(HotkeyAction.Reset) { t, p -> t.down(0, p.cx, p.cy); t.down(1, p.cx, p.cy); t.cancel() })
        // Reset and Quit end when the last finger slides off, and stay so; the rest keep the finger.
        val slid = { t: TouchInput, p: Placed -> t.down(0, p.cx, p.cy); t.move(0, p.cx + p.w * 0.55f, p.cy); t.move(0, p.cx + p.w * 2, p.cy); t.move(0, p.cx, p.cy); t.up(0) }
        assertEquals(listOf("down", "cancelled"), run(HotkeyAction.Quit, null, slid)); assertEquals(listOf("down", "up"), run(HotkeyAction.Rewind, null, slid))
        assertEquals(listOf("down"), run(HotkeyAction.Quit) { t, p -> t.down(0, p.cx, p.cy); t.move(0, p.cx + p.w * 0.55f, p.cy) })
        assertEquals(listOf("down", "up"), run(HotkeyAction.Quit) { t, p -> t.down(0, p.cx, p.cy); t.down(1, p.cx, p.cy); t.move(0, p.cx + p.w * 2, p.cy); t.up(0); t.up(1) })
        // Slow motion set to Hold runs while the finger is on it; set to Toggle, a tap switches it.
        val slow = HotkeyAction.SlowMotion
        assertEquals(listOf("up"), run(slow, null, tap)); assertEquals(listOf("down", "up"), run(slow, slow, tap)); assertEquals(listOf("down", "cancelled"), run(slow, slow, lost))
        // An action belongs to an Action button only.
        assertNull(TouchControl.fromJson(action(HotkeyAction.Quit).toJson().put("kind", "SaveState"))!!.action)
        assertTrue(TouchActions.held(HotkeyAction.Reset) && TouchActions.held(HotkeyAction.Quit) && !TouchActions.held(HotkeyAction.Mute))
        assertTrue(TouchActions.edges(HotkeyAction.Rewind) && !TouchActions.edges(HotkeyAction.Reset))
    }
}
