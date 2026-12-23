package com.joeysretro.joey64.voice

import android.content.Context
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Hey You, Pikachu!'s speech models (approved vrudl mockup 2026-12-01): vosk's small models,
 * downloaded once from our copy on joey64-data's release (`vru/`) and unpacked to `files/system/vru/<lang>/`, where the
 * host's VRU reads the one the game needs (N64_VRU_MODEL, vru.cpp). The US and European game get English, Japan's
 * Pikachu Genki Dechu Japanese. A download is kept as `<lang>.zip.part` until it's whole, so a cancelled or broken one
 * carries on where it stopped; the whole zip must have [Model.md5] before it's unpacked.
 */
object SpeechModels {
    /** One model: [file] on joey64-data, its [md5] and [bytes]; [md5] null = not published yet (the game plays without voice). */
    data class Model(val lang: String, val name: String, val file: String, val md5: String?, val bytes: Long,
                     /** The language as shown ("English"), and with its article in a sentence ("an English"); [name] is for logs. */
                     @androidx.annotation.StringRes val label: Int = 0, @androidx.annotation.StringRes val withArticle: Int = 0) {
        /** "40 MB", as the card says it. */
        val mb: Long get() = (bytes + 500_000) / 1_000_000
    }

    val ENGLISH = Model("en", "English", "vosk-model-small-en-us-0.15.zip", "09ab50ccd62b674cbaa231b825f9c1cb", 41_205_931,
        com.joeysretro.joey64.R.string.speech_lang_english, com.joeysretro.joey64.R.string.speech_lang_english_article)
    // Issue #18 (2026-12-06): vosk-model-small-ja-0.22 as alphacephei publishes it, unchanged.
    val JAPANESE = Model("ja", "Japanese", "vosk-model-small-ja-0.22.zip", "0e3163dd62dfb0d823353718ac3cbf79", 49_704_573,
        com.joeysretro.joey64.R.string.speech_lang_japanese, com.joeysretro.joey64.R.string.speech_lang_japanese_article)

    /**
     * The model a game's header code needs: Hey You, Pikachu! (NPGE, NPGP...) English; Japan's Pikachuu Genki de Chuu
     * (NPGJ) and Densha de Go! 64 (ND6J, issue #18) Japanese, whose kana words vru.cpp splits into the model's words;
     * else null.
     */
    fun forCode(code: String?): Model? {
        if (code == null || code.length != 4) return null
        if (code.substring(1, 3) == "D6") return JAPANESE
        if (code.substring(1, 3) != "PG") return null
        return if (code[3] == 'J') JAPANESE else ENGLISH
    }

    /** Hey You, Pikachu! and Japan's: Pikachu is who listens; other games (Densha de Go! 64) say "the game". */
    fun isPikachu(code: String?) = code != null && code.length == 4 && code.substring(1, 3) == "PG"

    /** joey64-data's `vru/`; debug builds read a stand-in from `files/dev_vru_base` (a feed on the PC, adb reverse). */
    private const val BASE = "https://raw.githubusercontent.com/JoeysRetroHandhelds/joey64-data/release/vru/"

    private fun base(context: Context): String {
        if (com.joeysretro.joey64.BuildConfig.DEBUG) {
            val dev = try { File(context.filesDir, "dev_vru_base").readText().trim() } catch (e: IOException) { "" }
            if (dev.isNotEmpty()) return dev.trimEnd('/') + "/"
        }
        return BASE
    }

    private fun root(context: Context) = File(context.filesDir, "system/vru")

    /** Where [m] is unpacked: the folder vosk opens (am/, conf/, graph/, ivector/ in it). */
    fun dir(context: Context, m: Model) = File(root(context), m.lang)

    /** [m] is downloaded and unpacked (the `.ok` mark is written last); an old copy a cut-off swap left is put back first. */
    fun ready(context: Context, m: Model): Boolean {
        restoreOld(root(context), m)
        return File(dir(context, m), ".ok").isFile
    }

    /** Bytes of [m] already downloaded (a kept `.part`). */
    fun partBytes(context: Context, m: Model) = File(root(context), "${m.lang}.zip.part").let { if (it.isFile) it.length() else 0L }

    /** Why a download stopped: [why] in English for the log, [res] (with [arg]) said on the failed card. */
    class Failed(val why: String, @androidx.annotation.StringRes val res: Int, val arg: Any? = null, cause: Throwable? = null) : IOException(why, cause)

    /**
     * Downloads [m] (carrying on from a kept part), checks it and unpacks it; [progress] gets bytes so far and the whole
     * size. Blocking: call it off the main thread. Cancelling the coroutine stops it between reads and keeps the part.
     * One at a time (audit 0.2.12 app 3): a cancelled download still checking or unpacking finishes before the next
     * starts, and the next one returns at once when that left the model ready.
     */
    fun download(context: Context, m: Model, progress: (Long, Long) -> Unit, alive: () -> Boolean) = synchronized(oneAtATime) {
        if (ready(context, m)) { progress(m.bytes, m.bytes); return@synchronized }
        downloadNow(context, m, progress, alive)
    }
    private val oneAtATime = Any()

