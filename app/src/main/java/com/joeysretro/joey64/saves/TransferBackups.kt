package com.joeysretro.joey64.saves

import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileCopy
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import com.joeysretro.joey64.launcher.storage.SpaceEntry
import com.joeysretro.joey64.launcher.storage.SrmSync
import java.io.File

/** Kept copies named by SaveBackups.keepAside, scoped to the current game's Transfer Pak picks. */
internal object TransferBackups {
    // Provider files can be unrelated or mislabelled. Bound the in-memory read even for unknown sizes.
    private const val MAX_BYTES = 8 * 1024 * 1024
    private fun bytes(space: FileSpace, path: List<String>): ByteArray? = space.openRead(path)?.use { input ->
        val output = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val n = input.read(chunk)
            if (n == -1) break
            if (n == 0 || n > MAX_BYTES - output.size()) throw java.io.IOException("Invalid Transfer Pak copy")
            output.write(chunk, 0, n)
        }
        output.toByteArray()
    }

    data class Pick(val path: String, val source: String) {
        val tag = path.substringAfterLast('/').removeSuffix(".srm")
        val base = "$tag (Transfer Pak)"
        init {
            require(tag.isNotBlank() && '\\' !in tag && path == "${GameBoyFiles.COPY_DIR}/$tag.srm")
        }
    }
    data class Copy(val pick: Pick, val name: String, val at: Long, val size: Long, val modified: Long)

    fun list(picks: List<Pick>, entries: List<SpaceEntry>): List<Copy> {
        val files = entries.filterNot { it.isDir }.groupBy { it.name }.filterValues { it.size == 1 }
        return picks.distinct().groupBy { it.path }.values.mapNotNull { it.singleOrNull() }.flatMap { pick ->
            listOf(".srm", BackupRules.KEPT + ".srm").flatMap { BackupRules.backupsOf(pick.base, files.keys.toList(), it).asReversed() }.map { name ->
                val entry = files.getValue(name).single()
                Copy(pick, name, BackupRules.stampOf(pick.base, name), entry.size, entry.modified)
            }
        }.sortedByDescending { it.at }
    }

    /** A stale row, an unreadable save or a failed keep must never overwrite progress. */
    fun restore(space: FileSpace, files: File, external: Boolean, picks: List<Pick>, copy: Copy): Boolean {
        val backups = listOf(DataKind.Backups.dir)
        if (copy !in list(picks, space.list(backups))) return false
        if (copy.size > MAX_BYTES) return false
        val data = bytes(space, backups + copy.name) ?: return false
        if (data.isEmpty() || (copy.size > 0 && data.size.toLong() != copy.size) ||
            SaveCheck.judge(space, backups + copy.name, SaveCheck.Sum.of(data)) == SaveCheck.Answer.Unknown) return false
        val pick = copy.pick
        val path = SrmSync.savePath(pick.path)
        if (!SaveCheck.possible(path, data.size.toLong())) return false
        val work = File(File(files, DataKind.Saves.dir), pick.path)
        fun read() = bytes(space, path)
        val old = read()
        val entries = space.list(path.dropLast(1)).filter { it.name == path.last() }
        if (entries.size > 1 || entries.any { it.isDir }) return false
        val entry = entries.singleOrNull()
        if (old != null && (entry == null || (entry.size > 0 && entry.size != old.size.toLong()))) return false
        if (old == null && (space.exists(path) || entry != null)) return false
        fun synced() = !external || !work.exists() || (old != null && work.length() == old.size.toLong() && work.readBytes().contentEquals(old))
        if (!synced()) return false
        if (old != null) {
            if (!SaveBackups.keepAside(space, pick.path)) return false
            // Verify the kept bytes too. A provider can acknowledge a short write.
            if (list(listOf(pick), space.list(backups)).none {
                    (it.size <= 0 || it.size == old.size.toLong()) && bytes(space, backups + it.name)?.contentEquals(old) == true
                }) return false
        }
        val note = listOf("transferpak", "gb", "${pick.tag}.source")
        val local = DirSpace(files)
        val previous = bytes(local, note)
        if (previous == null && local.exists(note)) return false
        if (!FileCopy.writeChecked(pick.source.byteInputStream(), local, note)) return false
        var written = false
        try {
            // The provider read can block while a game writes new progress. Check the working copy last.
            if (bytes(space, backups + copy.name)?.contentEquals(data) != true || !synced()) return false
            // An external folder's unchanged working copy can be pulled back on the next start.
            if (external && work.exists() && !work.delete()) return false
            written = if (old == null) FileCopy.createChecked(data.inputStream(), space, path)
                else FileCopy.writeChecked(data.inputStream(), space, path) {
                    read()?.contentEquals(old) == true && synced()
                }
            return written
        } finally {
            if (!written) {
                if (previous == null) local.delete(note)
                else FileCopy.writeChecked(previous.inputStream(), local, note)
            }
        }
    }
}
