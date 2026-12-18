package com.joeysretro.joey64.saves

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Settings in a picked data folder (Settings › Saves › Data folder, 2026-11-07: "Move settings
 * too"). Joey64 keeps reading its settings from its own storage, which is read before anything else
 * and is there even when the folder isn't (permission taken back, card out); the folder gets a copy,
 * `settings/Joey64 settings.zip`: the Settings part of a backup ([AppBackup]) without the cheats,
 * which are in the folder already.
 *
 *  - [sync] when the launcher comes up: a copy in the folder that isn't the one Joey64 last wrote or
 *    read (the folder came from another device, or was put back from a copy) is brought in first,
 *    then Joey64's own settings go out if they changed.
 *  - [pushSoon] when the launcher goes away, so changes made in Settings, a game's pause menu or its
 *    hotkeys reach the folder.
 *  - [moved] after the data folder moves: Joey64's settings go to the new folder, over any there.
 *
 * A copy is written only when its bytes changed (entry times are fixed, so the same settings give
 * the same file). Nothing happens with Joey64's own storage as the data folder.
 */
object SettingsMirror {
    private const val TAG = "Joey64SettingsMirror"
    const val DIR = "settings"
    const val FILE = "Joey64 settings.zip"
    private const val PREFS = "settings_mirror"
    // The last copy brought in or put out, by contentSha ("sha", the whole file's hash, until 0.2.16).
    private const val KEY = "csha"
    private const val OLD_KEY = "sha"
    /** Every entry's time and the manifest's made_at, so the same settings give the same bytes. */
    private const val FIXED_TIME = 1_577_836_800_000L

    private val lock = Mutex()

    /** Counts first-run bring-ins ([moved]): the library lists changed under the launcher, which reads them again. */
    val broughtIn = kotlinx.coroutines.flow.MutableStateFlow(0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val PATH = listOf(DIR, FILE)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun sha(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * The copy's contents without its manifest: the manifest names the device that wrote it ([AppBackup.deviceModel]),
     * so two models sharing a data folder would otherwise never write the same bytes, and each launcher start brought
     * the other's copy in (over a change not yet pushed) and wrote its own back. Entries in order, name and bytes.
     */
    internal fun contentSha(bytes: ByteArray): String = contentSha(bytes.inputStream())

    internal fun contentSha(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32 * 1024)
        java.util.zip.ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == AppBackup.MANIFEST) continue
                md.update(e.name.toByteArray()); md.update(0)
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    md.update(buffer, 0, n)
                }
                md.update(0)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Kept with [KEY]: the settings files ("files/<path>") in the copy last brought in or put out, one a line. */
    private const val FILES_KEY = "files"

    /** Files only this device's state: never removed because another device's copy lacks them. */
    private val DEVICE_ONLY = setOf("seen.txt", "toggleface.done", "failed.json", "holes.json")

    // Mirror history is persisted one path per line. Validate both incoming archive
    // entries and previously saved names before they can authorize a removal.
    private fun mirrorEntry(name: String): Boolean {
        if (!name.startsWith("files/") || name.any { it.isISOControl() || it == '\\' }) return false
        val path = name.removePrefix("files/")
        if (path.split('/').any { it.isEmpty() || it == "." || it == ".." }) return false
        return AppBackup.settingsFile(path)
    }

    /** The settings files a copy holds, as its "files/<path>" entry names. */
    internal fun settingsEntries(bytes: ByteArray): Set<String> = settingsEntries(bytes.inputStream())

    internal fun settingsEntries(input: InputStream): Set<String> {
        val out = HashSet<String>()
        java.util.zip.ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (!e.isDirectory && mirrorEntry(e.name)) out += e.name
            }
        }
        return out
    }

    /**
     * Settings files to remove here when a copy comes in: those the last copy seen had and the new one hasn't (removed
     * on the other device: a game's own settings reset, a profile or preset deleted). A file made here since then was
     * in neither, so it stays; device-only files ([DEVICE_ONLY]) always stay. [before] null (nothing noted yet: the
     * first copy after an update or a folder move) removes nothing.
     */
    internal fun removedSince(before: Set<String>?, now: Set<String>): List<String> =
        if (before == null) emptyList()
        else (before - now).filter { mirrorEntry(it) && it.substringAfterLast('/') !in DEVICE_ONLY }.sorted()

    private fun noteFiles(context: Context, sha: String, bytes: ByteArray) = noteFiles(context, sha, settingsEntries(bytes))

    private fun noteFiles(context: Context, sha: String, entries: Set<String>) {
        prefs(context).edit().putString(KEY, sha).putString(FILES_KEY, entries.joinToString("\n")).commit()
    }

    private fun notedFiles(context: Context): Set<String>? =
        prefs(context).getString(FILES_KEY, null)?.split('\n')?.filter { it.isNotEmpty() }?.toSet()

    /**
     * Brings a changed copy in, then puts Joey64's own out when it changed. [onPulled] runs (on this
     * worker) when a copy came in, so screens that read the settings once can read them again.
     */
    fun sync(context: Context, onPulled: () -> Unit = {}) {
        val app = context.applicationContext
        scope.launch { lock.withLock { val got = pull(app); push(app); if (got) onPulled() } }
    }

    fun pushSoon(context: Context) {
        val app = context.applicationContext
        scope.launch { lock.withLock { push(app) } }
    }

    /**
     * The data folder moved from [oldTree] (null: Joey64's own): the copy goes to the new folder and
     * the old folder's copy is removed. Blocking: called from the move's own background work.
     */
    suspend fun moved(context: Context, oldTree: String?) = lock.withLock {
        prefs(context).edit().remove(KEY).remove(OLD_KEY).remove(FILES_KEY).commit()
        if (oldTree != null && oldTree != DataFolders.treeUri(context)) try {
            val old = com.joeysretro.joey64.launcher.storage.DataFolder.of(context, oldTree).space
            old.delete(PATH)
            if (old.list(listOf(DIR)).isEmpty()) old.delete(listOf(DIR))
        } catch (e: Exception) { JLog.e(TAG, "can't remove the old folder's copy: $e") }
        // A fresh install (still in first-run setup) picking a folder that has a copy (Joey64 used it before: a
        // reinstall, or a new device) takes that copy's settings and library lists in, instead of setting it aside for
        // its own defaults (2026-12-07; the Fold 8 reinstall came back with defaults).
        val fresh = try { !com.joeysretro.joey64.launcher.settings.SettingsStore(context).settings.first().setupDone } catch (e: Exception) { false }
        if (fresh && pull(context)) {
            JLog.i(TAG, "first run: the folder's settings and library lists brought in")
            broughtIn.value++
            return@withLock
        }
        keepAside(context)
        push(context)
    }

    /**
     * A whole copy the new folder already has (another device's, or one from before a reinstall) that isn't
     * this device's goes beside it as "Joey64 settings (kept <date>).zip" before this device's is written
     * (code audit 4, B-M3: the move wrote over it, on a first run with the defaults). Restore a backup reads it.
     */
    private suspend fun keepAside(context: Context) {
        val folder = DataFolders.current(context)
        if (folder.isInternal) return
        try {
            val bytes = folder.space.openRead(PATH)?.use { it.readBytes() } ?: return
            val out = ByteArrayOutputStream()
            AppBackup.write(context, folder.space, setOf(BackupPart.Settings), out, withCheats = false, madeAt = FIXED_TIME)
            if (contentSha(bytes) == contentSha(out.toByteArray())) return
            if (!AppBackup.readsWhole(bytes)) { JLog.e(TAG, "the new folder's settings copy is damaged, replaced"); return }
            val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HHmm", java.util.Locale.US).format(java.util.Date())
            var name = "Joey64 settings (kept $stamp).zip"
            var n = 2
            while (folder.space.exists(listOf(DIR, name))) name = "Joey64 settings (kept $stamp, ${n++}).zip"
            if (!com.joeysretro.joey64.launcher.storage.FileCopy.writeChecked(bytes.inputStream(), folder.space, listOf(DIR, name)))
                throw java.io.IOException("can't write $name")
            JLog.i(TAG, "the new folder had its own settings copy: kept as $name")
        } catch (e: Exception) {
            JLog.e(TAG, "can't keep the new folder's settings copy aside: $e")
        }
    }

    private suspend fun pull(context: Context): Boolean {
        val folder = DataFolders.current(context)
        if (folder.isInternal) return false
        return try {
            val bytes = folder.space.openRead(PATH)?.use { it.readBytes() } ?: return false
            val sha = contentSha(bytes)
            // Updated from 0.2.15 (the whole file's hash under "sha"): the copy last seen is noted by its contents, not brought in again.
            val p = prefs(context)
            if (p.getString(KEY, null) == null && p.getString(OLD_KEY, null) == sha(bytes)) { p.edit().remove(OLD_KEY).commit(); noteFiles(context, sha, bytes); return false }
            if (sha == prefs(context).getString(KEY, null)) return false
            if (!AppBackup.readsWhole(bytes)) { JLog.e(TAG, "the data folder's settings copy is damaged, not brought in"); return false }
            val before = notedFiles(context)
            val n = AppBackup.restore(context, folder.space, setOf(BackupPart.Settings), bytes.inputStream())
            // Restore only writes files: what the other device removed goes here too (settings audit M1, 2026-12-14).
            // Only the mirror does this; Restore a backup never removes anything.
            val gone = removedSince(before, settingsEntries(bytes))
            var removed = 0
            for (e in gone) if (java.io.File(context.filesDir, e.removePrefix("files/")).delete()) removed++
            noteFiles(context, sha, bytes)
            JLog.i(TAG, "settings brought in from the data folder: $n files" + if (removed > 0) ", $removed removed there gone here too" else "")
            true
        } catch (e: Exception) {
            JLog.e(TAG, "can't bring the data folder's settings in: $e")
            false
        }
    }

    private suspend fun push(context: Context) {
        val folder = DataFolders.current(context)
        if (folder.isInternal) return
        try {
            // Presets and their images can dwarf the rest of the settings. Keep a stable
            // snapshot for readback and rename without holding two full zip buffers in RAM.
            val snapshot = File.createTempFile("settings-", ".zip", context.cacheDir)
            try {
                snapshot.outputStream().buffered().use { out ->
                    AppBackup.write(context, folder.space, setOf(BackupPart.Settings), out, withCheats = false, madeAt = FIXED_TIME)
                }
                val sha = contentSha(snapshot.inputStream())
                if (sha == prefs(context).getString(KEY, null) && folder.space.exists(PATH)) {
                    if (notedFiles(context) == null) noteFiles(context, sha, settingsEntries(snapshot.inputStream()))
                    return
                }
                val entries = settingsEntries(snapshot.inputStream())
                val copied = snapshot.inputStream().use {
                    com.joeysretro.joey64.launcher.storage.FileCopy.writeChecked(it, folder.space, PATH)
                }
                if (!copied) throw java.io.IOException("can't write $FILE")
                noteFiles(context, sha, entries)
                JLog.i(TAG, "settings copied to the data folder (${snapshot.length()} bytes)")
            } finally {
                snapshot.delete()
            }
        } catch (e: Exception) {
            JLog.e(TAG, "can't copy the settings to the data folder: $e")
        }
    }
}
