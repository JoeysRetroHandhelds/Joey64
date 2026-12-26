package com.joeysretro.joey64.video

import java.io.IOException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PickedAssetTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun unreadableOrInterruptedProviderPreservesPlayableCopy() {
        val out = tmp.newFile("overlay.png").apply { writeText("working") }
        assertFalse(copyPickedAsset(out, out.name) { null })
        assertFalse(copyPickedAsset(out, out.name) { throw IOException("denied") })
        assertFalse(copyPickedAsset(out, out.name) {
            object : java.io.InputStream() {
                var left = 70000
                override fun read(): Int = if (left-- > 0) 1 else throw IOException("interrupted")
            }
        })
        assertFalse(copyPickedAsset(out, out.name) {
            object : java.io.ByteArrayInputStream(byteArrayOf(1)) {
                override fun close() { throw IOException("provider close") }
            }
        })
        assertEquals("working", out.readText())
        assertEquals(1, tmp.root.listFiles()!!.size)
    }

    @Test fun silentEofCannotReplaceWorkingOfflineCopy() {
        val out = tmp.newFile("image.png").apply { writeText("working") }
        for (n in listOf(0, 2, 5)) {
            var prepared = false
            assertFalse(copyPickedAsset(out, out.name, { prepared = true }, expected = 4) {
                ByteArray(n).inputStream()
            })
            assertFalse(prepared)
            assertEquals("working", out.readText())
            assertEquals(1, tmp.root.listFiles()!!.size)
        }
    }

    @Test fun unknownSizeStillRequiresContent() {
        val out = tmp.newFile("shader.slang").apply { writeText("working") }
        assertFalse(copyPickedAsset(out, out.name) { ByteArray(0).inputStream() })
        assertEquals("working", out.readText())
        assertTrue(copyPickedAsset(out, out.name) { "valid".byteInputStream() })
    }

    @Test fun aParamsFileMayBeEmptyButNotCutShort() {
        val out = java.io.File(tmp.root, "\$CORE\$.params")
        assertFalse(copyPickedAsset(out, out.name, expected = 4) { ByteArray(0).inputStream() })
        assertTrue(copyPickedAsset(out, out.name) { ByteArray(0).inputStream() })
        assertEquals(0L, out.length())
        assertEquals("", pickedText("".byteInputStream(), out.name, 0))
        assertNull(pickedText("".byteInputStream(), out.name, 4))
    }

    @Test fun dependencyScanChecksUtf8BytesBeforeDecode() {
        val content = "name=" + 0x00E9.toChar()
        val count = content.toByteArray().size.toLong()
        assertNull(pickedText(content.byteInputStream(), "test.cfg", count + 1))
        assertNull(pickedText("".byteInputStream(), "test.cfg", 0))
        assertEquals(content, pickedText(content.byteInputStream(), "test.cfg", count))
    }

    @Test fun checkSizeBeforeRelinkingCanChangeLength() {
        val out = tmp.newFile("preset.slangp")
        assertTrue(copyPickedAsset(out, out.name, { it.appendText("-linked") }, expected = 4) {
            "body".byteInputStream()
        })
        assertEquals("body-linked",out.readText())
    }

    @Test fun relinkBeforeReplacementAndKeepOldWhenRelinkFails() {
        val out = tmp.newFile("game.slangp").apply { writeText("working") }
        assertFalse(copyPickedAsset(out, out.name, { it.writeText("partial"); throw IOException() }) {
            "source".byteInputStream()
        })
        assertEquals("working", out.readText())
        assertTrue(copyPickedAsset(out, out.name, {
            assertEquals("working", out.readText())
            it.writeText(it.readText() + " linked")
        }) { "source".byteInputStream() })
        assertEquals("source linked", out.readText())
        assertEquals(1, tmp.root.listFiles()!!.size)
    }
}
