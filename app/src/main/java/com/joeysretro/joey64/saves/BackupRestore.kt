package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipInputStream

internal object BackupRestore {
    // Keeping today's save can rotate the selected backup out. Snapshot it first
    // and verify the whole payload before letting retention touch either file.
    fun restore(space: FileSpace, cache: File, b: SaveManager.Backup, keepCurrent: () -> Boolean) {
        val snapshot = File.createTempFile("restore-", ".tmp", cache)
        try {
            val path = listOf(DataKind.Backups.dir, b.name)
            val source = space.openRead(path) ?: throw IOException("missing backup")
            val crc = CRC32()
            val length = source.use { input -> snapshot.outputStream().use { CheckedInputStream(input, crc).copyTo(it) } }
            if (length == 0L || (b.size > 0 && length != b.size) || snapshot.length() != length ||
                SaveCheck.judge(space, path, SaveCheck.Sum(length, crc.value)) == SaveCheck.Answer.Unknown)
                throw IOException("incomplete backup")
            val expected = payload(snapshot, b) { input ->
                val sum = DiskZip.sum(input)
                if (input is ZipInputStream && input.nextEntry != null) throw IOException("unexpected additional save")
                sum
            }
            if (expected.second == 0L) throw IOException("empty save")
            if (!SaveCheck.possible(listOf(DataKind.Saves.dir, b.of), expected.second)) throw IOException("not a whole save: ${expected.second} bytes")
            payload(snapshot, b) { input ->
                // Keep this handle open across rotation, even if Android evicts the cache file.
                if (!keepCurrent()) throw IOException("could not back up current save")
                val checked = object : CheckedInputStream(input, CRC32()) {
                    var count = 0L
                    override fun read(): Int = super.read().also { if (it >= 0) count++ }
                    override fun read(buf: ByteArray, off: Int, len: Int): Int =
                        super.read(buf, off, len).also { if (it > 0) count += it }
                }
                if (!FileCopy.writeChecked(checked, space, listOf(DataKind.Saves.dir, b.of)) {
                        checked.count == expected.second && checked.checksum.value == expected.first
                    }) throw IOException("could not restore save")
            }
        } finally {
            snapshot.delete()
        }
    }

    private fun <T> payload(snapshot: File, b: SaveManager.Backup, read: (InputStream) -> T): T =
        snapshot.inputStream().buffered().use { raw ->
            if (!b.name.endsWith(".zip")) read(raw)
            else ZipInputStream(raw).use { zip ->
                // Check the complete local entry, even for older backups. Reading to
                // EOF verifies the ZIP checksum without inflating the disk into RAM.
                val entry = zip.nextEntry ?: throw IOException("empty archive")
                if (entry.isDirectory || entry.name != b.of) throw IOException("wrong save")
                read(zip)
            }
        }
}
