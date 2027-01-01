package com.joeysretro.joey64

import com.joeysretro.joey64.states.GameStates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameSourceTest {
    @Test fun onlyTheProviderNamesAnOrdinaryGame() {
        val name = GameSource.nameOf("My Game (USA).z64", "primary:folder/wrong.z64") { error("unexpected lookup") }
        assertEquals("My Game (USA).z64", name)
        assertEquals("My Game (USA)", GameStates.saveNameOf(name!!))
    }

    @Test fun missingMetadataKeepsTheExistingSaveName() {
        for (name in listOf(null, "", "   ")) {
            assertEquals("01234", GameSource.nameOf(name, "01234") { error("unexpected lookup") })
            val file = GameSource.nameOf(name, "primary:games/dir/file.z64") { error("unexpected lookup") }
            assertEquals("file.z64", file)
            assertEquals("file", GameStates.saveNameOf(file!!))
        }
        assertNull(GameSource.nameOf(null, null) { null })
    }

    @Test fun failedQueriesStillAllowOpeningTheDocument() {
        val name = GameSource.providerName { throw SecurityException("metadata unavailable") }
        assertEquals("existing.z64", GameSource.nameOf(name, "dir/existing.z64") { null })
        assertEquals("named.ips", GameSource.nameOf("named.ips", "folder/file.ips") { error("database unavailable") })
    }

    @Test fun aPatchKeepsItsLibraryNameEvenWithAnOpaqueId() {
        for (extension in listOf("BPS", "ips", "xdelta")) {
            var reads = 0
            val name = GameSource.nameOf("original.$extension", "42") { ++reads; "assigned.$extension" }
            assertEquals(1, reads)
            assertEquals("assigned", GameStates.saveNameOf(name!!))
        }
    }

    @Test fun aPatchKeepsTheLibraryNameOrFallsBackToItsOwnName() {
        assertEquals("library.ips", GameSource.nameOf("Game", "dir/change.ips") { "library.ips" })
        assertEquals("Game", GameSource.nameOf("Game", "dir/change.ips") { null })
        assertEquals("change.ips", GameSource.nameOf(null, "dir/change.ips") { null })
    }

    @Test fun anEarlierStartCannotNameTheNextOne() {
        val first = GameSource.nameOf("First.z64", "same") { null }
        val second = GameSource.nameOf("Second.z64", "same") { null }
        assertEquals("First.z64", first)
        assertEquals("Second.z64", second)
    }
}
