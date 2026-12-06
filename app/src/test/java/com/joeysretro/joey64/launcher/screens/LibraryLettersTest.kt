package com.joeysretro.joey64.launcher.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryLettersTest {
    @Test fun lettersOfTitles() {
        assertEquals('S', LibraryLetters.of("Super Mario 64"))
        assertEquals('S', LibraryLetters.of("  super smash"))
        assertEquals('E', LibraryLetters.of("Éxcitebike 64"))
        assertEquals('#', LibraryLetters.of("1080° Snowboarding"))
        assertEquals('#', LibraryLetters.of("[Hack] Star Road"))
        assertEquals('#', LibraryLetters.of(""))
    }

    @Test fun stepSkipsEmptyLetters() {
        val present = setOf('#', 'B', 'F', 'Z')
        assertEquals('F', LibraryLetters.step(present, 'B', 1))
        assertEquals('B', LibraryLetters.step(present, 'F', -1))
        assertEquals('Z', LibraryLetters.step(present, 'Z', 1))    // the end: stays
        assertEquals('#', LibraryLetters.step(present, 'B', -1))
        assertEquals('F', LibraryLetters.step(present, 'C', 1))    // from a dim letter
    }

    @Test fun firstIndexFindsTheFirstGame() {
        val titles = listOf("1080", "Banjo", "Blast Corps", "F-Zero X")
        assertEquals(1, LibraryLetters.firstIndex(titles, 'B'))
        assertEquals(0, LibraryLetters.firstIndex(titles, '#'))
        assertEquals(-1, LibraryLetters.firstIndex(titles, 'Q'))
    }
}
