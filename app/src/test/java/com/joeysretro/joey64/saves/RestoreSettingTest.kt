package com.joeysretro.joey64.saves

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreSettingTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun failedReadLeavesPreviousFileAndSiblingAlone() {
        val target = tmp.newFile("controls.json").apply { writeText("old") }
        val other = tmp.newFile("controls.json.part").apply { writeText("another writer") }
        val broken = object : InputStream() {
            var remaining = 9000
            override fun read(): Int = if (remaining-- > 0) 42 else throw IOException("cut short")
        }
        assertThrows(IOException::class.java) { AppBackup.restoreSetting(target, broken) }
        assertEquals("old", target.readText())
        assertEquals("another writer", other.readText())
        assertEquals(2, tmp.root.listFiles()!!.size)
    }

    @Test fun failedMoveDoesNotDeleteBlockingDirectoryOrLeakTemp() {
        val target = tmp.newFolder("preset")
        assertThrows(IOException::class.java) { AppBackup.restoreSetting(target, "new".byteInputStream()) }
        assertTrue(target.isDirectory)
        assertEquals(1, tmp.root.listFiles()!!.size)
    }

    @Test fun canCreateAndReplaceWithoutClosingSharedZip() {
        val target = File(tmp.root, "controls/one.json")
        AppBackup.restoreSetting(target, "old".byteInputStream())
        var closed = false
        val stream = object : java.io.ByteArrayInputStream("new".toByteArray()) {
            override fun close() { closed = true }
        }
        AppBackup.restoreSetting(target, stream)
        assertFalse(closed)
        assertEquals("new", target.readText())
        assertEquals(1, target.parentFile!!.listFiles()!!.size)
    }
}
