package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import java.io.File
import java.io.OutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupIntegrityTest {
    @get:Rule val tmp = TemporaryFolder()
    private val now = 1700000000000L

    @Test fun providerShortReadCannotReplaceAnOlderCopyOrAllowDeletion() {
        val real = DirSpace(tmp.root)
        val saves = tmp.newFolder("saves")
        for (file in listOf("Game.srm", "Game.ndd.disk_save")) {
            val src = File(saves, file).apply { writeText("previous") }
            val prior = SaveBackups.backUp(real, "Game", BackupWhen.OnStart, 1, now).made.single()
            src.writeText("progress")
            val short = object : FileSpace by real {
                override fun openRead(path: List<String>) =
                    if (path.last() == file) "prog".byteInputStream() else real.openRead(path)
            }
            val run = SaveBackups.backUp(short, "Game", BackupWhen.OnStart, 1, now + 60000)
            assertEquals(listOf(file), run.failed)
            assertFalse(SaveBackups.keepAside(short, file))
            assertTrue(File(tmp.root, "backups/$prior").isFile)
            assertTrue(run.made.isEmpty())
            src.delete()
        }
    }

    @Test fun matchingHeaderWithTruncatedPayloadCannotAuthorizeDeletion() {
        val space = DirSpace(tmp.root)
        val disk = "Game.ndd.disk_save"
        val bytes = kotlin.random.Random(42).nextBytes(300000)
        File(tmp.newFolder("saves"), disk).writeBytes(bytes)
        val prior = SaveBackups.maybeBackUp(space, "Game", BackupWhen.OnStart, 2, now).single()
        val bad = File(tmp.root, "backups/$prior")
        bad.writeBytes(bad.readBytes().copyOf(512))
        assertEquals(DiskZip.sum(bytes.inputStream()), bad.inputStream().use { DiskZip.sumOf(it) })
        val run = SaveBackups.backUp(space, "Game", BackupWhen.OnStart, 2, now + 60000)
        assertTrue(run.ok)
        val replacement = File(tmp.root, "backups/${run.made.single()}")
        java.util.zip.ZipFile(replacement).use {
            assertArrayEquals(bytes, it.getInputStream(it.getEntry(disk)).readBytes())
        }
        assertTrue(SaveBackups.backUp(space, "Game", BackupWhen.OnStart, 2, now + 120000).made.isEmpty())
        replacement.writeBytes(replacement.readBytes().copyOf(512))
        assertTrue(SaveBackups.keepAside(space, disk, now + 180000))
        assertEquals(3, replacement.parentFile!!.listFiles()!!.count { it.name.endsWith(".zip") })
    }

    @Test fun silentShortWriteCannotPruneLastGoodBackup() {
        val space = DirSpace(tmp.root)
        val source = File(tmp.newFolder("saves"), "Game.srm").apply { writeText("previous".padEnd(296960)) }
        val prior = SaveBackups.backUp(space, "Game", BackupWhen.Daily, 1, now).made.single()
        source.writeText("progress".padEnd(296960))
        assertTrue(SaveBackups.backUp(space, "Game", BackupWhen.Daily, 1, now + 1).made.isEmpty())
        val broken = object : FileSpace by space {
            override fun openWrite(path: List<String>): OutputStream {
                val sink = space.openWrite(path)
                return object : OutputStream() {
                    override fun write(b: Int) {}
                    override fun close() = sink.close()
                }
            }
        }
        val next = now + 86400000L
        val run = SaveBackups.backUp(broken, "Game", BackupWhen.Daily, 1, next)
        assertFalse(run.ok)
        assertEquals(listOf("Game.srm"), run.failed)
        assertEquals("previous".padEnd(296960), File(tmp.root, "backups/$prior").readText())
        assertFalse(SaveBackups.keepAside(broken, "Game.srm", next))
        val good = SaveBackups.backUp(space, "Game", BackupWhen.Daily, 1, next).made.single()
        assertEquals("progress".padEnd(296960), File(tmp.root, "backups/$good").readText())
        assertFalse(File(tmp.root, "backups/$prior").exists())
    }

    @Test fun nullOpenOfExistingSaveMustBlockDestructiveCallers() {
        val space = DirSpace(tmp.root)
        val blind = object : FileSpace by space {
            override fun openRead(path: List<String>): java.io.InputStream? = null
        }
        assertTrue(SaveBackups.backUp(blind, "Game", BackupWhen.OnStart, 2, now).ok)
        File(tmp.newFolder("saves"), "Game.srm").writeText("progress")
        assertFalse(SaveBackups.backUp(blind, "Game", BackupWhen.OnStart, 2, now).ok)
    }

    @Test fun renameThatDamagesTheDiskArchiveCannotAuthorizeReplacement() {
        val space = DirSpace(tmp.root)
        val disk = "Game.ndd.disk_save"
        File(tmp.newFolder("saves"), disk).writeBytes(ByteArray(50000) { it.toByte() })
        val broken = object : FileSpace by space {
            override fun rename(path: List<String>, newName: String): Boolean {
                if (!space.rename(path, newName)) return false
                val target = File(tmp.root, "backups/$newName")
                target.writeBytes(target.readBytes().dropLast(1).toByteArray())
                return true
            }
        }
        assertFalse(SaveBackups.keepAside(broken, disk, now))
        assertTrue(SaveBackups.keepAside(space, disk, now + 60000))
        val zip = File(tmp.root, "backups").listFiles()!!.single { it.name.endsWith(".zip") }
        java.util.zip.ZipFile(zip).use { assertEquals(50000L, it.getEntry(disk).size) }
    }
}
