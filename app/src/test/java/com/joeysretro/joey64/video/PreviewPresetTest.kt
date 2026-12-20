package com.joeysretro.joey64.video

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PreviewPresetTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun browsingIsTemporaryEvenWithNestedPreviews() {
        val cache = temp.newFolder("cache")
        val saved = temp.root.resolve("files/video/slang/set/f.slangp")
        fun stage(dir: File) = dir.resolve("f.slangp").apply { writeText("preview") } to null
        val result = previewPreset(cache, saved, ::stage, { first ->
            previewPreset(cache, saved, ::stage, { second ->
                assertNotEquals(first, second)
                assertEquals("preview", first.readText())
                second.readText()
            }, { error(it) })
        }, { error(it) })
        assertEquals("preview", result)
        assertFalse(saved.exists())
        assertTrue(cache.list()!!.isEmpty())
    }

    @Test fun durableCopiesWinWithoutSourceAccess() {
        val saved = temp.newFile("offline.slangp").apply { writeText("offline") }
        assertEquals("offline", previewPreset(temp.root, saved, { error("copy") }, { it.readText() }, { error(it) }))
        assertEquals("offline", saved.readText())
    }

    @Test fun failedAndCancelledPreviewsCleanOnlyTheirOwnTree() {
        val saved = temp.root.resolve("absent")
        val other = temp.newFile("unrelated")
        assertEquals("missing", previewPreset(temp.root, saved, {
            it.resolve("partial").writeText("part")
            null to "missing"
        }, { error("draw") }, { it }))
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            previewPreset<Unit>(temp.root, saved, { it.resolve("ok").apply { writeText("ok") } to null },
                { throw java.util.concurrent.CancellationException() }, { error(it) })
        }
        assertEquals(listOf(other), temp.root.listFiles()!!.toList())
    }

    @Test fun overlayDrawConsumesOnlyTheSelectedImageBeforeCleanup() {
        val cfg = "overlays = 2\noverlay0_name = portrait\noverlay0_overlay = p.png\n" +
            "overlay1_name = landscape\noverlay1_overlay = ../images/wide.png"
        val result = temporaryOverlay(temp.root, "cfg/frame.cfg", cfg, { rel, image ->
            assertEquals("images/wide.png", rel)
            image.writeText("landscape")
            true
        }, { it.readText() })
        assertEquals("landscape", result)
        assertTrue(temp.root.list()!!.isEmpty())
    }

    @Test fun overlayPartialAndMissingNeverDraw() {
        val cfg = "overlays = 1\noverlay0_overlay = frame.png"
        assertNull(temporaryOverlay<Unit>(temp.root, "frame.cfg", cfg, { _, file ->
            file.writeText("partial")
            false
        }, { error("draw") }))
        assertNull(temporaryOverlay<Unit>(temp.root, "frame.cfg", cfg.replace("frame.png", "../frame.png"),
            { _, _ -> error("copy") }, { error("draw") }))
        assertTrue(temp.root.list()!!.isEmpty())
    }
}
