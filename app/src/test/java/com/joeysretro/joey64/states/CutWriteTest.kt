package com.joeysretro.joey64.states

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.TreeSpace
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

    @Test fun providerNeedsPositiveEvidenceOfAnUnusedPath() {
        val dir = "primary:Joey64/states"
        val target = "$dir/Mario.state"
        for (absent in listOf(false, null, true)) {
            assertEquals(if (absent == true) target else null,
                TreeSpace.recoveryTarget(dir, "Mario.state", "$target.old") { id ->
                    assertEquals(target, id)
                    absent
                })
        }
        for (other in listOf("opaque", "$target.part", "$target.png.old", "primary:else/Mario.state.old")) {
            assertEquals(null, TreeSpace.recoveryTarget(dir, "Mario.state", other) { error("unexpected lookup") })
        }
    }

    @Test fun partialListingMustNotReplaceAnExistingState() {
        val root = tmp.newFolder()
        val dir = File(root, "states").apply { mkdirs() }
        val slot = File(dir, "Mario.state").apply { writeText("new") }
        val old = File(dir, "Mario.state.old").apply { writeText("old") }
        var attempted = false
        val space = object : FileSpace by DirSpace(root) {
            override fun rename(path: List<String>, newName: String): Boolean =
                false.also { attempted = true }
        }
        assertTrue(GameStates.healCutWrites(space, "Mario", listOf(old.name)).isEmpty())
        assertFalse(attempted)
        assertEquals("new", slot.readText())
        assertEquals("old", old.readText())
    }

    @Test fun refusedRenameLeavesBackupForNextAttempt() {
        for (throws in listOf(false, true)) {
            val root = tmp.newFolder()
            val dir = File(root, "states").apply { mkdirs() }
            val old = File(dir, "Mario.state.old").apply { writeText("previous") }
            val space = object : FileSpace by DirSpace(root) {
                override fun rename(path: List<String>, newName: String): Boolean {
                    if (throws) throw SecurityException("access revoked")
                    return false
                }
            }
            assertTrue(GameStates.healCutWrites(space, "Mario", listOf(old.name)).isEmpty())
            assertEquals("previous", old.readText())
            assertEquals(listOf("Mario.state"), GameStates.healCutWrites(DirSpace(root), "Mario", listOf(old.name)))
            assertEquals("previous", File(dir, "Mario.state").readText())
        }
    }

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
