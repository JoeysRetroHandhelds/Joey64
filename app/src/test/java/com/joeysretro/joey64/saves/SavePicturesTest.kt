package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DirSpace
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SavePicturesTest {
    @get:Rule val tmp = TemporaryFolder()
    private val space by lazy { DirSpace(tmp.root) }
    private fun save(name: String, n: Int) = File(tmp.root, "saves/$name").also { it.parentFile!!.mkdirs() }.writeBytes(ByteArray(296960) { n.toByte() })
    private fun pictures() = File(tmp.root, "saves/pictures").list().orEmpty().filter { it.endsWith(".jpg") }

    @Test fun aPictureOnlyShowsWithItsOwnSave() {
        save("Mario.srm", 1); assertTrue(SavePictures.keep(space, "Mario.srm", byteArrayOf(1)))
        assertArrayEquals(byteArrayOf(1), SavePictures.find(space, "Mario.srm"))
        save("Mario.srm", 2); assertNull(SavePictures.find(space, "Mario.srm"))
        assertTrue(SavePictures.keep(space, "Mario.srm", byteArrayOf(2)))
        // The backup put back finds its own again.
        save("Mario.srm", 1); assertArrayEquals(byteArrayOf(1), SavePictures.find(space, "Mario.srm"))
        assertTrue(File(tmp.root, "saves/pictures/.nomedia").isFile)
    }

    @Test fun anotherGamesNameIsNotThisOnes() {
        save("Mario.srm", 1); save("Mario.Party.srm", 1)
        SavePictures.keep(space, "Mario.Party.srm", byteArrayOf(7))
        assertNull(SavePictures.find(space, "Mario.srm"))
        for (n in 1..20) { save("Mario.srm", n); SavePictures.keep(space, "Mario.srm", byteArrayOf(n.toByte())); File(tmp.root, "saves/pictures/${SavePictures.name("Mario.srm", SavePictures.print(space, "Mario.srm")!!)}").setLastModified(1_000_000L * n) }
        assertEquals(SavePictures.MOST, pictures().count { !it.startsWith("Mario.Party") })
        assertEquals(1, pictures().count { it.startsWith("Mario.Party") })
        assertArrayEquals(byteArrayOf(20), SavePictures.find(space, "Mario.srm"))
    }

    @Test fun noSaveNoPicture() {
        assertFalse(SavePictures.keep(space, "Mario.srm", byteArrayOf(1))); assertNull(SavePictures.find(space, "Mario.srm")); assertTrue(pictures().isEmpty())
    }

    @Test fun onlyAPlayThatChangedTheSaveCounts() {
        save("Mario.srm", 1)
        val s = SavePictures.Start(File(tmp.root, "saves"), listOf("Mario.srm", "Mario.ndd.disk_save"))
        assertTrue(s.changed().isEmpty())
        save("Mario.srm", 1); assertTrue(s.changed().isEmpty())
        save("Mario.srm", 3); assertEquals(listOf("Mario.srm"), s.changed())
        File(tmp.root, "saves/Mario.ndd.disk_save").writeBytes(ByteArray(10)); assertEquals(2, s.changed().size)
    }

    @Test fun theyMoveWithTheDataFolderAndGoInABackup() {
        save("Mario.srm", 1); SavePictures.keep(space, "Mario.srm", byteArrayOf(5))
        val files = AppBackup.savePictures(space); assertEquals(1, files.size)
        assertTrue(AppBackup.isSavePicture(listOf("data") + files[0].first))
        val to = tmp.newFolder("to"); val from = tmp.newFolder("from")
        File(tmp.root, "saves").copyRecursively(File(from, "saves"))
        com.joeysretro.joey64.launcher.storage.DataMover.move(DirSpace(from), DirSpace(to)) { }
        assertArrayEquals(byteArrayOf(5), SavePictures.find(DirSpace(to), "Mario.srm"))
        assertTrue(File(from, "saves/pictures").list().orEmpty().none { it.endsWith(".jpg") })
    }
}
