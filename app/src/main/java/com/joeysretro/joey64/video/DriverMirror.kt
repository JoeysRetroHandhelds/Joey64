package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.FileSpace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileCopy

/**
 * GPU drivers the user added ([UserDrivers]) kept in the data folder too (2026-12-07): a reinstall,
 * or another Adreno device on the same folder, gets them back, so a game set to one ("user:<key>", which travels in the
 * settings copy) doesn't quietly run as Auto. Joey64 still loads them from `files/gpu_driver/user/<key>/` (a driver is
 * loaded from a real file); the folder holds `drivers/<key>/` with the same files, info.json written last, so a copy
 * cut off part way is never taken. Nothing to do while the data folder is Joey64's own storage. Non-Adreno devices
 * take nothing back (they can't add or use one).
 */
object DriverMirror {
    private const val TAG = "Joey64Drivers"
    private const val DIR = "drivers"
    private const val INFO = "info.json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private fun folder(context: Context): FileSpace? = DataFolders.current(context).takeIf { !it.isInternal }?.space

    /** Takes back the folder's drivers this install lacks, then copies this install's drivers the folder lacks. Blocking. */
    suspend fun sync(context: Context) = lock.withLock {
        if (!UserDrivers.allowed) return@withLock // the Google Play build: no user drivers, none taken back into app storage
        val space = folder(context) ?: return@withLock
        try {
            val there = space.list(listOf(DIR)).filter { it.isDir && !it.name.startsWith(".") }.map { it.name }.toSet()
            val root = UserDrivers.dir(context)
            var back = 0
            // Only drivers added on a GPU of this vendor (release audit 0.2.14, finding 3: since Add a driver opened on
            // Mali, a Mali device on a folder shared with an Adreno one took back its Turnip drivers, and the reverse).
            val here = UserDrivers.vendor(context)
            if (here != null) for (key in there) {
                if (File(root, key).isDirectory || !space.exists(listOf(DIR, key, INFO))) continue
                val info = try { space.openRead(listOf(DIR, key, INFO))?.use { it.readBytes().toString(Charsets.UTF_8) } } catch (e: Exception) { null }
                if (!forVendor(info, here)) continue
                if (takeBack(space, root, key, here)) back++
            }
            if (back > 0) { UserDrivers.load(context); JLog.i(TAG, "drivers: $back taken back from the data folder") }
            var out = 0
            root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.forEach { d ->
                if (d.name !in there || !space.exists(listOf(DIR, d.name, INFO))) { if (put(space, d, here)) out++ }
            }
            if (out > 0) JLog.i(TAG, "drivers: $out copied to the data folder")
        } catch (e: Exception) {
            JLog.w(TAG, "drivers: data folder copy not done ($e)")
        }
    }

    fun syncSoon(context: Context) {
        val app = context.applicationContext
        scope.launch { sync(app) }
    }

