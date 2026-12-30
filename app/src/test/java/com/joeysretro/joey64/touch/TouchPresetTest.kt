package com.joeysretro.joey64.touch

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TouchPresetTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun oldFilesAndCustomRoundTrip() {
        val controls = TouchLayouts.PORTRAIT.map { it.copy(size = 89) }
        val old = JSONObject().put("portrait", TouchLayouts.toJson(controls))
        val t = TouchSettings.fromJson(old)
        assertEquals(TouchPreset.Custom, t.preset(true))
        assertEquals(TouchPreset.Automatic, t.preset(false))
        for (p in TouchPreset.entries) {
            val selected = TouchSettings.fromJson(t.withPreset(true, p).toJson())
            assertEquals(p, selected.preset(true))
            assertEquals(controls, selected.withPreset(true, TouchPreset.Custom).resolved(true, 1080f, 1440f))
            assertEquals(TouchPreset.Automatic, selected.preset(false))
        }
        assertEquals(t, TouchSettings.fromJson(old.put("portraitPreset", "Future")))
        assertEquals(TouchPreset.Automatic, TouchSettings.fromJson(JSONObject().put("portraitPreset","Custom")).preset(true))
    }

    @Test fun inheritsOtherOrientationAndPreservesInactiveEdits() {
        val dir = tmp.newFolder()
        val store = TouchStore(dir)
        val base = TouchSettings().withPreset(false, TouchPreset.Large)
        store.saveAll(base)
        val original = TouchLayouts.PORTRAIT.map { it.copy(size = 80) }
        store.saveGame("Demo", base.withLayout(true, original).withPreset(true, TouchPreset.Automatic))
        store.saveAll(base.withPreset(false, TouchPreset.Compact))
        val restored = TouchStore(dir).forGame("Demo")
        assertEquals(TouchPreset.Compact, restored.preset(false))
        assertEquals(original, restored.withPreset(true, TouchPreset.Custom).resolved(true, 1080f, 1600f))
        store.saveGame("Demo", restored.rowFrom(TouchSettings.ROW_PORTRAIT, store.all()))
        assertNull(store.game("Demo"))
    }

    @Test fun useGlobalOnThePresetTakesGlobalsOwnLayout() {
        val store = TouchStore(tmp.newFolder())
        fun sized(n: Int) = TouchLayouts.LANDSCAPE.map { it.copy(size = n) }
        store.saveAll(TouchSettings().withLayout(false, sized(80)))
        store.saveGame("Demo", store.all().withLayout(false, sized(120)).withPreset(false, TouchPreset.Classic).copy(opacity = 40))
        val row = TouchSettings.ROW_LANDSCAPE
        store.save("Demo", store.forGame("Demo").rowFrom(row, store.all()), setOf(row))
        assertEquals(TouchPreset.Custom, store.forGame("Demo").preset(false))
        assertEquals(sized(80), store.forGame("Demo").resolved(false, 1920f, 1080f))
        assertEquals(setOf(TouchSettings.ROW_OPACITY), store.ownRows("Demo"))
        // And follows Global from then on.
        store.saveAll(store.all().withPreset(false, TouchPreset.Large))
        assertEquals(TouchPreset.Large, store.forGame("Demo").preset(false))
    }

    @Test fun sizeOrderAndBounds() {
        for (vertical in listOf(false, true)) for (long in 1081..2400) {
            val w = if (vertical) 1080f else long.toFloat()
            val h = if (vertical) long.toFloat() else 1080f
            fun controls(p: TouchPreset) = TouchSettings().withPreset(vertical, p).resolved(vertical, w, h)
            val auto = controls(TouchPreset.Automatic)
            val classic = controls(TouchPreset.Classic)
            assertEquals(if (vertical) TouchLayouts.PORTRAIT else TouchLayouts.LANDSCAPE, classic)
            assertEquals(TouchLayouts.fit(classic, w, h), auto)
            for (p in listOf(TouchPreset.Large, TouchPreset.Compact)) {
                val group = controls(p)
                assertEquals(auto.map { it.kind }, group.map { it.kind })
                val placed = group.map { TouchLayouts.place(it, w, h, vertical) }
                for ((i, key) in placed.withIndex()) {
                    val base = TouchLayouts.presetBase(vertical, w, h)
                    assertEquals(p == TouchPreset.Large, key.w > TouchLayouts.place(base[i], w, h, vertical).w)
                    assertTrue(key.cx >= key.w / 2 && key.cx + key.w / 2 <= w)
                    assertTrue(key.cy >= key.h / 2 && key.cy + key.h / 2 <= h)
                    if (vertical) assertTrue("$p at $h covers picture: $key", key.cy - key.h / 2 > w * .75f)
                    for (j in placed.indices) if (j != i)
                        assertTrue("$p at $w x $h key $i intercepts $j", TouchMath.distance(key, placed[j].cx, placed[j].cy) > 0f)
                }
            }
        }
    }
}
