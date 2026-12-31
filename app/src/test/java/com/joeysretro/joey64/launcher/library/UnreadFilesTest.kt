package com.joeysretro.joey64.launcher.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnreadFilesTest {
    private val tree = "content://x/tree/primary%3AROMs"
    private val bad = FoundRom("$tree/document/bad.7z", tree, "bad.7z", 100, 5)
    private fun UnreadFiles.next() = UnreadFiles(save())

    @Test fun aFileIsReadInTwoScansThenLeft() {
        var u = UnreadFiles(emptySet())
        assertFalse(u.settled(bad))
        u.failed(bad); u = u.next()
        assertFalse(u.settled(bad))
        u.failed(bad); u = u.next()
        assertTrue(u.settled(bad))
        assertTrue(u.failedBefore(bad))
    }

    @Test fun aChangedFileStartsOver() {
        val u = UnreadFiles(emptySet())
        u.failed(bad, always = true)
        assertTrue(u.settled(bad))
        val changed = bad.copy(size = 101)
        assertFalse(u.settled(changed))
        u.failed(changed)
        assertFalse(u.next().settled(changed))
        assertFalse(u.settled(bad.copy(modified = 6)))
    }

    @Test fun aFolderThatWasAwayIsTriedAgain() {
        val u = UnreadFiles(emptySet())
        u.failed(bad, always = true)
        u.away("content://x/tree/other")
        assertTrue(u.settled(bad))
        u.away(tree)
        assertFalse(u.next().settled(bad))
    }

    @Test fun readOrGoneIsForgotten() {
        val u = UnreadFiles(emptySet())
        u.failed(bad); u.read(bad)
        assertEquals(emptySet<String>(), u.save())
        u.failed(bad)
        u.keepFound(emptySet(), emptySet())
        assertEquals(1, u.save().size)
        u.keepFound(setOf(bad.uri), setOf(tree))
        assertEquals(1, u.save().size)
        u.keepFound(emptySet(), setOf(tree))
        assertEquals(0, u.save().size)
    }

    @Test fun badSavedTextIsLeftOut() = assertEquals(emptySet<String>(), UnreadFiles(setOf("", "a|b|c|d|e", "1|2")).save())
}
