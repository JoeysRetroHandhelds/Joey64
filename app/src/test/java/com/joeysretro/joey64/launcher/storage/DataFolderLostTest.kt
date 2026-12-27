package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.storage.DataFolderLost.Why
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** When each message about an unreachable data folder shows, and when it doesn't. */
class DataFolderLostTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aFolderThatAnswersIsNeverLost() {
        assertNull(DataFolderLost.why(held = true, readable = true) { error("not asked") })
    }

    @Test fun theCardIsNamedFirst() {
        for (held in listOf(true, false)) assertEquals(Why.CardOut, DataFolderLost.why(held, readable = false) { true })
        assertEquals(Why.NoAccess, DataFolderLost.why(held = false, readable = false) { false })
        assertEquals(Why.Missing, DataFolderLost.why(held = true, readable = false) { false })
    }

    /** Read access alone: nothing could be copied. */
    @Test fun aFolderThatCantBeWrittenIsLost() {
        assertEquals(Why.NoAccess, DataFolderLost.why(held = false, readable = true) { false })
    }

    @Test fun saidOnceAsJoey64Opens() {
        val ask = DataFolderLost.Ask()
        assertTrue(ask.now(lost = true, afterGame = false, waits = false))
        assertFalse(ask.now(lost = true, afterGame = false, waits = true))
        assertFalse(ask.now(lost = true, afterGame = false, waits = false))
    }

    @Test fun saidAgainAfterAGameOnlyWhenItsSavesWait() {
        val ask = DataFolderLost.Ask()
        assertTrue(ask.now(lost = true, afterGame = false, waits = false))
        assertFalse(ask.now(lost = true, afterGame = true, waits = false))
        assertTrue(ask.now(lost = true, afterGame = true, waits = true))
        assertFalse(ask.now(lost = true, afterGame = false, waits = true))
    }

    @Test fun notSaidWhileTheFolderIsThere() {
        val ask = DataFolderLost.Ask()
        for (game in listOf(false, true)) for (waits in listOf(false, true)) assertFalse(ask.now(lost = false, game, waits))
        // Lost later on in the same run: that is the first time.
        assertTrue(ask.now(lost = true, afterGame = false, waits = false))
    }

    @Test fun aGameIsAskedAboutOnlyWithNothingOfItsOwn() {
        assertTrue(DataFolderLost.startsWithout(listOf(0L, 0L, 0L), waiting = false))
        assertFalse(DataFolderLost.startsWithout(listOf(296960L, 0L, 0L), waiting = false))
        assertFalse(DataFolderLost.startsWithout(listOf(0L, 64L, 0L), waiting = false))
        assertFalse(DataFolderLost.startsWithout(listOf(0L, 0L, 0L), waiting = true))
    }

    private class Prefs : SrmSync.Stamps {
        val longs = mutableMapOf<String, Long>(); val texts = mutableMapOf<String, String?>()
        override fun get(key: String) = longs[key] ?: -1L
        override fun put(key: String, at: Long) { longs[key] = at }
        override fun text(key: String) = texts[key]
        override fun putText(key: String, value: String?) { texts[key] = value }
    }

    /** Play anyway: the save it starts over with never goes over the folder's, also when that one was in step here before. */
    @Test fun playedAnywayTheFoldersSaveStays() = playedAnyway(empty = false) { null }

    /** A cut write left the working copy empty: the same. */
    @Test fun playedAnywayFromAnEmptyCopyTheFoldersSaveStays() = playedAnyway(empty = true) { null }

    /** The folder's save opens and then can't be read. */
    @Test fun playedAnywayAfterACutReadTheFoldersSaveStays() {
        for (empty in listOf(false, true)) playedAnyway(empty) { object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("gone")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw java.io.IOException("gone")
        } }
    }

    private fun playedAnyway(empty: Boolean, open: () -> java.io.InputStream?) {
        fun bytes(n: Int) = ByteArray(FzSaves.SRM_SIZE) { n.toByte() }
        val disk = DirSpace(tmp.newFolder()); val work = tmp.newFolder(); val st = Prefs()
        val local = File(work, "first.srm"); val path = SrmSync.savePath("first.srm")
        local.writeBytes(bytes(1))
        assertTrue(SrmSync.pushFile(disk, work, "first.srm", st))
        if (empty) local.writeBytes(ByteArray(0)) else assertTrue(local.delete())
        val away = object : FileSpace by disk {
            override fun openRead(path: List<String>) = open()
            override fun exists(path: List<String>) = false
            override fun entry(path: List<String>): SpaceEntry? = null
            override fun rename(path: List<String>, newName: String) = false
        }
        SrmSync.pullFile(away, work, "first.srm", st)
        assertEquals(0L, local.length())
        local.writeBytes(bytes(9))
        SrmSync.pushFile(disk, work, "first.srm", st)
        assertArrayEquals(bytes(1), disk.openRead(path)!!.use { it.readBytes() })
        SrmSync.pullFile(disk, work, "first.srm", st)
        assertArrayEquals(bytes(1), local.readBytes())
        assertEquals(1, disk.list(listOf(DataKind.Backups.dir)).count { it.name.endsWith(".srm") })
    }
}
