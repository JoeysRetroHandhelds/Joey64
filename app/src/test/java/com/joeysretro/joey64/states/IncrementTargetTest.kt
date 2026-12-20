package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class IncrementTargetTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun failureIsNotEmptyAndRetrySeesExistingSave() {
        assertNull(IncrementTarget.fromNames("Game", null))
        val space = DirSpace(temp.root)
        assertEquals(1, IncrementTarget.choose(space, "Game"))
        val dir = temp.newFile(DataKind.States.dir)
        assertNull(IncrementTarget.choose(space, "Game"))
        check(dir.delete() && dir.mkdir())
        val file = dir.resolve("Game.state")
        file.writeText("keep")
        assertEquals(2, IncrementTarget.choose(space, "Game"))
        assertEquals("keep", file.readText())
    }

    @Test fun importedLimitAndRecoveryCopiesRemainUntouched() {
        val dir = temp.newFolder(DataKind.States.dir)
        val space = DirSpace(temp.root)
        for (suffix in listOf(".old", ".png.old", ".png", "")) {
            val file = dir.resolve("Game.state999998$suffix")
            file.writeText("prior$suffix")
            assertNull(IncrementTarget.choose(space, "Game"))
            assertEquals("prior$suffix", file.readText())
            check(file.delete())
        }
    }

    @Test fun unsortedCaseVariantsAndAutoFiles() {
        assertEquals(9, IncrementTarget.fromNames("Game", listOf("GAME.state7.old", "Game.state3",
            "Game.state.auto10", "Other.state999998")))
        assertEquals(1, IncrementTarget.fromNames("Game", listOf("Game.state.auto", "Other.state")))
    }

    @Test fun duplicateSlotNamesAreAmbiguousButDistinctFilesAreSafe() {
        val saves = listOf("Game.state", "Game.state.png", "Game.state.old", "Game.state.png.old",
            "Other.state", "Other.state")
        assertEquals(2, IncrementTarget.fromNames("Game", saves))
        for (name in saves.take(4)) {
            assertNull(IncrementTarget.fromNames("Game", saves + name))
            assertNull(IncrementTarget.fromNames("Game", saves + name.uppercase()))
        }
    }
}
