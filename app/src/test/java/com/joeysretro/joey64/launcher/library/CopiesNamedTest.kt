package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.data.GameFile
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same ROM under two names has two saves: a state of one is loaded with that one's file. */
class CopiesNamedTest {
    private val b = GameFile("b", "t", "Game B.z64")
    private val a = GameFile("a", "t", "Game A.zip")

    @Test fun onlyTheCopyTheStateIsOf() {
        assertEquals(listOf(a), copiesNamed(listOf(b, a), "Game A"))
        assertEquals(listOf(b), copiesNamed(listOf(b, a), "Game B"))
    }

    @Test fun noOtherCopyStandsInForOneThatIsGone() = assertEquals(emptyList<GameFile>(), copiesNamed(listOf(b), "Game A"))

    @Test fun anyCopyWithoutAName() = assertEquals(listOf(b, a), copiesNamed(listOf(b, a), null))
}
