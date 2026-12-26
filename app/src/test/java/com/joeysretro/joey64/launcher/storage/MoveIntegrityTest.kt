package com.joeysretro.joey64.launcher.storage

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MoveIntegrityTest {
    @get:Rule val tmp = TemporaryFolder()
    private val path = listOf("saves", "Game.srm")
    private fun original(space: DirSpace) = File(space.root, "saves/Game.srm")
    private fun folder(text: String? = null) = DirSpace(tmp.newFolder()).also {
        if (text != null) original(it).apply { parentFile!!.mkdirs(); writeText(text) }
    }
    private fun short(space: DirSpace) = object : FileSpace by space {
        override fun openRead(path: List<String>) =
            if (path == this@MoveIntegrityTest.path) "first".byteInputStream() else space.openRead(path)
    }

    @Test fun moveMustNotDeleteSourceWhenProviderReturnsOnlyThePrefix() {
        val source = folder("first and second")
        val target = folder()
        val result = DataMover.move(short(source), target)
        assertFalse(result.complete)
        assertEquals("first and second", original(source).readText())
        assertFalse(original(target).exists())
    }

    @Test fun matchingShortReadsDoNotProveTwoSavesAreEqual() {
        val source = folder("first-AA")
        val target = folder("first-BB")
        val result = DataMover.move(short(source), short(target))
        assertFalse(result.complete)
        assertEquals("first-AA", original(source).readText())
        assertEquals("first-BB", original(target).readText())
    }

    @Test fun damagedFinalNameCannotAuthorizeRemovingTheSource() {
        val source = folder("original")
        val dir = folder()
        val target = object : FileSpace by dir {
            override fun rename(path: List<String>, newName: String): Boolean {
                if (!dir.rename(path,newName)) return false
                original(dir).writeText("damaged!")
                return true
            }
        }
        val result = DataMover.move(source, target)
        assertFalse(result.complete)
        assertEquals(listOf("saves/Game.srm"), result.failed)
        assertEquals("original", original(source).readText())
    }

    @Test fun changedSourceMustStayAfterTheCopyWasPublished() {
        val source = folder("original")
        val dir = folder()
        val target = object : FileSpace by dir {
            override fun rename(path: List<String>, newName: String): Boolean {
                if (!dir.rename(path,newName)) return false
                original(source).writeText("new play")
                return true
            }
        }
        assertFalse(DataMover.move(source,target).complete)
        assertEquals("new play",original(source).readText())
        assertEquals("original",original(dir).readText())
    }

    @Test fun retainKnownTimesWhenSupportedAndDoNotRedateDuplicates() {
        val source = folder("original")
        val target = folder()
        val time = 1700000000000L
        assertTrue(original(source).setLastModified(time))
        assertTrue(DataMover.move(source,target).complete)
        assertEquals(time, original(target).lastModified())
        val duplicate = folder("original")
        assertTrue(original(duplicate).setLastModified(time + 60000L))
        assertTrue(DataMover.move(duplicate,target).complete)
        assertEquals(time, original(target).lastModified())
    }

    @Test fun failedSaveConflictPublicationRetainsTheOldTreeAndItsSource() {
        val source = folder("incoming")
        val dir = folder("previous")
        val target = object : FileSpace by dir {
            override fun rename(path: List<String>, newName: String): Boolean {
                if (!dir.rename(path, newName)) return false
                if (newName == "Game.srm") original(dir).writeText("damaged!")
                return true
            }
        }
        val result = DataMover.settleSaves(source, target, DataMover.move(source, target), false)
        assertFalse(result.complete)
        assertEquals(0,result.moved)
        assertEquals(listOf("saves/Game.srm"),result.conflicts)
        assertEquals("incoming",original(source).readText())
        val prior = File(dir.root,"backups").listFiles()!!.single { it.extension == "srm" }
        assertEquals("previous",prior.readText())
    }

    @Test fun deniedTimestampStillAllowsVerifiedMove() {
        val source = folder("original")
        val dir = folder()
        val target = object : FileSpace by dir {
            override fun setModified(path: List<String>, time: Long): Boolean = throw SecurityException()
        }
        assertTrue(DataMover.move(source,target).complete)
        assertEquals("original",original(dir).readText())
    }

    @Test fun refuseReplacementWithShortInput() {
        val source = folder("first and second")
        val target = folder("previous")
        assertFalse(FileCopy.replaceChecked(short(source), path, target, path))
        assertEquals("previous", original(target).readText())
    }
}
