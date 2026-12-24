package com.joeysretro.joey64.saves

import java.io.*
import java.util.zip.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlinx.coroutines.runBlocking

class ManualArchiveTest {
    @get:Rule val cache = TemporaryFolder()
    private val summary = BackupInfo(9, setOf(BackupPart.Saves), 1, 0, 0, "sample")

    private fun archive(): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(AppBackup.MANIFEST))
            zip.write(summary.toJson().toString().toByteArray())
            zip.closeEntry()
            AppBackup.appendFile(zip, ZipEntry("data/saves/test.srm"), byteArrayOf(1).inputStream(), 1)
        }
    }.toByteArray()

    @Test fun sourceFailureNeverOpensOutput() {
        var opened = false
        assertThrows(IOException::class.java) {
            runBlocking {
                ManualArchive.export(cache.root, { opened = true; ByteArrayOutputStream() }) {
                    it.write(1)
                    throw IOException("source disconnected")
                }
            }
        }
        assertFalse(opened)
        assertEquals(0, cache.root.list()!!.size)
    }

    private fun refuse(bytes: ByteArray, expected: BackupInfo = summary) {
        var applied = false
        assertThrows(IOException::class.java) {
            runBlocking { ManualArchive.restore(cache.root, expected, { bytes.inputStream() }) { applied = true; 0 } }
        }
        assertFalse(applied)
        assertEquals(0, cache.root.list()!!.size)
    }

    @Test fun completeLocalEntriesWithoutDirectoryCannotRestore() = refuse(archive().dropLast(22).toByteArray())
    @Test fun changedManifestCannotRestore() = refuse(archive(), summary.copy(model = "different"))

    @Test fun completeArchiveSurvivesRoundTrip() {
        val bytes = archive()
        val out = ByteArrayOutputStream()
        runBlocking {
            assertEquals(2, ManualArchive.export(cache.root, { out }) { it.write(bytes); 2 })
            assertEquals(1, ManualArchive.restore(cache.root, summary, { out.toByteArray().inputStream() }) {
                assertArrayEquals(bytes, it.readBytes())
                1
            })
        }
        assertEquals(0, cache.root.list()!!.size)
    }

    @Test fun badExportCannotReachDestination() {
        assertThrows(IOException::class.java) {
            runBlocking {
                ManualArchive.export(cache.root, { error("opened") }) { it.write(1); 1 }
            }
        }
        assertEquals(0, cache.root.list()!!.size)
    }

    @Test fun cleanupOnRestoreFailureAndUnavailableProvider() {
        val bytes = archive()
        assertThrows(IOException::class.java) {
            runBlocking {
                ManualArchive.restore(cache.root, summary, { bytes.inputStream() }) { throw IOException("refused") }
            }
        }
        runBlocking {
            assertNull(ManualArchive.export(cache.root, { null }) { it.write(bytes); 2 })
            assertNull(ManualArchive.restore(cache.root, summary, { null }) { error("applied") })
        }
        assertEquals(0, cache.root.list()!!.size)
    }

    @Test fun pendingAutoBlocksSavesButNotSettings() {
        for (parts in listOf(setOf(BackupPart.Saves), BackupPart.entries.toSet())) {
            assertThrows(IOException::class.java) { ManualArchive.prepare(parts) { false } }
        }
        ManualArchive.prepare(setOf(BackupPart.Settings)) { error("settings should not push saves") }
        ManualArchive.prepare(setOf(BackupPart.Screenshots)) { error("screenshots should not push saves") }
    }

    @Test fun timedOutWriterPreventsPushAndRestore() {
        assertThrows(IOException::class.java) {
            ManualArchive.prepare(summary.parts) {
                com.joeysretro.joey64.launcher.storage.SaveTransfer.settle({ false }, { error("push") },
                    { error("commit") }, { error("pending") })
            }
        }
    }

    @Test fun pendingAfterCommitBlocksButSettledAutoAllowsTransfer() {
        var pending = true
        var commits = 0
        fun prepare() = ManualArchive.prepare(summary.parts) {
            com.joeysretro.joey64.launcher.storage.SaveTransfer.settle({ true }, { true }, { commits++ }, { pending })
        }
        assertThrows(IOException::class.java) { prepare() }
        pending = false
        prepare()
        assertEquals(2, commits)
    }

    private fun backup(vararg paths: String, info: BackupInfo = summary, empty: Boolean = false,
                       manifestLast: Boolean = false) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            fun put(name: String, bytes: ByteArray) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
            val manifest = info.toJson().toString().toByteArray()
            if (!manifestLast) put(AppBackup.MANIFEST, manifest)
            for (path in paths) put(path, if (empty) byteArrayOf() else byteArrayOf(7))
            if (manifestLast) put(AppBackup.MANIFEST, manifest)
        }
    }.toByteArray()

    @Test fun previouslySkippedSourceCannotBeSilentlyRestored() = refuse(backup())

    @Test fun emptySaveCannotOverwriteExistingProgress() =
        refuse(backup("data/saves/game.srm",empty = true))

    @Test fun emptySlotsCannotReplaceProgressEvenWhenCountsMatch() {
        for (suffix in listOf(".state", ".state1", ".state.auto", ".state.auto2", ".state.old")) {
            val info = summary.copy(saves = 0, states = if (suffix.endsWith(".old")) 0 else 1)
            refuse(backup("data/states/game$suffix", info = info, empty = true), info)
        }
    }

    @Test fun emptyAutoWithUnknownLengthFailsExport() {
        assertThrows(IOException::class.java) {
            ZipOutputStream(ByteArrayOutputStream()).use {
                AppBackup.appendFile(it, ZipEntry("data/states/game.state.auto"), byteArrayOf().inputStream(), 0)
            }
        }
    }

    @Test fun emptyUnrelatedFileIsStillAllowed() {
        ZipOutputStream(ByteArrayOutputStream()).use {
            AppBackup.appendFile(it, ZipEntry("data/states/.nomedia"), byteArrayOf().inputStream(), 0)
        }
    }

    @Test fun gameBoyCopyDoesNotCountAsMissingN64Save() =
        refuse(backup("data/saves/transferpak/game.srm"))

    @Test fun missingStateOrScreenshotCannotBeIgnored() {
        val more = summary.copy(saves = 0, states = 1, screenshots = 1, parts = BackupPart.entries.toSet())
        refuse(backup("data/states/slot.png", "data/states/slot.old", "data/screenshots/pic.png", info = more), more)
        refuse(backup("data/states/slot", info = more), more)
    }

    @Test fun manifestMustPrecedeModelSensitiveEntries() =
        refuse(backup("files/controls/all.json", "data/saves/game.srm",manifestLast = true))

    @Test fun originalCountsIncludeNeitherThumbnailsNorTransferPakOrDisk() {
        val old = summary.copy(model = null, states = 1, screenshots = 1, parts = BackupPart.entries.toSet())
        val zip = backup("data/saves/game.srm", "data/saves/game.ndd.disk_save",
            "data/saves/transferpak/blue.srm", "data/states/game", "data/states/game.png",
            "data/states/game.old", "data/screenshots/photo.png", info = old)
        runBlocking { assertEquals(7, ManualArchive.restore(cache.root,old,{ zip.inputStream() }) { 7 }) }
        assertEquals(0, cache.root.list()!!.size)
    }

    @Test fun unselectedMissingScreenshotDoesNotBlockValidSaves() {
        val info = summary.copy(screenshots = 1, parts = setOf(BackupPart.Saves, BackupPart.Screenshots))
        val zip = backup("data/saves/game.srm", info = info)
        runBlocking {
            assertEquals(1,ManualArchive.restore(cache.root, info, { zip.inputStream() }, setOf(BackupPart.Saves)) { 1 })
        }
        assertEquals(0, cache.root.list()!!.size)
    }

    private fun append(input: InputStream?, expected: Long) {
        ZipOutputStream(ByteArrayOutputStream()).use {
            AppBackup.appendFile(it, ZipEntry("data/saves/test.srm"), input, expected)
        }
    }

    @Test fun missingListedSaveFailsExport() {
        assertThrows(IOException::class.java) { append(null, 3) }
    }

    @Test fun shortReadFailsExport() {
        assertThrows(IOException::class.java) { append(byteArrayOf(1, 2).inputStream(), 3) }
    }

    @Test fun growingSaveFailsExport() {
        assertThrows(IOException::class.java) { append(byteArrayOf(1, 2, 3, 4).inputStream(), 3) }
    }

    @Test fun emptySaveWithUnknownLengthFailsExport() {
        assertThrows(IOException::class.java) { append(byteArrayOf().inputStream(), 0) }
    }

    /** Only a file that is empty by its listing, its own length and a read is left out of a backup. */
    @Test fun onlyAnEmptyFileIsLeftOut() {
        val none = { byteArrayOf().inputStream() }
        assertTrue(AppBackup.knownEmpty(0, { 0L }, none))
        assertFalse(AppBackup.knownEmpty(5, { 0L }, none))                               // listed with a size
        assertFalse(AppBackup.knownEmpty(0, { 5L }, none))                               // the read ended early
        assertFalse(AppBackup.knownEmpty(0, { -1L }, none))                              // a length nobody knows
        assertFalse(AppBackup.knownEmpty(0, { null }, none))
        assertFalse(AppBackup.knownEmpty(0, { 0L }, { byteArrayOf(1).inputStream() }))   // it has bytes
        assertFalse(AppBackup.knownEmpty(0, { 0L }, { null }))
        assertFalse(AppBackup.knownEmpty(0, { throw IOException("gone") }, none))
    }

    @Test fun providerWithoutLengthMayStillWork() {
        append(byteArrayOf(1, 2, 3).inputStream(), 0)
    }
}
