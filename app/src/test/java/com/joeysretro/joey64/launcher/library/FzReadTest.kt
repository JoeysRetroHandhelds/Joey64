package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.launcher.storage.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FzReadTest {
    @get:Rule val tmp = TemporaryFolder()
    private val target = listOf("saves","Game.srm")
    private val path = listOf("Game.eep")
    private fun item(size: Long): FzItem {
        val part = FzPart(FzSaves.Part.Eeprom, path, size, 1L)
        return FzItem(FzGame("A".repeat(32),"Game",listOf(part),emptyList()), "Game", DataKind.Saves, null)
    }

    @Test fun shortSourceDoesNotImportAPrefixOrReplaceProgress() {
        val fz = DirSpace(tmp.newFolder())
        File(fz.root,path.single()).writeBytes(ByteArray(32) { 1 })
        val joey = DirSpace(tmp.newFolder())
        assertFalse(FzImport.write(fz,joey,item(512),false))
        assertFalse(joey.exists(target))
        val previous = FzSaves.blankSrm()
        joey.openWrite(target).use { it.write(previous) }
        assertFalse(FzImport.write(fz,joey,item(512),true))
        assertArrayEquals(previous,joey.openRead(target)!!.use { it.readBytes() })
    }

    @Test fun emptyEvenWithUnknownLengthIsNotProgress() {
        val fz = DirSpace(tmp.newFolder())
        File(fz.root,path.single()).writeBytes(byteArrayOf())
        assertFalse(FzImport.write(fz,DirSpace(tmp.newFolder()),item(-1),false))
    }

    @Test fun smallEepromWithUnknownLengthKeepsOtherRegions() {
        val fz = DirSpace(tmp.newFolder())
        val eep = ByteArray(512) { 7 }
        File(fz.root,path.single()).writeBytes(eep)
        val ours = ByteArray(FzSaves.SRM_SIZE) { 25 }
        val expected = FzSaves.toSrm(mapOf(FzSaves.Part.Eeprom to eep),ours)
        assertArrayEquals(expected,FzImport.bytesFor(fz,item(-1),ours))
    }

    @Test fun partialDestinationCannotBeMistakenForBlank() = incomplete(false)

    @Test fun partialDestinationWithoutProviderLengthIsProtected() = incomplete(true)

    private fun incomplete(unknown: Boolean) {
        val fz = DirSpace(tmp.newFolder())
        File(fz.root,path.single()).writeBytes(ByteArray(512) { 7 })
        val real = DirSpace(tmp.newFolder())
        val previous = ByteArray(FzSaves.SRM_SIZE) { 25 }
        real.openWrite(target).use { it.write(previous) }
        var first = true
        val short = object : FileSpace by real {
            override fun list(dir: List<String>) =
                real.list(dir).map { if (unknown) it.copy(size = -1) else it }
            override fun openRead(path: List<String>): java.io.InputStream? {
                if (first && path == target) {
                    first = false
                    return previous.copyOf(256).inputStream()
                }
                return real.openRead(path)
            }
        }
        assertFalse(FzImport.write(fz,short,item(512),true))
        assertArrayEquals(previous,real.openRead(target)!!.use { it.readBytes() })
    }
}
