package com.joeysretro.joey64.video

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.ContextWords
import com.joeysretro.joey64.launcher.text.Words
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.joeysretro.joey64.JLog
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * GPU drivers added by the user (queue 5k, approved mockup drivers5k 2026-11-28): a zip in the AdrenoTools format
 * (meta.json + the driver's .so) picked with Android's file picker, checked, and copied into
 * `files/gpu_driver/user/<key>/` with an `info.json` (where it came from, when, the .so's md5). Settings › Video ›
 * GPU driver stores one as "user:<key>"; the game screen loads it like a bundled driver, with the same check that
 * it loads and can run parallel-RDP. Adreno and Mali (Joey 2026-12-08: "Yes, open it on Mali"; Mali has its own
 * drivers, malisx2 and PanVK); the picker's row is greyed on other GPUs.
 */
data class UserDriver(
    val key: String,
    val name: String,
    val version: String,
    val author: String,
    val minApi: Int,
    val library: String,
    val from: String,
    val addedAt: Long,
    val md5: String,
    val dir: File,
) {
    val value get() = PREFIX + key
    val lib get() = File(dir, library)
    /** The line under its name: "Mesa 26.0.0 · Android 11 and up". */
    fun line(words: Words) = listOfNotNull(version.ifEmpty { null }, UserDrivers.needs(words, minApi)).joinToString(" · ")

    companion object { const val PREFIX = "user:" }
}

object UserDrivers {
    private const val TAG = "Joey64Drivers"
    /** Bigger than any GPU driver zip seen (Turnip 2-10 MB, Qualcomm's 20-40 MB). */
    const val MAX_ZIP = 64L shl 20
    /** What the files in a zip may unpack to at most (a zip that claims little and unpacks a lot). */
    private const val MAX_UNPACKED = 256L shl 20

    /** The drivers added, for [VideoChoices.driver]'s list; [load] fills it. */
    @Volatile var listed: List<UserDriver> = emptyList()

    fun dir(context: Context) = File(context.filesDir, "gpu_driver/user")

    /** The Google Play build has no Add a driver (Joey 2026-12-07: Play doesn't allow code from outside Play, and
     *  Joey64 gets its own driver): no user driver is listed, loaded or added there. */
    val allowed: Boolean get() = !com.joeysretro.joey64.BuildConfig.PLAY

    fun load(context: Context): List<UserDriver> {
        if (!allowed) { listed = emptyList(); return emptyList() }
        val out = dir(context).listFiles { f -> f.isDirectory && !f.name.startsWith(".") }?.mapNotNull { read(it) }
            ?.sortedBy { it.addedAt } ?: emptyList()
        listed = out
        return out
    }

    fun byValue(context: Context, value: String?): UserDriver? {
        if (!allowed || value == null || !value.startsWith(UserDriver.PREFIX)) return null
        return read(File(dir(context), value.removePrefix(UserDriver.PREFIX)))
    }

    private fun read(d: File): UserDriver? = try {
        val meta = JSONObject(File(d, "meta.json").readText())
        val info = JSONObject(File(d, "info.json").readText())
        var lib = meta.optString("libraryName")
        // One added before the rename in [check] existed: moved once, the same way.
        if (clashes(lib) && File(d, lib).isFile && !File(d, RENAMED).exists() && File(d, lib).renameTo(File(d, RENAMED))) {
            // meta.json through a new file and a rename, so another reader never gets half of it (0.2.11 audit low)
            val tmp = File(d, "meta.json.new")
            tmp.writeText(meta.put("libraryName", RENAMED).put("originalLibraryName", lib).toString())
            tmp.renameTo(File(d, "meta.json"))
            JLog.i(TAG, "user driver ${d.name}: $lib kept as $RENAMED (a system driver's name)")
            lib = RENAMED
        } else if (clashes(lib) && !File(d, lib).isFile && File(d, RENAMED).isFile) {
            // Another reader (the game screen's process and the launcher's) moved it a moment ago and hasn't written
            // meta.json yet: the moved file is this driver's (0.2.11 audit low: it read as gone for that look).
            lib = RENAMED
        }
        if (lib.isEmpty() || !File(d, lib).isFile) null
        else UserDriver(d.name, meta.optString("name").ifEmpty { info.optString("from") }, meta.optString("driverVersion"),
            meta.optString("author"), meta.optInt("minApi", 0), lib, info.optString("from"), info.optLong("addedAt"), info.optString("md5"), d)
    } catch (e: Exception) { null }

    /** "Android 11 and up" for a meta.json minApi, or null when it doesn't say. */
    fun needs(words: Words, minApi: Int): String? = if (minApi <= 0) null else words.get(R.string.driver_check_needs, android(minApi))

    fun android(api: Int): String = when (api) {
        in 0..25 -> "7"; 26 -> "8"; 27 -> "8.1"; 28 -> "9"; 29 -> "10"; 30 -> "11"; 31, 32 -> "12"; 33 -> "13"; 34 -> "14"
        35 -> "15"; 36 -> "16"; else -> "${api - 20}"
    }

    /** Why a zip wasn't taken: the card's line (approved words, mockup screens 4-5). */
    sealed class Result {
        data class Added(val d: UserDriver) : Result()
        data class Already(val d: UserDriver) : Result()
        data class Bad(val file: String, val why: String) : Result()
    }

    /** Reads the picked [uri] once (no access kept), checks it and copies it in. Not on the main thread. */
    fun add(context: Context, uri: Uri, sdk: Int = android.os.Build.VERSION.SDK_INT): Result {
        val words = ContextWords(context)
        if (!allowed) return Result.Bad(uri.lastPathSegment ?: "", words.get(R.string.driver_check_unreadable))
        val cr = context.contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: words.get(R.string.driver_check_the_file)
        var size = -1L
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        } catch (e: Exception) { JLog.w(TAG, "user driver: can't read the file's name: $e") }
        val root = dir(context)
        // Each add unpacks into its own folder (audit 0.2.9 low: two adds at once shared one ".incoming" and deleted each
        // other's files); ones left by an add that never finished (the process ended) go once they're an hour old.
        root.listFiles { f -> f.name.startsWith(".incoming") && System.currentTimeMillis() - f.lastModified() > 3_600_000L }
            ?.forEach { it.deleteRecursively() }
        val tmp = File(root, ".incoming-${System.nanoTime()}")
        tmp.deleteRecursively()
        val r = try {
            cr.openInputStream(uri)?.use { check(words, name, size, it, tmp, sdk) } ?: Result.Bad(name, words.get(R.string.driver_check_unreadable))
        } catch (e: Exception) {
            JLog.w(TAG, "user driver: $name: $e"); Result.Bad(name, words.get(R.string.driver_check_meta_unreadable))
        }
        if (r !is Ok) { tmp.deleteRecursively(); return (r as? Result) ?: Result.Bad(name, words.get(R.string.driver_check_unreadable)) }
        load(context).firstOrNull { it.md5 == r.md5 }?.let { tmp.deleteRecursively(); return Result.Already(it) }
        File(tmp, "info.json").writeText(JSONObject().put("from", name).put("addedAt", System.currentTimeMillis()).put("md5", r.md5)
            .apply { vendor(context)?.let { put("vendor", it) } }.toString())
        val dst = File(root, r.md5.take(10))
        dst.deleteRecursively()
        if (!tmp.renameTo(dst)) { tmp.deleteRecursively(); return Result.Bad(name, words.get(R.string.driver_check_not_copied)) }
        val d = read(dst) ?: return Result.Bad(name, words.get(R.string.driver_check_meta_unreadable))
        load(context)
        DriverMirror.syncSoon(context)
        JLog.i(TAG, "user driver added: ${d.name} ${d.version} (${d.library}, md5 ${d.md5}) from $name")
        return Result.Added(d)
    }

    private data class Ok(val md5: String)

    /** The checks, in the order the card names them; unpacks into [tmp]. Returns [Ok] or a [Result.Bad]. */
    internal fun check(words: Words, name: String, size: Long, input: java.io.InputStream, tmp: File, sdk: Int): Any {
        if (!name.endsWith(".zip", ignoreCase = true)) return Result.Bad(name, words.get(R.string.driver_check_not_zip, name))
        if (size > MAX_ZIP) return Result.Bad(name, words.get(R.string.driver_check_too_big))
        tmp.mkdirs()
        var total = 0L
        val buf = ByteArray(1 shl 16)
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name
                if (unsafe(n)) return Result.Bad(name, words.get(R.string.driver_check_outside))
                // Only the zip's top level: the driver's .so files and meta.json sit there in AdrenoTools zips.
                if (e.isDirectory || '/' in n) continue
                File(tmp, n).outputStream().use { o ->
                    while (true) {
                        val k = z.read(buf); if (k < 0) break
                        total += k
                        if (total > MAX_UNPACKED) return Result.Bad(name, words.get(R.string.driver_check_unpacks_too_big))
                        o.write(buf, 0, k)
                    }
                }
            }
        }
        val metaFile = File(tmp, "meta.json")
        if (!metaFile.isFile) return Result.Bad(name, words.get(R.string.driver_check_no_meta, name))
        val meta = try { JSONObject(metaFile.readText()) } catch (e: Exception) { return Result.Bad(name, words.get(R.string.driver_check_meta_unreadable)) }
        val lib = meta.optString("libraryName")
        if (lib.isEmpty()) return Result.Bad(name, words.get(R.string.driver_check_meta_unreadable))
        if (unsafe(lib) || '/' in lib || !File(tmp, lib).isFile) return Result.Bad(name, words.get(R.string.driver_check_lib_missing, lib))
        val minApi = meta.optInt("minApi", 0)
        if (minApi > sdk) return Result.Bad(name, words.get(R.string.driver_check_needs_android, android(minApi), minApi, android(sdk)))
        // A library with a system driver's file name (Qualcomm's own packs ship vulkan.adreno.so) gets the system driver
        // back from the linker, so the "user driver" was the phone's own (RG 55G1 2026-11-23, K11MCH1 v819.1: as
        // vulkan.adreno.so Granite saw 512.615.91, the system's; as vulkan.k819.so it loaded 512.819.1). Kept under
        // [RENAMED] with meta.json pointing there; its helper libraries keep their names (the driver asks for them by name).
        var used = lib
        if (clashes(lib)) {
            if (File(tmp, RENAMED).exists()) return Result.Bad(name, words.get(R.string.driver_check_lib_missing, lib))
            if (!File(tmp, lib).renameTo(File(tmp, RENAMED))) return Result.Bad(name, words.get(R.string.driver_check_not_copied))
            metaFile.writeText(meta.put("libraryName", RENAMED).put("originalLibraryName", lib).toString())
            used = RENAMED
        }
        return Ok(md5(File(tmp, used)))
    }

    /** What a library named like a system driver is kept as ([clashes]). */
    internal const val RENAMED = "vulkan.joey64user.so"

    /** File names Android's Vulkan loader gives system drivers: a copy under one of these loads the system driver. */
    internal fun clashes(lib: String) = lib != RENAMED && lib.equals("libvulkan.so", ignoreCase = true) ||
        lib != RENAMED && Regex("""vulkan\.[A-Za-z0-9_-]+\.so""", RegexOption.IGNORE_CASE).matches(lib)

    /** A name that would land outside the driver's folder. */
    internal fun unsafe(n: String) = n.startsWith("/") || n.startsWith("\\") || '\\' in n || n.split('/').any { it == ".." } || ':' in n

    private fun md5(f: File): String {
        val md = MessageDigest.getInstance("MD5")
        f.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; md.update(b, 0, k) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Deletes Joey64's copy (card 2's Remove); All games and each game set to it go back to Auto. */
    fun remove(context: Context, d: UserDriver) {
        d.dir.deleteRecursively()
        DriverMirror.removed(context, d.dir.name)
        val store = VideoStore(context)
        val all = store.all()
        if (all[VideoKey.Driver] == d.value) store.saveAll(all - VideoKey.Driver)
        for (g in store.gamesWithOwn()) {
            val m = store.game(g) ?: continue
            if (m[VideoKey.Driver] == d.value) store.saveGame(g, m + (VideoKey.Driver to "auto"))
        }
        load(context)
        JLog.i(TAG, "user driver removed: ${d.name} ${d.version}")
    }

    /** This device's GPU vendor for added drivers, "adreno" or "mali"; null when not known yet or another. */
    fun vendor(context: Context): String? {
        val key = context.getSharedPreferences("device", Context.MODE_PRIVATE).getString("gpu_family", null)
            ?: try { File("/sys/class/kgsl/kgsl-3d0/gpu_model").takeIf { it.exists() }?.let { "adreno" } } catch (e: Exception) { null }
            ?: return null
        return when { key.startsWith("adreno") -> "adreno"; key.startsWith("mali") -> "mali"; else -> null }
    }

    /** Whether this device can add one (Adreno or Mali; true when the GPU isn't known yet). [gpu] names another GPU for the greyed line. */
    fun adreno(context: Context): Pair<Boolean, String?> {
        val words = ContextWords(context)
        val key = context.getSharedPreferences("device", Context.MODE_PRIVATE).getString("gpu_family", null)
            ?: try { File("/sys/class/kgsl/kgsl-3d0/gpu_model").takeIf { it.exists() }?.let { "adreno" } } catch (e: Exception) { null }
            ?: return true to null
        if (key.startsWith("adreno") || key.startsWith("mali")) return true to null
        val gpu = Regex("""mali(\d+)""").find(key)?.let { words.get(R.string.driver_check_mali_g, it.groupValues[1]) } ?: if (key.startsWith("mali")) words.get(R.string.driver_check_mali) else null
        return false to gpu
    }
}