    /** A driver was removed: its copy in the data folder goes too. */
    fun removed(context: Context, key: String) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                val space = folder(app) ?: return@withLock
                try {
                    // info.json first: a removal cut off part way leaves nothing [sync] would take back.
                    space.delete(listOf(DIR, key, INFO))
                    for (e in space.list(listOf(DIR, key))) space.delete(listOf(DIR, key, e.name))
                    space.delete(listOf(DIR, key))
                } catch (e: Exception) { JLog.w(TAG, "driver $key: not removed from the data folder ($e)") }
            }
        }
    }

    /**
     * Whether a folder copy's info.json is for drivers of [here]'s vendor. One without "vendor" was added before Add a
     * driver opened on Mali (2026-12-08), when only Adreno devices could add one.
     */
    fun forVendor(infoJson: String?, here: String): Boolean {
        if (infoJson == null) return false
        val v = try { org.json.JSONObject(infoJson).optString("vendor", "") } catch (e: Exception) { return false }
        return (v.ifEmpty { "adreno" }) == here
    }

    /** [infoJson] with "vendor" set to [vendor] when it has none (copies added before it was recorded). */
    fun withVendor(infoJson: String, vendor: String?): String = try {
        val o = org.json.JSONObject(infoJson)
        if (vendor != null && !o.has("vendor")) o.put("vendor", vendor)
        o.toString()
    } catch (e: Exception) { infoJson }

    internal fun put(space: FileSpace, d: File, vendorHere: String?): Boolean {
        try {
            val base = listOf(DIR, d.name)
            val marker = base + INFO
            if (space.exists(marker)) return false
            val files = d.listFiles { f -> f.isFile && !f.name.startsWith('.') } ?: return false
            val names = files.map { it.name }.toSet()
            if (INFO !in names || "meta.json" !in names) return false
            val original = File(d, INFO).readText()
            val info = withVendor(original, vendorHere).toByteArray()
            val lib = org.json.JSONObject(File(d, "meta.json").readText()).getString("libraryName")
            if (lib !in names || lib == INFO || lib == "meta.json") return false
            val expected = org.json.JSONObject(original).getString("md5")
            val payload = File(d, lib)
            fun intact() = payload.length() > 0 && UserDrivers.md5(payload).equals(expected, ignoreCase = true)
            if (!intact()) return false
            val local = DirSpace(d)
            val entries = space.list(base).filterNot { it.name.startsWith('.') }
            if (entries.any { it.isDir || it.name !in names || it.name == INFO } ||
                entries.distinctBy { it.name }.size != entries.size) return false

            // Only resume identical files. Keep interrupted writes invisible to readers
            // and never reclaim another writer's temporary file.
            fun publish(file: File): Boolean {
                val path = base + file.name
                fun matches(target: List<String>) = if (file.name == INFO) {
                    space.openRead(target)?.use { input ->
                        info.all { input.read() == (it.toInt() and 255) } && input.read() == -1
                    } == true
                } else FileCopy.sameContent(local, listOf(file.name), space, target)
                if (space.exists(path)) return file.name != INFO && matches(path)
                val temp = base + ".${file.name}.${java.util.UUID.randomUUID()}"
                try {
                    space.openWrite(temp).use { output ->
                        if (file.name == INFO) output.write(info)
                        else file.inputStream().use { it.copyTo(output) }
                    }
                    if (!matches(temp) || space.exists(path)) return false
                    return space.rename(temp, file.name) && matches(path)
                } finally {
                    if (space.exists(temp)) space.delete(temp)
                }
            }
            for (file in files) if (file.name != INFO && !publish(file)) return false
            if (File(d, INFO).readText() != original || !intact()) return false
            return publish(File(d, INFO))
        } catch (e: Exception) {
            JLog.w(TAG, "driver ${d.name}: not copied to the data folder ($e)")
            return false
        }
    }

    internal fun takeBack(space: FileSpace, root: File, key: String, here: String): Boolean {
        if (key.isBlank() || key.startsWith('.') || '/' in key || UserDrivers.unsafe(key)) return false
        val dst = File(root, key)
        if (dst.exists()) return false
        val tmp = File(root, ".incoming-back-$key")
        tmp.deleteRecursively()
        try {
            if (!tmp.mkdirs()) return false
            val entries = space.list(listOf(DIR, key)).filterNot { it.isDir || it.name.startsWith(".") }
            val names = entries.map { it.name }.toSet()
            if (names.size != entries.size || INFO !in names || "meta.json" !in names) return false
            for (e in entries) {
                if (e.name.isBlank() || '/' in e.name || UserDrivers.unsafe(e.name)) return false
                val ins = space.openRead(listOf(DIR, key, e.name)) ?: return false
                val size = ins.use { i -> File(tmp, e.name).outputStream().use { i.copyTo(it) } }
                if (e.size > 0 && size != e.size) return false
            }
            // Once this directory exists, later syncs skip it. Validate the staged
            // files, including a provider that stopped early without an error.
            val info = File(tmp, INFO).readText()
            if (!forVendor(info, here)) return false
            val lib = org.json.JSONObject(File(tmp, "meta.json").readText()).getString("libraryName")
            if (lib !in names) return false
            val file = File(tmp, lib)
            val expected = org.json.JSONObject(info).getString("md5")
            if (file.length() == 0L || !UserDrivers.md5(file).equals(expected, ignoreCase = true)) return false
            return !dst.exists() && tmp.renameTo(dst)
        } catch (e: Exception) {
            JLog.w(TAG, "driver $key: not taken back from the data folder ($e)")
            return false
        } finally {
            if (tmp.exists()) tmp.deleteRecursively()
        }
    }
}
