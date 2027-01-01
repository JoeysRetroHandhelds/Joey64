package com.joeysretro.joey64.saves

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataKind
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SaveCheck
import com.joeysretro.joey64.launcher.storage.SrmSync
import com.joeysretro.joey64.launcher.storage.raw
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Save RAM backups (decided 2026-11-06; Saves mockup 2026-11-07, screen 6): copies of a
 * game's `saves/<save name>.srm` into `backups/` next to it, named "<save name> <yyyy-MM-dd HHmm>.srm",
 * with `.nomedia`. Taken when a game starts, before the core can write it, and only when it differs
 * from the newest copy; Daily also waits for a new day. The newest [SavesOptions.backupsKeep] are kept.
 *
 * A 64DD disk save (`<save name>.ndd.disk_save`, the whole 64.9 MB disk as RetroArch keeps it) is backed up the
 * same way, zipped (2026-11-07): "<save name> <stamp>.ndd.disk_save.zip" holds the one
 * file under its own name, so unzipping it into `saves/` restores it by hand, as a .srm copy is. Its CRC and size
 * ride in the zip entry's extra field ([DiskZip]), so telling whether the save changed reads no compressed data.
 */
object SaveBackups {
    private const val TAG = "Joey64Backups"

    /** Backs up [saveName]'s save RAM and disk save if [mode] says it's due. The new copies' names. Blocks: call it off the main thread. */
    fun maybeBackUp(space: FileSpace, saveName: String, mode: BackupWhen, keep: Int, now: Long = System.currentTimeMillis()): List<String> =
        runBackup(space, saveName, mode, keep, now, verifyDisk = false).made

    /** What [backUp] did: the new copies' names, and the save files that couldn't be backed up. */
    data class Run(val made: List<String>, val failed: List<String>) {
        val ok get() = failed.isEmpty()
    }

    /**
     * [maybeBackUp], also saying which save files couldn't be backed up (code audit 3, M6: Delete save and Restore a
     * backup keep a backup first, and went ahead when it had failed: a failure read as "the same as the newest backup").
     */
    fun backUp(space: FileSpace, saveName: String, mode: BackupWhen, keep: Int, now: Long = System.currentTimeMillis()): Run =
        runBackup(space, saveName, mode, keep, now, verifyDisk = true)

    private fun runBackup(space: FileSpace, saveName: String, mode: BackupWhen, keep: Int, now: Long, verifyDisk: Boolean): Run {
        if (mode == BackupWhen.Off || saveName.isEmpty()) return Run(emptyList(), emptyList())
        // Another handle may have written a conflict backup or changed the save
        // since the Restore screen listed it. Do not reuse a name or compare stale sizes.
        (space.raw() as? com.joeysretro.joey64.launcher.storage.TreeSpace)?.invalidateAfterSync()
        val made = ArrayList<String>()
        val failed = ArrayList<String>()
        for (file in SrmSync.names(saveName)) {
            try {
                (if (file == "$saveName.srm") backUpPlain(space, saveName, file, ".srm", mode, keep, now) else backUpDisk(space, saveName, file, mode, keep, now, verifyDisk = verifyDisk))
                    ?.let { made += it }
            } catch (e: Exception) {
                JLog.e(TAG, "can't back up $file: $e"); failed += file
            }
        }
        return Run(made, failed)
    }

    /** The save files a data-folder move settles ([keepAside]): save RAM, disk saves, 0.2.15's Transfer Pak copies ("<save name>.gb.sav"; since 0.2.16 they are saves/transferpak/<Game Boy game>.srm, which DataMover.settleSaves picks by path). */
    private val SAVE_ENDINGS = listOf(".srm", ".ndd.disk_save", ".d64.disk_save", ".gb.sav")

    fun isSaveFile(name: String) = SAVE_ENDINGS.any { name.endsWith(it) && name.length > it.length }

