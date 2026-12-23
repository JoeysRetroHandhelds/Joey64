package com.joeysretro.joey64.video

import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PngCopyTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun incompleteOrStaleProviderLengthNeverPublishes() {
        val target = tmp.newFile("image.png").apply { writeText("old") }
        for (length in listOf(0, 4, 6)) {
            assertFalse(resumePng(target, 5, {}) { ByteArray(length).inputStream() })
            assertEquals("old", target.readText())
        }
        assertFalse(resumePng(target, 5, {}) { null })
        assertFalse(resumePng(target, 5, {}) { throw IOException() })
        assertEquals("old", target.readText())
        assertEquals(1, tmp.root.listFiles()!!.size)
        assertTrue(resumePng(target, 5, {}) { "whole".byteInputStream() })
        assertEquals("whole", target.readText())
        assertTrue(resumePng(target, 5, { error("already complete") }) { error("must resume") })
    }

    @Test fun unknownSizeDoesNotSkipAnEmptyFileOrAcceptEmptyInput() {
        val target = tmp.newFile("image.png")
        assertFalse(resumePng(target, 0, {}) { byteArrayOf().inputStream() })
        assertTrue(resumePng(target, 0, {}) { "first".byteInputStream() })
        assertTrue(resumePng(target, -1, {}) { "second".byteInputStream() })
        assertEquals("second", target.readText())
        assertEquals(1, tmp.root.listFiles()!!.size)
    }

    @Test fun cancellationIsNotAReadFailure() {
        val target = tmp.newFile("image.png")
        assertThrows(IllegalStateException::class.java) {
            resumePng(target, 10, { error("pack removed") }) { error("must not open") }
        }
        assertEquals(1, tmp.root.listFiles()!!.size)
    }
}
