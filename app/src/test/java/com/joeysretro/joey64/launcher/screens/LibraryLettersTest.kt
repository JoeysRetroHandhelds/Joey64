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

    /** Name sort puts an accented title where its rail letter is (release audit 0.2.13, S5: Éxcitebike sorted after Z). */
    @Test fun nameSortMatchesTheRail() {
        val titles = listOf("Zool", "Éxcitebike 64", "F-Zero X", "excitebike", "Banjo", "1080")
        val games = titles.mapIndexed { i, t -> com.joeysretro.joey64.launcher.data.LibraryGame(i.toLong(), t, i.toString().padStart(32, '0')) }
        val sorted = com.joeysretro.joey64.launcher.library.LibraryArrange.sort(games, com.joeysretro.joey64.launcher.library.SortBy.Name, false)
        assertEquals(listOf("1080", "Banjo", "excitebike", "Éxcitebike 64", "F-Zero X", "Zool"), sorted.map { it.title })
        val letters = sorted.map { LibraryLetters.LETTERS.indexOf(LibraryLetters.of(it.title)) }
        assertEquals(letters.sorted(), letters)
    }

    @Test fun firstIndexFindsTheFirstGame() {
        val titles = listOf("1080", "Banjo", "Blast Corps", "F-Zero X")
        assertEquals(1, LibraryLetters.firstIndex(titles, 'B'))
        assertEquals(0, LibraryLetters.firstIndex(titles, '#'))
        assertEquals(-1, LibraryLetters.firstIndex(titles, 'Q'))
    }
}
