package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Review sheet M29 and M30 (2026-11-11): a long press's key-only actions. */
class RowActionsTest {
    @Test fun aLongPressOffersOnlyTheKeysATouchCantPress() {
        val hints = listOf(Hint("A", "Change"), Hint("Y", "Reset to default"), Hint("Start", "Reset tab"), Hint("L/R", "Tab"), Hint("B", "Back"))
        assertEquals(listOf(Hint("Y", "Reset to default"), Hint("Start", "Reset tab")), RowActions.of(hints))
    }

    @Test fun xComesFirstWhereTheHintsPutIt() {
        val hints = listOf(Hint("A", "Change"), Hint("X", "Clear"), Hint("Y", "Reset to default"), Hint("Start", "Reset page"), Hint("B", "Close"))
        assertEquals(listOf("X", "Y", "Start"), RowActions.of(hints).map { it.key })
    }

    @Test fun searchIsNotARowsAction() {
        assertEquals(emptyList<Hint>(), RowActions.of(listOf(Hint("A", "Play"), Hint("Y", "Search", search = true), Hint("Y", "Edit search", search = true))))
    }

    /** Told by the hint's flag, not its words: a translated Search stays out, and a row action called "Search" stays in. */
    @Test fun searchIsToldByItsFlagNotItsWords() {
        assertEquals(emptyList<Hint>(), RowActions.of(listOf(Hint("Y", "Suchen", search = true))))
        assertEquals(listOf(Hint("Y", "Search")), RowActions.of(listOf(Hint("Y", "Search"))))
    }

    @Test fun shouldersAndTheDpadAreLeftOut() {
        assertEquals(emptyList<Hint>(), RowActions.of(listOf(Hint("L1/R1", "Folder up, down"), Hint("◀▶", "Change"), Hint("D-pad", "Move"))))
    }
}