    /**
     * Keeps [space]'s `saves/[file]` in its `backups/` under a backup's name, before a data-folder move puts Joey64's own
     * copy in its place (code audit 3, H1). Save RAM and disk saves are named as the per-start backups, so the Saves
     * page's Restore a backup lists them; a Transfer Pak copy (the old "<save name>.gb.sav", or "transferpak/<Game Boy
     * game>.srm" kept as "<game> (Transfer Pak) <stamp>.srm") is kept the same way. The current picks are listed by TransferBackups.
     * Nothing older is removed. True when it's kept (or its newest backup is the same), false when it couldn't be. [taken]:
     * names the backup can't have, as those of the backups still to come from the other folder.
     */
    fun keepAside(space: FileSpace, file: String, now: Long = System.currentTimeMillis(), from: java.io.File? = null, taken: Set<String> = emptySet()): Boolean = try {
        aside(space, file, now, from, taken); true
    } catch (e: Exception) {
        JLog.e(TAG, "can't keep $file aside: $e"); false
    }

    /**
     * A version of `saves/[file]`, [from], that Save sync puts another one in place of: kept under a name of its own kind
     * ("... kept.srm"), so Copies to keep never counts or removes it. The last [KEPT] of a game stay. Throws when it can't be kept.
     */
    fun keepSynced(space: FileSpace, file: String, from: java.io.File, now: Long = System.currentTimeMillis()): String? =
        aside(space, file, now, from, kept = true)
    const val KEPT = 10

    /**
     * A never-pulled working copy [from] kept in [space]'s backups, taking the place of [replace] (the backup it was kept
     * in before, written first and then removed), so a play that pushes every 30 s leaves one backup with its newest copy
     * (code audit 4, B-H1). The backup that holds it now: the new one, [replace] when nothing new was needed (the bytes
     * are the newest backup's), "" when that newest one isn't [replace]; null when it can't be written. A damaged [from]
     * takes only a damaged one's place.
     */
    fun keepAsideReplacing(space: FileSpace, file: String, from: java.io.File, replace: String?, now: Long = System.currentTimeMillis()): String? = try {
        val written = aside(space, file, now, from)
        if (written != null && replace != null && replace != written) {
            val before = listOf(DataKind.Backups.dir, replace)
            if (SaveCheck.possible(SrmSync.savePath(file), from.length()) || SaveCheck.look(space, before) == SaveCheck.Answer.Damaged) space.delete(before)
        }
        written ?: replace ?: ""
    } catch (e: Exception) {
        JLog.e(TAG, "can't keep $file aside: $e"); null
    }

    /** [file]'s save (or [from], a working copy in files/saves) as a new backup; its name, or null when the newest is the same. */
    private fun aside(space: FileSpace, file: String, now: Long, from: java.io.File?, taken: Set<String> = emptySet(), kept: Boolean = false): String? {
        val ending = SAVE_ENDINGS.first { file.endsWith(it) }
        // A Transfer Pak copy ("transferpak/<game>.srm") as "<game> (Transfer Pak) <stamp>.srm": a Game Boy name can be an N64
        // game's (Perfect Dark (USA)), and that game's Restore a backup, keep-N and Daily read "<its name> <stamp>".
        val saveName = if (file.startsWith(com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR + "/"))
            file.substringAfterLast('/').removeSuffix(ending) + " (Transfer Pak)" else file.removeSuffix(ending)
        // An optional per-start backup may skip absent files. Here a caller is about
        // to replace or delete this particular copy. A failed open must block it.
        val read: () -> InputStream = {
            if (from != null) from.inputStream()
            else space.openRead(SrmSync.savePath(file)) ?: throw java.io.IOException("save unavailable")
        }
        val mark = if (kept) BackupRules.KEPT else ""
        val most = if (kept) KEPT else Int.MAX_VALUE
        return when (ending) {
            ".srm", ".gb.sav" -> backUpPlain(space, saveName, file, mark + ending, BackupWhen.OnStart, most, now, read, from, taken)
            else -> backUpDisk(space, saveName, file, BackupWhen.OnStart, most, now, read, from = from, taken = taken, mark = mark)
        }
    }

