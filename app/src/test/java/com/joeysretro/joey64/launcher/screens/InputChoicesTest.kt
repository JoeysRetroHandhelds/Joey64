package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.TestWords
import android.view.KeyEvent
import android.view.MotionEvent
import com.joeysretro.joey64.controls.*
import com.joeysretro.joey64.launcher.components.Hint
import com.joeysretro.joey64.launcher.components.PanelChoice
import org.junit.Assert.*
import org.junit.Test

class InputChoicesTest {
    @Test fun bothLayoutsExplainTheLimitWithoutOfferingAdd() {
        val limit = PlayerSetup.MAX_INPUTS
        val row = addInputChoice(TestWords, "Z", limit)
        assertFalse(row.enabled)
        assertEquals("Up to $limit on one button", row.detail)
        assertEquals(Int.MAX_VALUE, row.detailMaxLines)
        assertEquals(2, PanelChoice("Other").detailMaxLines)
        for ((i, key) in listOf(-1 to "B", limit to "Left"))
            assertEquals(listOf(Hint(key, "Back")), inputHints(TestWords, limit, i, key))
    }

    @Test fun addAvailableUntilFull() {
        for (n in 0 until PlayerSetup.MAX_INPUTS) {
            val row = addInputChoice(TestWords, "Z", n)
            assertTrue(row.enabled)
            assertEquals(n == 0, row.section != null)
            assertEquals("Another button that presses Z too", row.detail)
            assertEquals(Int.MAX_VALUE, row.detailMaxLines)
            for (i in listOf(-1, n))
                assertEquals(Hint("A", "Add"), inputHints(TestWords, n, i, "B").first())
        }
    }

    @Test fun actualInputsStillOfferChangeAndOnlyExtrasAllowRemoval() {
        for (n in 1..PlayerSetup.MAX_INPUTS) for (i in 0 until n) {
            val hints = inputHints(TestWords, n, i, "B")
            assertEquals(Hint("A", "Change"), hints.first())
            assertEquals(n > 1, Hint("X", "Remove") in hints)
        }
    }
    @Test fun assignmentDetailFollowsFaceAndKeepsCompactName() {
        val a = PadInput.Key(KeyEvent.KEYCODE_BUTTON_A)
        val xbox = mappedInputChoice(TestWords, a, AutoMap.FaceCodes.POSITION, null, false)
        assertEquals("A", xbox.label)
        assertEquals("Bottom face button", xbox.detail)
        assertEquals("Right face button", mappedInputChoice(TestWords, a, AutoMap.FaceCodes.NINTENDO_LABELS, null, false).detail)
        assertNull(mappedInputChoice(TestWords, a, null, null, false).detail)
        assertEquals("A (bottom)", InputNames.of(TestWords, a, AutoMap.FaceCodes.POSITION))
    }

    @Test fun keyAndAxisTriggerExplainOnlyKnownPositions() {
        val axis = PadInput.Axis(MotionEvent.AXIS_RTRIGGER, true)
        val key = PadInput.Key(KeyEvent.KEYCODE_BUTTON_R2)
        for (input in listOf(axis, key)) {
            val row = mappedInputChoice(TestWords, input, null, null, false)
            assertEquals("Right trigger", row.detail)
            assertEquals(Int.MAX_VALUE, row.detailMaxLines)
        }
        assertNull(mappedInputChoice(TestWords, axis, null, mapOf(axis to N64Button.CUp), false).detail)
        assertNull(mappedInputChoice(TestWords, PadInput.Axis(MotionEvent.AXIS_RTRIGGER, false), null, null, false).detail)
    }
    @Test fun mappingDescriptionsFollowThePadAndDontInventPositions() {
        val keys = listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y)
        fun details(face: AutoMap.FaceCodes) = keys.map {
            mappedInputChoice(TestWords, PadInput.Key(it), face, null, false).detail
        }
        assertEquals(listOf("Bottom", "Right", "Left", "Top").map { "$it face button" }, details(AutoMap.FaceCodes.POSITION))
        assertEquals(listOf("Right", "Bottom", "Top", "Left").map { "$it face button" }, details(AutoMap.FaceCodes.NINTENDO_LABELS))
        val named = PadInput.Axis(MotionEvent.AXIS_Z, true)
        assertEquals("C ↑", mappedInputChoice(TestWords, named, null, mapOf(named to N64Button.CUp), false).label)
        val keysWithDescriptions = mapOf(KeyEvent.KEYCODE_BUTTON_THUMBL to "Left stick click",
            KeyEvent.KEYCODE_BUTTON_THUMBR to "Right stick click", KeyEvent.KEYCODE_BUTTON_L2 to "Left trigger")
        for ((code, detail) in keysWithDescriptions)
            assertEquals(detail, mappedInputChoice(TestWords, PadInput.Key(code), null, null, false).detail)
        assertNull(mappedInputChoice(TestWords, PadInput.Key(KeyEvent.KEYCODE_BUTTON_SELECT), null, null, false).detail)
    }
}
