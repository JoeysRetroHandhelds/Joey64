package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportBackupIntegrityTest {
    @get:Rule val tmp = TemporaryFolder()
    private val slot = "Game.state"
    private fun setup(): DirSpace {
        val dir = tmp.newFolder("states")
        File(dir,slot).writeText("original")
        File(dir,"$slot.png").writeText("picture")
        return DirSpace(tmp.root)
    }

    @Test fun refusePartialReadOfExistingStateOrPicture() {
        val real = setup()
        for (name in listOf(slot,"$slot.png")) {
            val space = object : FileSpace by real {
                override fun openRead(path: List<String>) =
                    if (path.last() == name) "orig".byteInputStream() else real.openRead(path)
            }
            assertFalse(ImportStateBackup.keep(space,slot))
            assertEquals("original", File(tmp.root,"states/$slot").readText())
            assertEquals("picture", File(tmp.root,"states/$slot.png").readText())
        }
    }

    @Test fun healthyPairIsKeptUnderTheSamePrefix() {
        val real = setup()
        assertTrue(ImportStateBackup.keep(real,slot))
        val saved = File(tmp.root,"backups").listFiles()!!.single { it.name.endsWith(slot) }
        assertEquals("original",saved.readText())
        assertEquals("picture",File(saved.path + ".png").readText())
    }

    @Test fun doNotTrustABackupChangedDuringPublish() {
        val real = setup()
        val space = object : FileSpace by real {
            override fun rename(path: List<String>, newName: String): Boolean {
                if (!real.rename(path,newName)) return false
                File(tmp.root,"backups/$newName").writeText("replaced")
                return true
            }
        }
        assertFalse(ImportStateBackup.keep(space,slot))
        assertEquals("original",File(tmp.root,"states/$slot").readText())
    }

    @Test fun refusesMatchingShortReadsOnBothSides() {
        val real = setup()
        val space = object : FileSpace by real {
            override fun openRead(path: List<String>) =
                if (path.last().endsWith(slot) || path.last().endsWith(slot + FileCopy.PART_SUFFIX))
                    "orig".byteInputStream() else real.openRead(path)
        }
        assertFalse(ImportStateBackup.keep(space, slot))
    }

    @Test fun refuseUnknownOriginalSize() {
        val real = setup()
        val space = object : FileSpace by real {
            override fun list(dir: List<String>) = real.list(dir).map { it.copy(size = -1) }
        }
        assertFalse(ImportStateBackup.keep(space, slot))
    }

    @Test fun largeStateWithoutPictureKeepsPartialFinalBuffer() {
        val real = DirSpace(tmp.root)
        val bytes = ByteArray(131077) { it.toByte() }
        real.openWrite(listOf("states", slot)).use { it.write(bytes) }
        assertTrue(ImportStateBackup.keep(real, slot))
        assertArrayEquals(bytes, File(tmp.root, "backups").listFiles()!!.single { it.name.endsWith(slot) }.readBytes())
    }

    @Test fun shortReadThenRetryPublishesOnlyOneCompleteSlot() {
        val real = setup()
        for (name in listOf(slot, "$slot.png")) {
            val broken = object : FileSpace by real {
                override fun openRead(path: List<String>) =
                    if (path.last() == name) "orig".byteInputStream() else real.openRead(path)
            }
            assertFalse(ImportStateBackup.keep(broken, slot))
            assertFalse(real.list(listOf("backups")).any { it.name.endsWith(slot) })
        }
        assertTrue(ImportStateBackup.keep(real, slot))
        val state = File(tmp.root, "backups").listFiles()!!.single { it.name.endsWith(slot) }
        assertEquals("original", state.readText())
        assertEquals("picture", File(state.path + ".png").readText())
    }

    private fun backups() = File(tmp.root,"backups").listFiles()!!.filter { it.name.endsWith(slot) }

    @Test fun theSameStateIsKeptOnceHoweverOftenTheWriteAfterItFails() {
        val real = setup()
        repeat(3) { assertTrue(ImportStateBackup.keep(real,slot)) }
        assertEquals(1, backups().size)
    }

    @Test fun aChangedStateOrPictureIsKeptAgain() {
        val real = setup()
        assertTrue(ImportStateBackup.keep(real,slot))
        File(tmp.root,"states/$slot").writeText("changed!")
        assertTrue(ImportStateBackup.keep(real,slot))
        assertEquals(setOf("original","changed!"), backups().map { it.readText() }.toSet())
        File(tmp.root,"states/$slot.png").writeText("picturE")
        assertTrue(ImportStateBackup.keep(real,slot))
        File(tmp.root,"states/$slot.png").delete()
        assertTrue(ImportStateBackup.keep(real,slot))
        assertEquals(4, backups().size)
    }

    @Test fun anotherSlotsCopyDoesNotCount() {
        val real = setup()
        assertTrue(ImportStateBackup.keep(real,slot))
        for (end in listOf("","  .png".trim())) File(tmp.root,"states/$slot$end").copyTo(File(tmp.root,"states/My $slot$end"))
        assertTrue(ImportStateBackup.keep(real,"My $slot"))
        File(tmp.root,"backups").listFiles()!!.filter { it.name.contains("My ") }.forEach { assertTrue(it.name.startsWith(ImportStateBackup.PREFIX)) }
        assertEquals(2, backups().size)
        // The other way round: "My Game.state" ends in "Game.state", but it isn't its backup.
        File(tmp.root,"backups").listFiles()!!.filter { it.name.endsWith(slot) && !it.name.contains("My ") }.forEach { it.delete() }
        assertTrue(ImportStateBackup.keep(real,slot))
        assertEquals(2, backups().size)
    }
}
