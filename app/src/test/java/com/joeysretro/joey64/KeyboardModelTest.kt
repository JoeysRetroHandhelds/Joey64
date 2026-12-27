package com.joeysretro.joey64

import com.joeysretro.joey64.launcher.components.KeyboardChoice
import com.joeysretro.joey64.launcher.components.KeyboardModel
import com.joeysretro.joey64.launcher.components.KeyboardModel.Kind
import com.joeysretro.joey64.launcher.components.KeyboardModel.Shift
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.joeysretro.joey64.launcher.components.FieldEdit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Joey64's own keyboard: its keys, the D-pad's way over them, Shift, and which keyboard opens. */
class KeyboardModelTest {
    @Test fun everyRowIsAsWide() {
        for (code in listOf(false, true)) KeyboardModel(code).let { m ->
            repeat(2) { for (r in m.rows) assertEquals(KeyboardModel.COLUMNS, r.sumOf { it.span }); m.toggleSymbols() }
        }
    }

    @Test fun everyKeyIsReachedWithTheDpad() {
        val m = KeyboardModel()
        val seen = HashSet<Pair<Int, Int>>()
        repeat(m.rows.size) { repeat(m.rows[m.row].size) { seen += m.row to m.col; m.move(1, 0, false) }; m.move(0, 1, false) }
        assertEquals(m.rows.sumOf { it.size }, seen.size)
    }

    @Test fun upFromSpaceGoesBackToTheSameLetter() {
        val m = KeyboardModel()
        m.light(3, 6)
        m.move(0, 1, false); assertEquals(Kind.Space, m.lit.kind)
        m.move(0, -1, false); assertEquals('m', m.lit.char)
    }

    @Test fun aHeldPressStopsAtTheEdgeAndAFreshOneGoesRound() {
        val m = KeyboardModel()
        m.light(0, 0)
        m.move(-1, 0, true); m.move(0, -1, true); assertEquals('1', m.lit.char)
        m.move(-1, 0, false); assertEquals(Kind.Delete, m.lit.kind)
        m.move(0, -1, false); assertEquals(Kind.Clear, m.lit.kind)
    }

    @Test fun shiftIsForOneLetterOrStays() {
        val m = KeyboardModel()
        m.pressShift(1000); assertEquals('Q', m.type('q')); assertEquals('q', m.type('q'))
        m.pressShift(5000); m.pressShift(5200); assertEquals(Shift.Locked, m.shift)
        assertEquals('Q', m.type('q')); assertEquals('W', m.type('w'))
        m.pressShift(9000); assertEquals(Shift.Off, m.shift)
        m.pressShift(10_000); m.pressShift(12_000); assertEquals(Shift.Off, m.shift)
    }

    @Test fun aDigitDoesntUseShiftUp() {
        val m = KeyboardModel()
        m.pressShift(0); assertEquals('6', m.type('6')); assertEquals('M', m.type('m'))
    }

    @Test fun aNameStartsWithACapital() {
        val m = KeyboardModel(capital = true)
        assertEquals("Mario", "mario".map { m.type(it) }.joinToString(""))
        m.emptied(); assertTrue(m.capitals)
        assertFalse(KeyboardModel(capital = true, empty = false).capitals)
        // The first press of Shift turns the name's own capital off: it isn't half of a double press.
        KeyboardModel(capital = true).let { it.pressShift(10); assertEquals(Shift.Off, it.shift) }
    }

    @Test fun codesAreCapitalsWithNewLine() {
        val m = KeyboardModel(code = true)
        m.pressShift(0); assertEquals('A', m.type('a')); assertEquals('B', m.type('b'))
        assertTrue(m.rows[1].last().kind == Kind.NewLine && m.rows[4].last().kind == Kind.Done)
    }

    @Test fun autoOpensOursForAPressOnly() {
        assertTrue(KeyboardChoice.Auto.ours(tapped = false, chinese = false))
        assertFalse(KeyboardChoice.Auto.ours(tapped = true, chinese = false))
        assertFalse(KeyboardChoice.Auto.ours(tapped = false, chinese = true))
        assertTrue(KeyboardChoice.Joey64.ours(tapped = true, chinese = true))
        assertFalse(KeyboardChoice.Android.ours(tapped = false, chinese = false))
    }

