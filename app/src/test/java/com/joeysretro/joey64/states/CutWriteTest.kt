package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DirSpace
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A slot write cut off between moving the old file aside and putting the new one in ([GameStates.healCutWrites]). */
class CutWriteTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun anOldFileWithNoSlotFileGoesBack() {
        val root = tmp.newFolder("data")
        val dir = File(root, "states").apply { mkdirs() }
        val slot2 = ByteArray(64) { it.toByte() }
        File(dir, "Mario.state1.old").writeBytes(slot2)        // Slot 2 cut off: only the old one is there
        File(dir, "Mario.state1.png.old").writeBytes(byteArrayOf(1, 2))
        File(dir, "Mario.state1.part").writeBytes(byteArrayOf(9))  // the new one, unfinished: left for the next write
        File(dir, "Mario.state.auto.old").writeBytes(byteArrayOf(3))
        File(dir, "Mario.state.old").writeBytes(byteArrayOf(4)) // Slot 1 there too: its .old is a leftover, not put back
        File(dir, "Mario.state").writeBytes(byteArrayOf(5))
        File(dir, "Mario Kart.state.old").writeBytes(byteArrayOf(6)) // another game's: not this one's to touch
        File(dir, "Mario.state.auto.new.old").writeBytes(byteArrayOf(7)) // a quit save's aside file: not a slot
        val back = GameStates.healCutWrites(DirSpace(root), "Mario", dir.list()!!.toList())
        assertEquals(setOf("Mario.state1", "Mario.state1.png", "Mario.state.auto"), back.toSet())
        assertArrayEquals(slot2, File(dir, "Mario.state1").readBytes())
        assertFalse(File(dir, "Mario.state1.old").exists())
        assertArrayEquals(byteArrayOf(5), File(dir, "Mario.state").readBytes())
        assertTrue(File(dir, "Mario.state.old").exists())
        assertTrue(File(dir, "Mario Kart.state.old").exists())
        assertTrue(File(dir, "Mario.state.auto.new.old").exists())
        assertTrue(File(dir, "Mario.state1.part").exists())
        // Nothing left to do the second time.
        assertTrue(GameStates.healCutWrites(DirSpace(root), "Mario", dir.list()!!.toList()).isEmpty())
    }
}
