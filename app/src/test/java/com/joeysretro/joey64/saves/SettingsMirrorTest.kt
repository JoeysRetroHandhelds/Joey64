package com.joeysretro.joey64.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SettingsMirrorTest {
    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()

    @Test fun refusedRemovalBlocksMirrorAcknowledgementAndCanBeRetried() {
        val dir = tmp.newFolder("video", "games")
        val sent = setOf("files/video/games/A.json", "files/video/games/B.json")
        val gone = SettingsMirror.removedSince(sent, emptySet())
        assertEquals(2, gone.size)
        val a = java.io.File(dir, "A.json").apply { writeText("old") }
        val b = java.io.File(dir, "B.json").apply { mkdir() }
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            SettingsMirror.removeGone(tmp.root, gone)
        }
        org.junit.Assert.assertTrue(b.isDirectory)
        org.junit.Assert.assertFalse(a.exists())
        org.junit.Assert.assertTrue(b.delete())
        b.writeText("old")
        assertEquals(1, SettingsMirror.removeGone(tmp.root, gone))
        assertEquals(0, SettingsMirror.removeGone(tmp.root, gone))
    }

    @Test fun unreadableSettingsAreNotTreatedAsMissing() {
        val dir = com.joeysretro.joey64.launcher.storage.DirSpace(tmp.root)
        val space = object : com.joeysretro.joey64.launcher.storage.FileSpace by dir {
            override fun openRead(path: List<String>): java.io.InputStream? = null
        }
        assertEquals(null, SettingsMirror.openCopy(space))
        tmp.newFolder(SettingsMirror.DIR)
        tmp.newFile(SettingsMirror.DIR + "/" + SettingsMirror.FILE)
        org.junit.Assert.assertThrows(java.io.IOException::class.java) { SettingsMirror.openCopy(space) }
    }

    @Test fun truncatedCopyNeverReachesRestoreAndTempIsRemoved() {
        val bytes = zip(AppBackup.MANIFEST to byteArrayOf(1))
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            SettingsMirror.incoming(tmp.root, bytes.copyOf(bytes.size - 1).inputStream()) { _, _ -> error("restore") }
        }
        assertEquals(0, tmp.root.listFiles()!!.size)
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            SettingsMirror.incoming(tmp.root, bytes.inputStream()) { _, _ -> error("restore failed") }
        }
        assertEquals(0, tmp.root.listFiles()!!.size)
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) { z.putNextEntry(ZipEntry(name).apply { time = 1_577_836_800_000L }); z.write(data); z.closeEntry() }
        }
        return out.toByteArray()
    }

    @Test fun largePresetStreamsWithTheOriginalDigestAndHistory() {
        val path = "files/video/slang/test/image.png"
        val data = kotlin.random.Random(16).nextBytes(2 * 1024 * 1024 + 7)
        val archive = zip(AppBackup.MANIFEST to "{}".toByteArray(), path to data)
        val expected = java.security.MessageDigest.getInstance("SHA-256").apply {
            update(path.toByteArray()); update(0); update(data); update(0)
        }.digest().joinToString("") { "%02x".format(it) }
        SettingsMirror.incoming(tmp.root, archive.inputStream()) { file, digest ->
            assertEquals(SettingsMirror.sha(archive), digest)
            assertEquals(expected, SettingsMirror.contentSha(file.inputStream()))
            assertEquals(setOf(path), SettingsMirror.settingsEntries(file.inputStream()))
        }
        assertEquals(0, tmp.root.listFiles()!!.size)
        assertEquals(expected, SettingsMirror.contentSha(archive.inputStream()))
        assertEquals(setOf(path), SettingsMirror.settingsEntries(archive.inputStream()))
    }

    @Test fun sameSettingsFromTwoModelsHashAlike() {
        val a = zip(AppBackup.MANIFEST to """{"model":"AYN Odin3"}""".toByteArray(), "library.json" to "[1,2]".toByteArray())
        val b = zip(AppBackup.MANIFEST to """{"model":"Retroid Pocket 5"}""".toByteArray(), "library.json" to "[1,2]".toByteArray())
        assertNotEquals(SettingsMirror.sha(a), SettingsMirror.sha(b))
        assertEquals(SettingsMirror.contentSha(a), SettingsMirror.contentSha(b))
    }

    @Test fun changedSettingsHashDifferently() {
        val a = zip(AppBackup.MANIFEST to "{}".toByteArray(), "library.json" to "[1,2]".toByteArray())
        val b = zip(AppBackup.MANIFEST to "{}".toByteArray(), "library.json" to "[1,3]".toByteArray())
        val c = zip(AppBackup.MANIFEST to "{}".toByteArray(), "library2.json" to "[1,2]".toByteArray())
        assertNotEquals(SettingsMirror.contentSha(a), SettingsMirror.contentSha(b))
        assertNotEquals(SettingsMirror.contentSha(a), SettingsMirror.contentSha(c))
    }

    /** A copy without a file the last copy had removes it here; new local files and device-only ones stay (M1). */
    @Test fun removedOnTheOtherDeviceGoesHere() {
        val last = zip(AppBackup.MANIFEST to "{}".toByteArray(), "files/video/all.json" to "{}".toByteArray(),
            "files/video/games/Mario Kart 64 (USA).json" to "{}".toByteArray(), "files/controls/profiles/8bitdo.json" to "{}".toByteArray(),
            "files/controls/seen.txt" to "a".toByteArray(), "files/video/slang/failed.json" to "[]".toByteArray(), "library.json" to "{}".toByteArray())
        val now = zip(AppBackup.MANIFEST to "{}".toByteArray(), "files/video/all.json" to "{}".toByteArray(), "library.json" to "{}".toByteArray())
        val before = SettingsMirror.settingsEntries(last)
        assertEquals(5, before.size)
        assertEquals(listOf("files/controls/profiles/8bitdo.json", "files/video/games/Mario Kart 64 (USA).json"),
            SettingsMirror.removedSince(before, SettingsMirror.settingsEntries(now)))
        // Nothing noted yet (first copy after an update or a move): nothing removed.
        assertEquals(emptyList<String>(), SettingsMirror.removedSince(null, SettingsMirror.settingsEntries(now)))
        // A file made here since (in neither copy) isn't in the list.
        assertEquals(false, SettingsMirror.removedSince(before, emptySet()).contains("files/audio/all.json"))
    }

    /** A copy from another device holds only the presets it uses: this device's own copies stay. */
    @Test fun presetCopiesTheOtherDeviceLeftOutStayHere() {
        val before = setOf("files/video/slang/shaders/crt/a.slangp", "files/video/overlays/packs/tv.png", "files/video/games/A.json")
        assertEquals(listOf("files/video/games/A.json"), SettingsMirror.removedSince(before, emptySet()))
    }

    @org.junit.Test fun onlyWellFormedSettingsNamesCanBeRemoved() {
        val invalid = setOf("video/all.json", "files/video/../unrelated", "files/video/./all.json",
            "files/video//all.json", "files/video/a\\b", "files/video/line\nfiles/audio/all.json",
            "files/video/bad\rname", "files/video/all.json.part")
        val ok = "files/video/games/Mario Kart 64 (USA).json"
        val names = invalid + ok
        val bytes = zip(*names.map { it to byteArrayOf(1) }.toTypedArray())
        assertEquals(setOf(ok), SettingsMirror.settingsEntries(bytes))
        assertEquals(listOf(ok), SettingsMirror.removedSince(names, emptySet()))
    }
    @Test fun crossModelResetRetainsOnlySharedControlsFiles() {
        val keep = setOf("files/controls/all.json", "files/controls/games/Game.json")
        val gone = setOf("files/controls/profiles/Pad.json", "files/video/games/Game.json")
        fun removals(model: String?): List<String> {
            val archive = tmp.newFile()
            val manifest = BackupInfo(123L, setOf(BackupPart.Settings), 0, 0, 0, model)
            archive.writeBytes(zip(AppBackup.MANIFEST to manifest.toJson().toString().toByteArray()))
            return SettingsMirror.mirrorRemovals(keep + gone, emptySet(), archive, "AYN Odin2 Portal")
        }
        assertEquals(gone.sorted(), removals("Retroid Pocket 5"))
        assertEquals((keep + gone).sorted(), removals("AYN Odin2 Portal"))
        assertEquals((keep + gone).sorted(), removals(null))
    }

    @Test fun missingSourceIdentityCannotAuthorizeAControlsReset() {
        val archive = tmp.newFile()
        org.junit.Assert.assertThrows(java.io.IOException::class.java) {
            SettingsMirror.mirrorRemovals(setOf("files/controls/all.json"), emptySet(), archive, "Test")
        }
    }
}