    @Test fun typingGoesInAtTheCursor() {
        val f = TextFieldValue("zlda", TextRange(1))
        assertEquals(TextFieldValue("zelda", TextRange(2)), FieldEdit.insert(f, 'e'))
        assertEquals(TextFieldValue("lda", TextRange(0)), FieldEdit.delete(f))
        assertEquals(TextFieldValue("za", TextRange(1)), FieldEdit.delete(TextFieldValue("zlda", TextRange(3, 1))))
        val start = TextFieldValue("zelda", TextRange(0))
        assertEquals(start, FieldEdit.delete(start)); assertEquals(start, FieldEdit.cursor(start, -1))
        assertEquals(TextRange(5), FieldEdit.cursor(TextFieldValue("zelda", TextRange(5)), 1).selection)
    }

    @Test fun aCharacterOfTwoHalvesStaysWhole() {
        val f = TextFieldValue("a\uD83D\uDE00", TextRange(3))
        assertEquals("a", FieldEdit.delete(f).text)
        assertEquals(TextRange(1), FieldEdit.cursor(f, -1).selection)
        assertEquals(TextRange(3), FieldEdit.cursor(f.copy(selection = TextRange(1)), 1).selection)
    }

    private class Typed : com.joeysretro.joey64.launcher.components.KeyboardField {
        var retired = 0
        override fun insert(c: Char) {}
        override fun delete() = false
        override fun cursor(by: Int) {}
        override fun clear() {}
        override fun isEmpty() = true
        override fun done() {}
        override fun android() {}
        override fun close() {}
        override fun retire() { retired++; com.joeysretro.joey64.launcher.components.PadKeyboard.ends(this) }
    }

    /** User name, then a tap on the password with the keyboard still up, and back: the one before stops each time. */
    @Test fun oneFieldTypesAtATime() {
        val pad = com.joeysretro.joey64.launcher.components.PadKeyboard
        val user = Typed(); val password = Typed()
        pad.starts(user); pad.starts(user)
        assertEquals("its own second start", 0, user.retired)
        pad.starts(password)
        assertEquals(1, user.retired); assertEquals(0, password.retired)
        pad.starts(user)
        assertEquals(1, password.retired); assertEquals(1, user.retired)
        pad.ends(password)
        pad.starts(password)
        assertEquals("the one that typed, not the one that had ended", 2, user.retired)
        pad.ends(password)
    }

    /** A button is held per controller, and a press never goes on in the field after the one it was made in. */
    @Test fun aHeldButtonStaysWithItsField() {
        val h = com.joeysretro.joey64.launcher.components.HeldPresses()
        fun down(d: Int, s: Int?) = h.swallows(d, 96, up = false, again = false, session = s)
        fun again(d: Int, s: Int?) = h.swallows(d, 96, up = false, again = true, session = s)
        fun up(d: Int, s: Int?) = h.swallows(d, 96, up = true, again = false, session = s)
        assertFalse(down(1, 7)); h.take(1, 96, 7)
        assertFalse("held in its own field", again(1, 7))
        assertTrue("the field after it", again(1, 8)); assertTrue("closed", again(1, null))
        // Another controller's press on a card over the page is the card's, the first one's release isn't.
        assertFalse(down(2, null)); assertFalse(up(2, null))
        assertTrue(up(1, null)); assertFalse(up(1, null))
        // Two hold it, the keyboard closes, both let go.
        down(1, 9); h.take(1, 96, 9); down(2, 9); h.take(2, 96, 9)
        assertTrue(up(2, null)); assertTrue(up(1, null))
        // A release that never came: the next press starts over.
        h.take(1, 96, 9); assertFalse(down(1, null)); assertFalse(again(1, null)); assertFalse(up(1, null))
        // Volume and typed letters are never taken, so their repeats go on to the field.
        assertFalse(h.swallows(1, 24, up = false, again = true, session = 9))
    }
}
