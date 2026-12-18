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