    /**
     * Options › Speech model › Download again (approved spoff mockup 2026-12-06, shot 2): a fresh copy of [m], downloaded
     * beside the one there (`fresh/`, kept as a part when cancelled) and swapped in once whole and checked; until then the
     * game keeps the old one. Blocking, one at a time with [download].
     */
    fun downloadFresh(context: Context, m: Model, progress: (Long, Long) -> Unit, alive: () -> Boolean) = synchronized(oneAtATime) {
        if (fetchFresh(root(context), base(context) + m.file, m, progress, alive))
            JLog.i(TAG, "${m.name} speech model: a fresh copy replaced the old one in ${dir(context, m)}")
    }

    /** [downloadFresh] without a Context (SpeechModelsTest): false when [alive] stopped it, the old model untouched. */
    internal fun fetchFresh(rootDir: File, url: String, m: Model, progress: (Long, Long) -> Unit, alive: () -> Boolean): Boolean {
        val stage = File(rootDir, "fresh")
        if (!fetch(stage, url, m, progress, alive)) return false
        swapFresh(rootDir, m)
        stage.deleteRecursively()
        return true
    }

    /** Never delete the installed copy to work around a failed rename. Keep a failed rollback recoverable. */
    internal fun swapFresh(rootDir: File, m: Model, move: (File, File) -> Boolean = File::renameTo) {
        val fresh = File(rootDir, "fresh/${m.lang}")
        val dst = File(rootDir, m.lang)
        val old = File(rootDir, "${m.lang}.old")
        fun failed(): Nothing = throw Failed("Couldn't unpack the speech model.", com.joeysretro.joey64.R.string.speech_failed_unpack)
        synchronized(swapping) {
            if (!File(fresh, ".ok").isFile) failed()
            if (!dst.exists() && old.exists() && !move(old, dst)) failed()
            if (old.exists() && !old.deleteRecursively()) failed()
            if (dst.exists() && !move(dst, old)) failed()
            try {
                if (!move(fresh, dst)) failed()
            } finally {
                if (!dst.exists() && old.exists()) move(old, dst)
            }
            old.deleteRecursively()
        }
    }

    /** Held while [fetchFresh] swaps the folders and while [restoreOld] looks, so neither sees the other half done. */
    private val swapping = Any()

    /**
     * A `<lang>.old` with no `<lang>`: a swap in [fetchFresh] was cut short (the app ended between the two renames), so
     * the old copy goes back in place instead of the model being gone (0.2.13 audit M8). Checked by [ready].
     */
    internal fun restoreOld(rootDir: File, m: Model) = synchronized(swapping) {
        val dst = File(rootDir, m.lang)
        val old = File(rootDir, "${m.lang}.old")
        if (!dst.exists() && old.isDirectory && old.renameTo(dst)) JLog.i(TAG, "${m.name} speech model: the old copy put back after a cut-off swap")
    }

    /** Options › Speech model › Remove (approved spoff mockup 2026-12-06, shot 3): [m] and any kept part of it go. */
    fun remove(context: Context, m: Model) = synchronized(oneAtATime) {
        removeFrom(root(context), m)
        JLog.i(TAG, "${m.name} speech model: removed")
    }

    internal fun removeFrom(rootDir: File, m: Model) {
        val dst = File(rootDir, m.lang)
        File(dst, ".ok").delete()   // first: a removal cut short never leaves a half model looking ready
        dst.deleteRecursively()
        File(rootDir, "${m.lang}.zip.part").delete()
        File(rootDir, "${m.lang}.new").deleteRecursively()
        File(rootDir, "${m.lang}.old").deleteRecursively()
        File(rootDir, "fresh/${m.lang}.zip.part").delete()
        File(rootDir, "fresh/${m.lang}").deleteRecursively()
        File(rootDir, "fresh/${m.lang}.new").deleteRecursively()
    }

    /** When [m] was downloaded (its `.ok` mark's time), 0 when it isn't. */
    fun downloadedAt(context: Context, m: Model) = File(dir(context, m), ".ok").let { if (it.isFile) it.lastModified() else 0L }

    /** Bytes [m] takes on this device, unpacked (what Remove frees). */
    fun sizeOnDevice(context: Context, m: Model) = dir(context, m).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private fun downloadNow(context: Context, m: Model, progress: (Long, Long) -> Unit, alive: () -> Boolean) {
        if (fetch(root(context), base(context) + m.file, m, progress, alive))
            JLog.i(TAG, "${m.name} speech model: downloaded and unpacked to ${dir(context, m)}")
    }

