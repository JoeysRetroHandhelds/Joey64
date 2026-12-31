package com.joeysretro.joey64.touch

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchLookTest {
    @Test fun nothingChangesForThoseWhoSetNothing() {
        assertEquals(TouchColours.N64, TouchSettings().colours)
        assertEquals(TouchLook(0x4678F0, .95f, .28f, 0xF2F4FA, 22f), TouchLook.of(TouchKind.A, TouchColours.N64, null))
        assertEquals(TouchLook(0xF9D036, .95f, .20f, 0xF9D036, 12f), TouchLook.of(TouchKind.C, TouchColours.N64, null))
        assertEquals(TouchLook(0xF0F3FA, .42f, .10f, 0xF2F4FA, 14f, .5f), TouchLook.of(TouchKind.L, TouchColours.N64, null))
        assertFalse(TouchSettings().layout(false).any { "colour" in it.toJson().toString() })
    }

    @Test fun setsColourTheButtons() {
        assertEquals(TouchColour.Red.rgb, TouchLook.of(TouchKind.A, TouchColours.SuperFamicom, null).rgb)
        // Those the set leaves alone stay exactly as they were.
        for (k in listOf(TouchKind.L, TouchKind.Z, TouchKind.Stick, TouchKind.Macro))
            assertEquals(TouchLook.of(k, TouchColours.N64, null), TouchLook.of(k, TouchColours.SuperFamicom, null))
        for (k in TouchKind.entries) assertEquals(TouchColour.Grey.rgb, TouchLook.of(k, TouchColours.Grey, null).rgb)
    }

    @Test fun highContrastIsSolidForEveryButton() {
        for (k in TouchKind.entries) for (own in listOf(null) + TouchColour.entries) {
            val l = TouchLook.of(k, TouchColours.HighContrast, own)
            assertTrue("$k $own", l.solid && l.fillA == 1f)
            assertTrue("$k $own ${TouchLook.contrast(l.rgb, l.textRgb)}", TouchLook.contrast(l.rgb, l.textRgb) >= 3.5)
        }
    }

    @Test fun aButtonsOwnColourGoesOverTheSet() {
        for (set in TouchColours.entries) assertEquals(TouchColour.Pink.rgb, TouchLook.of(TouchKind.B, set, TouchColour.Pink).rgb)
    }

    @Test fun keptInTheFile() {
        val list = TouchLayouts.LANDSCAPE.map { if (it.kind == TouchKind.B) it.copy(colour = TouchColour.Teal) else it }
        val t = TouchSettings(colours = TouchColours.Grey, landscape = list)
        assertEquals(t, TouchSettings.fromJson(JSONObject(t.toJson().toString())))
        // A colour from a later version is left out, the button stays.
        val later = JSONObject(t.toJson().toString().replace("Teal", "Plaid").replace("\"colours\":\"Grey\"", "\"colours\":\"Plaid\""))
        assertEquals(TouchColours.N64, TouchSettings.fromJson(later).colours)
        assertEquals(null, TouchSettings.fromJson(later).landscape!!.first { it.kind == TouchKind.B }.colour)
    }

    @Test fun aRowOfItsOwn() {
        val game = TouchSettings(colours = TouchColours.HighContrast)
        assertEquals(setOf(TouchSettings.ROW_COLOURS), game.changedFrom(TouchSettings()))
        assertEquals(TouchSettings(), game.rowFrom(TouchSettings.ROW_COLOURS, TouchSettings()))
    }
}
