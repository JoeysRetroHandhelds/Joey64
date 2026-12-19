package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.DataKind
import java.util.zip.ZipFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal object ManualArchive {
    // A valid count can hide a provider returning EOF for an entire slot.
    // Include the recovery copy used when a slot write was interrupted.
    private val slotSuffix = Regex("""[.]state([.]auto)?[0-9]*([.]old)?$""")
    fun requiresContent(path: String): Boolean =
        path.endsWith(".srm") || path.endsWith(".disk_save") ||
            (path.startsWith("data/${DataKind.States.dir}/") && slotSuffix.containsMatchIn(path.substringAfterLast('/')))

    // A pending Auto could land after restore or be absent from the export.
    fun prepare(parts: Set<BackupPart>, settle: () -> Boolean) {
        if (BackupPart.Saves in parts && !settle()) throw IOException("Save writes still pending")
    }

    // Source failures can leave a valid-looking ZIP when ZipOutputStream closes.
    // Keep that file private. On restore, validate and apply the same snapshot.
    private suspend fun staged(cache: File, block: suspend (File) -> Int?): Int? {
        val file = File.createTempFile("manual-", ".zip", cache)
        return try { block(file) } finally { file.delete() }
    }

    suspend fun export(cache: File, open: () -> OutputStream?, write: suspend (OutputStream) -> Int): Int? =
        staged(cache) { file ->
            val count = file.outputStream().use { write(it) }
            if (!AppBackup.readsWhole(file)) throw IOException("Incomplete backup")
            val size = file.length()
            open()?.use { output ->
                if (file.inputStream().use { it.copyTo(output) } != size) throw IOException("Interrupted backup")
                count
            }
        }

    // Older exports could close a valid ZIP after skipping an unreadable source.
    // Recount using the original writer's rules before touching any destination.
    private fun matches(file: File, expected: BackupInfo, parts: Set<BackupPart>): Boolean {
        var saves = 0
        var states = 0
        var shots = 0
        ZipFile(file).use { zip ->
            for (entry in zip.entries()) {
                if (entry.isDirectory) continue
                val path = entry.name.split('/')
                if (path.first() != "data") continue
                val name = path.last()
                if (BackupPart.Saves in parts && entry.size == 0L && requiresContent(entry.name)) return false
                if (path.size != 3) continue
                when (path[1]) {
                    DataKind.Saves.dir -> if (name.endsWith(".srm")) saves++
                    DataKind.States.dir -> if (!name.endsWith(".png") && !name.endsWith(".old")) states++
                    DataKind.Screenshots.dir -> shots++
                }
            }
        }
        return (BackupPart.Saves !in parts || (saves == expected.saves && states == expected.states)) &&
            (BackupPart.Screenshots !in parts || shots == expected.screenshots)
    }

    suspend fun restore(cache: File, expected: BackupInfo, open: () -> InputStream?,
                        parts: Set<BackupPart> = expected.parts, apply: suspend (InputStream) -> Int): Int? =
        staged(cache) { file ->
            open()?.use { source -> file.outputStream().use { source.copyTo(it) } } ?: return@staged null
            if (!AppBackup.readsWhole(file) || !matches(file, expected, parts) ||
                file.inputStream().use { AppBackup.info(it) } != expected)
                throw IOException("Incomplete or changed backup")
            file.inputStream().use { apply(it) }
        }
}