    /** [file] ("<save name>.srm", or a Transfer Pak copy) copied as it is to "<save name> <stamp>[ext]". Throws when it can't be. */
    private fun backUpPlain(space: FileSpace, saveName: String, file: String, ext: String, mode: BackupWhen, keep: Int, now: Long,
                            read: () -> InputStream? = { openSave(space, file) }, from: java.io.File? = null, taken: Set<String> = emptySet()): String? {
        val bytes = read()?.use { it.readBytes() } ?: return null
        val whole = checkRead(space, file, from, SaveCheck.Sum.of(bytes))
        val mine = BackupRules.backupsOf(saveName, backupNames(space), ext)
        val newest = mine.lastOrNull()
        val same = newest != null && space.openRead(listOf(DataKind.Backups.dir, newest))?.use { it.readBytes() }?.contentEquals(bytes) == true
        if (newest != null && (same || !BackupRules.due(mode, BackupRules.stampOf(saveName, newest, ext), now))) return null
        return put(space, saveName, mine, if (whole) keep else Int.MAX_VALUE, now, ext, taken) { it.write(bytes) }.also { JLog.i(TAG, "backed up $file as $it (${bytes.size} bytes)") }
    }

    /** [file] is "<save name>.ndd.disk_save" (or .d64): zipped into "<save name> <stamp>.ndd.disk_save.zip". Throws when it can't be. */
    private fun backUpDisk(space: FileSpace, saveName: String, file: String, mode: BackupWhen, keep: Int, now: Long,
                           read: () -> InputStream? = { openSave(space, file) }, verifyDisk: Boolean = true, from: java.io.File? = null, taken: Set<String> = emptySet(), mark: String = ""): String? {
        val sum = read()?.use { DiskZip.sum(it) } ?: return null
        val whole = checkRead(space, file, from, SaveCheck.Sum(sum.second, sum.first))
        val ext = mark + file.removePrefix(saveName) + ".zip"
        val mine = BackupRules.backupsOf(saveName, backupNames(space), ext)
        val newest = mine.lastOrNull()
        // Keep the header-only fast path for routine launches. Delete, Restore and
        // keep-aside must be able to decompress the actual payload before trusting it.
        val same = newest != null && space.openRead(listOf(DataKind.Backups.dir, newest))?.use {
            if (verifyDisk) DiskZip.matches(it, file, sum) else DiskZip.sumOf(it) == sum
        } == true
        if (newest != null && (same || !BackupRules.due(mode, BackupRules.stampOf(saveName, newest, ext), now))) return null
        val t0 = System.nanoTime()
        val name = put(space, saveName, mine, if (whole) keep else Int.MAX_VALUE, now, ext, taken) { out ->
            read()?.use { DiskZip.write(it, out, file, sum, now) } ?: throw IOException("$file went away")
        }
        JLog.i(TAG, "backed up $file as $name (${sum.second} bytes, ${(System.nanoTime() - t0) / 1_000_000} ms)")
        return name
    }

    // A provider can return EOF without an exception. Reading our backup back
    // only verifies the bytes we received. Compare with the original as well. False for a damaged
    // save: it's backed up as it is, and no older backup goes for it.
    private fun checkRead(space: FileSpace, file: String, from: java.io.File?, read: SaveCheck.Sum): Boolean {
        val path = SrmSync.savePath(file)
        if (from != null) {
            if (from.length().let { it > 0 && it != read.length }) throw IOException("incomplete save read")
            return SaveCheck.possible(path, read.length)
        }
        val answer = SaveCheck.judge(space, path, read)
        if (answer == SaveCheck.Answer.Unknown) throw IOException("incomplete save read")
        return answer == SaveCheck.Answer.Whole
    }

    private fun openSave(space: FileSpace, file: String): InputStream? {
        val path = listOf(DataKind.Saves.dir, file)
        val input = space.openRead(path)
        if (input == null && space.exists(path)) throw IOException("cannot read existing save $file")
        return input
    }

    private fun backupNames(space: FileSpace) = space.list(listOf(DataKind.Backups.dir)).filter { !it.isDir }.map { it.name }

