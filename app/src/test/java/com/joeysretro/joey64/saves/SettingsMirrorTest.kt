package com.joeysretro.joey64.saves

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SettingsMirrorTest {
    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, data) in entries) { z.putNextEntry(ZipEntry(name).apply { time = 1_577_836_800_000L }); z.write(data); z.closeEntry() }
        }
        return out.toByteArray()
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
}