    /**
     * [downloadNow] without a Context (SpeechModelsTest runs it against a local server): downloads [url] into
     * `<root>/<lang>.zip.part` from where a kept part stopped, checks size and md5, unpacks to `<root>/<lang>`. False
     * when [alive] stopped it (the part is kept).
     */
    internal fun fetch(rootDir: File, url: String, m: Model, progress: (Long, Long) -> Unit, alive: () -> Boolean): Boolean {
        val md5 = m.md5 ?: throw Failed("This speech model isn't available yet.", com.joeysretro.joey64.R.string.speech_failed_not_available)
        val root = rootDir.apply { mkdirs() }
        val part = File(root, "${m.lang}.zip.part")
        var have = if (part.isFile) part.length() else 0L
        if (have > m.bytes) { part.delete(); have = 0 }
        if (have < m.bytes) {
            val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: IOException) { throw Failed(NO_NET, com.joeysretro.joey64.R.string.speech_no_net, cause = e) }
            try {
                c.connectTimeout = 15_000; c.readTimeout = 30_000
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                val code = try { c.responseCode } catch (e: IOException) { throw Failed(NO_NET, com.joeysretro.joey64.R.string.speech_no_net, cause = e) }
                when {
                    code == 206 -> {}
                    code == 200 -> { if (have > 0) JLog.i(TAG, "${m.name} speech model: the server sent it whole, starting again"); have = 0 }
                    code == 416 && have > 0 -> { part.delete(); throw Failed("The download broke off. Try again starts it again.", com.joeysretro.joey64.R.string.speech_failed_broke_off) }
                    else -> throw Failed("The server answered $code. Try again later.", com.joeysretro.joey64.R.string.speech_failed_server, code)
                }
                JLog.i(TAG, "${m.name} speech model: downloading from ${if (have > 0) "byte $have" else "the start"}")
                progress(have, m.bytes)
                // Only the network side says "no internet" (audit 0.2.12 app minor: a full storage said it too); a
                // write that fails is a plain IOException, which the library card shows as the storage message.
                val input = try { c.inputStream } catch (e: IOException) { throw Failed(NO_NET, com.joeysretro.joey64.R.string.speech_no_net, cause = e) }
                input.use {
                    java.io.FileOutputStream(part, have > 0).use { out ->
                        val buf = ByteArray(64 * 1024)
                        var lastShown = 0L
                        while (true) {
                            if (!alive()) return false
                            val n = try { input.read(buf) } catch (e: IOException) { throw Failed(NO_NET, com.joeysretro.joey64.R.string.speech_no_net, cause = e) }
                            if (n < 0) break
                            out.write(buf, 0, n)
                            have += n
                            if (have - lastShown >= 256 * 1024) { lastShown = have; progress(have, m.bytes) }
                        }
                    }
                }
            } finally { c.disconnect() }
        }
        progress(have, m.bytes)
        if (part.length() != m.bytes || md5Of(part) != md5) {
            part.delete()
            throw Failed("The download came out wrong. Try again starts it again.", com.joeysretro.joey64.R.string.speech_failed_wrong)
        }
        unpack(part, root, m)
        part.delete()
        return true
    }

    /** Unzips [zip] into `<root>/<lang>`, without the zip's top folder (vosk-model-small-en-us-0.15/), then marks it `.ok`. */
    internal fun unpack(zip: File, root: File, m: Model) {
        val tmp = File(root, "${m.lang}.new")
        tmp.deleteRecursively()
        tmp.mkdirs()
        zip.inputStream().use { unpackTo(it, tmp) }
        val dst = File(root, m.lang)
        dst.deleteRecursively()
        if (!tmp.renameTo(dst)) throw Failed("Couldn't unpack the speech model.", com.joeysretro.joey64.R.string.speech_failed_unpack)
        File(dst, ".ok").writeText(m.file)
    }

    /** The entries of [zip] under [dir], each without its first folder; an entry that would land outside [dir] is refused. */
    internal fun unpackTo(zip: InputStream, dir: File) {
        val base = dir.canonicalPath + File.separator
        ZipInputStream(zip.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val rest = e.name.replace('\\', '/').substringAfter('/', "")
                if (rest.isEmpty()) continue
                val f = File(dir, rest)
                if (!f.canonicalPath.startsWith(base)) throw Failed("The speech model's zip isn't right.", com.joeysretro.joey64.R.string.speech_failed_bad_zip)
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
            }
        }
    }

    private fun md5Of(f: File): String {
        val d = MessageDigest.getInstance("MD5")
        f.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    /** For the log; the card says R.string.speech_no_net. */
    const val NO_NET = "No internet connection. Joey64 needs it once; after that, Pikachu hears you offline."
    private const val TAG = "SpeechModels"
}