    /** Writes a new backup through "<name>.part", then drops the oldest past [keep]. Its name. */
    private fun put(space: FileSpace, saveName: String, mine: List<String>, keep: Int, now: Long, ext: String, taken: Set<String>, write: (java.io.OutputStream) -> Unit): String {
        if (!space.exists(listOf(DataKind.Backups.dir, DataKind.NO_MEDIA))) space.openWrite(listOf(DataKind.Backups.dir, DataKind.NO_MEDIA)).close()
        val name = BackupRules.freeName(saveName, now, mine.toSet() + taken, ext)
        val part = listOf(DataKind.Backups.dir, "$name.${java.util.UUID.randomUUID()}.part")
        val final = listOf(DataKind.Backups.dir, name)
        val expected = java.security.MessageDigest.getInstance("SHA-256")
        var published = false
        try {
            java.security.DigestOutputStream(space.openWrite(part), expected).use(write)
            if (space.exists(final) || !space.rename(part, name)) throw IOException("can't put $name in place")
            published = true
            // A provider can accept the write and still publish a short file. Check the
            // actual final bytes (including ZIP trailer) before pruning or allowing a restore.
            val actual = java.security.MessageDigest.getInstance("SHA-256")
            val input = space.openRead(final) ?: throw IOException("cannot verify $name")
            input.use {
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    actual.update(buf, 0, n)
                }
            }
            if (!actual.digest().contentEquals(expected.digest())) throw IOException("incomplete backup $name")
        } catch (e: Exception) {
            // Keep an unverified ZIP out of the next run's header-only duplicate check.
            runCatching { space.delete(if (published) final else part) }
            throw e
        }
        for (old in BackupRules.toRemove(mine + name, keep)) space.delete(listOf(DataKind.Backups.dir, old))
        return name
    }
}

/** A disk save's zip: one entry, its CRC-32 and size also in a local-header extra field (id "J6") that [sumOf] reads back. */
object DiskZip {
    private const val ID = 0x364A

    /** (CRC-32, size) of a whole stream. */
    fun sum(input: InputStream): Pair<Long, Long> {
        val crc = CRC32(); val buf = ByteArray(1 shl 20); var size = 0L
        while (true) { val n = input.read(buf); if (n < 0) break; crc.update(buf, 0, n); size += n }
        return crc.value to size
    }

    fun extra(sum: Pair<Long, Long>): ByteArray {
        val b = ByteArray(16)
        fun le(at: Int, v: Long, bytes: Int) { for (i in 0 until bytes) b[at + i] = (v ushr (8 * i)).toByte() }
        le(0, ID.toLong(), 2); le(2, 12, 2); le(4, sum.first, 4); le(8, sum.second, 8)
        return b
    }

    /** The (CRC-32, size) a zip written by [write] carries, or null (another zip, damaged). */
    fun sumOf(zip: InputStream): Pair<Long, Long>? = try {
        val x = ZipInputStream(zip).nextEntry?.extra
        parse(x)
    } catch (e: IOException) { null }

    internal fun matches(input: InputStream, file: String, expected: Pair<Long, Long>): Boolean = try {
        ZipInputStream(input.buffered()).use { zip ->
            val entry = zip.nextEntry ?: return false
            entry.name == file && parse(entry.extra) == expected && sum(zip) == expected && zip.nextEntry == null
        }
    } catch (e: IOException) { false }

    /** Whether [zip] holds one file, whole (the archive's own CRC, and [write]'s sum when it has one). */
    internal fun whole(zip: InputStream): Boolean = try {
        ZipInputStream(zip.buffered()).use { z ->
            val entry = z.nextEntry ?: return false
            val held = sum(z)
            val noted = parse(entry.extra)
            held.second > 0 && (noted == null || noted == held) && z.nextEntry == null
        }
    } catch (e: IOException) { false }

    fun parse(x: ByteArray?): Pair<Long, Long>? {
        if (x == null) return null
        fun le(at: Int, bytes: Int): Long { var v = 0L; for (i in 0 until bytes) v = v or ((x[at + i].toLong() and 0xFF) shl (8 * i)); return v }
        var at = 0
        while (at + 4 <= x.size) {
            val id = le(at, 2).toInt(); val len = le(at + 2, 2).toInt()
            if (id == ID && len == 12 && at + 16 <= x.size) return le(at + 4, 4) to le(at + 8, 8)
            at += 4 + len
        }
        return null
    }

    /** Zips [input] (whose CRC and size are [sum]) into [out] as [entryName]; fast compression (a 64.9 MB disk at game start). */
    fun write(input: InputStream, out: java.io.OutputStream, entryName: String, sum: Pair<Long, Long>, now: Long) {
        // Closing the zip closes [out] too (the caller closes it again, harmlessly) and frees the deflater.
        ZipOutputStream(out.buffered(1 shl 16)).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(entryName).apply { extra = extra(sum); time = now })
            val crc = CRC32(); val buf = ByteArray(1 shl 20); var size = 0L
            while (true) { val n = input.read(buf); if (n < 0) break; zip.write(buf, 0, n); crc.update(buf, 0, n); size += n }
            if (crc.value to size != sum) throw IOException("$entryName changed while it was zipped")
            zip.closeEntry()
        }
    }
}

/** The naming and keeping rules, apart from files (SaveBackupsTest). [ext] is ".srm" or a disk save's ".ndd.disk_save.zip". */
object BackupRules {
    /** Before the ending of a backup Save sync kept ([SaveBackups.keepSynced]): a list of its own. */
    const val KEPT = " kept"

    private fun stampFormat() = SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US)
    private val STAMP = Regex("""\d{4}-\d{2}-\d{2} \d{4}(-\d+)?""")

    /** [saveName]'s backups among [names], oldest first ("Mario Kart 64 ..." isn't one of "Mario"'s: the stamp must follow at once). */
    fun backupsOf(saveName: String, names: List<String>, ext: String = ".srm"): List<String> =
        names.filter { n -> n.startsWith("$saveName ") && n.endsWith(ext) && STAMP.matches(n.removePrefix("$saveName ").removeSuffix(ext)) }
            .sortedWith(compareBy({ it.removePrefix("$saveName ").substring(0, 15) }, { it.removeSuffix(ext).substringAfterLast('-', "0").toIntOrNull() ?: 0 }))

    /** When a backup was taken (to the minute), from its name. */
    fun stampOf(saveName: String, name: String, ext: String = ".srm"): Long =
        try { stampFormat().parse(name.removePrefix("$saveName ").substring(0, 15))?.time ?: 0L } catch (e: Exception) { 0L }

    /** On start: whenever the save changed. Daily: also not on the same day as the newest copy. */
    fun due(mode: BackupWhen, newestAt: Long, now: Long): Boolean = when (mode) {
        BackupWhen.Off -> false
        BackupWhen.OnStart -> true
        BackupWhen.Daily -> SimpleDateFormat("yyyyMMdd", Locale.US).let { it.format(Date(newestAt)) != it.format(Date(now)) }
    }

    /** "<save name> <stamp><ext>", or "-2", "-3" ... when that minute already has one. */
    fun freeName(saveName: String, now: Long, taken: Set<String>, ext: String = ".srm"): String {
        val base = "$saveName ${stampFormat().format(Date(now))}"
        // Rotation can leave only -2 or -3. Reusing a hole would sort
        // today's latest copy before the older one and recycle a selected name.
        val suffix = taken.asSequence().filter { it.startsWith("$base-") && it.endsWith(ext) }
            .mapNotNull { it.removePrefix("$base-").removeSuffix(ext).toIntOrNull() }
            .maxOrNull()
        if (suffix == null && "$base$ext" !in taken) return "$base$ext"
        if (suffix == Int.MAX_VALUE) throw IOException("backup suffix exhausted")
        val n = maxOf(suffix ?: 1, 1) + 1
        return "$base-$n$ext"
    }

    /** The oldest ones past [keep] ([sorted] oldest first). */
    fun toRemove(sorted: List<String>, keep: Int): List<String> = if (sorted.size <= keep) emptyList() else sorted.take(sorted.size - keep)
}
