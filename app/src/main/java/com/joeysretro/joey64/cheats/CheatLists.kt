package com.joeysretro.joey64.cheats

import android.content.Context
import android.util.Log
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.JLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.joeysretro.joey64.DataFeed
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * The cheat lists (plan, Phase 6; decided 2026-11-05): nothing bundled, every list downloaded
 * from `joey64-data` (its `release` branch, `dist/`) and kept in `files/cheatlists/`. The
 * index says which sources have a list for a game; a game's lists are fetched the first time
 * they're wanted (Cheats opened, or the scan's pass), then kept. The index is looked at again when
 * the kept one is 15 minutes old ([DataFeed]: only "has it changed?", so each opening of Joey64 sees a
 * change on release); when it changed, the kept lists go, so they're fetched fresh.
 */
class CheatLists(private val context: Context) {

    sealed interface Outcome {
        /** [cheats] merged from every source, in the order they're shown. */
        data class Found(val cheats: List<Cheat>) : Outcome
        /** No source has cheats for this game. */
        data object None : Outcome
        /** Not kept and couldn't be fetched. */
        data object Offline : Outcome
    }

    private val dir get() = File(context.filesDir, "cheatlists")

    /** [keys] (see [CheatLogic.keys]): one game's cheats, fetched now if they aren't kept and [download] is on. */
    suspend fun forGame(keys: List<String>, download: Boolean): Outcome = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext Outcome.None
        val index = try { index(download) } catch (e: IOException) {
            JLog.w(TAG, "can't get the cheat index: $e")
            return@withContext Outcome.Offline
        } ?: return@withContext Outcome.Offline
        val wanted = keys.flatMap { k -> index[k].orEmpty().keys.map { src -> src to k } }
        if (wanted.isEmpty()) return@withContext Outcome.None
        val lists = HashMap<String, MutableList<Cheat>>()
        var missing = false
        for ((src, k) in wanted) {
            val text = try { list(src, k, download) } catch (e: IOException) {
                JLog.w(TAG, "can't get $src/$k: $e"); null
            }
            if (text == null) { missing = true; continue }
            try {
                lists.getOrPut(src) { ArrayList() } += CheatLogic.parseList(text)
            } catch (e: Exception) {
                JLog.e(TAG, "bad list $src/$k" + "\n" + Log.getStackTraceString(e))
                File(dir, "$src/$k.json").delete()
            }
        }
        if (lists.isEmpty()) return@withContext if (missing) Outcome.Offline else Outcome.None
        val merged = CheatLogic.merge(lists)
        if (merged.isEmpty()) Outcome.None else Outcome.Found(merged)
    }

    /**
     * [keys]' lists by source as downloaded, before [CheatLogic.tidy] (widescreen and 60 fps codes are still in them),
     * for Settings › Video's Widescreen and 60 fps. Null: not kept and couldn't be fetched.
     */
    suspend fun sourcesForGame(keys: List<String>, download: Boolean): Map<String, List<Cheat>>? = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) return@withContext emptyMap()
        val index = try { index(download) } catch (e: IOException) { null } ?: return@withContext null
        val out = HashMap<String, MutableList<Cheat>>()
        var missing = false
        for (k in keys) for (src in index[k].orEmpty().keys) {
            val text = try { list(src, k, download) } catch (e: IOException) { null }
            if (text == null) { missing = true; continue }
            try { out.getOrPut(src) { ArrayList() } += CheatLogic.parseList(text) } catch (e: Exception) { JLog.e(TAG, "bad list $src/$k: $e") }
        }
        if (out.isEmpty() && missing) null else out
    }

    /** How many games the kept index has widescreen and 60 fps codes for; null before it's downloaded. */
    fun extrasCounts(): Pair<Int, Int>? = try {
        val games = org.json.JSONObject(File(dir, INDEX).readText()).getJSONObject("games")
        var ws = 0; var fps = 0
        for (k in games.keys()) games.getJSONObject(k).optJSONArray("extras")?.let { a ->
            val e = (0 until a.length()).map { a.getString(it) }
            if ("widescreen" in e) ws++
            if ("60fps" in e) fps++
        }
        ws to fps
    } catch (e: Exception) { null }

    /** Each kept index key's extras ("widescreen", "60fps"), for the library's Has widescreen / Has 60 fps filters (queue
     *  5aa); empty before the index is downloaded. A flag in the index always has a code Joey64 can run (2026-11-28). */
    fun extrasByKey(): Map<String, Set<String>> = try {
        val games = org.json.JSONObject(File(dir, INDEX).readText()).getJSONObject("games")
        buildMap {
            for (k in games.keys()) games.getJSONObject(k).optJSONArray("extras")?.let { a -> put(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
        }
    } catch (e: Exception) { emptyMap() }

    /** The scan's pass: every game's lists fetched ahead, so Cheats opens at once and works offline. */
    suspend fun prefetch(games: Collection<List<String>>) = withContext(Dispatchers.IO) {
        val index = try { index(true) } catch (e: IOException) { JLog.w(TAG, "cheats: no index: $e"); return@withContext } ?: return@withContext
        var got = 0
        for (keys in games) for (k in keys) for (src in index[k].orEmpty().keys) {
            val f = File(dir, "$src/$k.json")
            if (f.exists()) continue
            try { list(src, k, true); got++ } catch (e: IOException) {
                JLog.w(TAG, "cheats: can't get $src/$k: $e")
                if (e is UnknownHostException || e is ConnectException || e is SocketTimeoutException) return@withContext
            }
        }
        // How many of the games asked about have any list (the line used to give the games asked about: "for 1208 games"
        // where 873 had cheats, 1,231-game test 2026-11-11).
        val with = games.count { keys -> keys.any { !index[it].isNullOrEmpty() } }
        if (got > 0) JLog.i(TAG, "cheats: $got lists downloaded; $with of ${games.size} games have cheats")
    }

    @Volatile private var cached: Pair<Long, Map<String, Map<String, Int>>>? = null

    /** The kept index while it's fresh; else a new one (kept when it parses), else the stale one. Null: none, and not allowed to fetch. */
    private fun index(download: Boolean): Map<String, Map<String, Int>>? {
        val kept = File(dir, INDEX)
        var keptAt = if (kept.exists()) kept.lastModified() else 0L
        cached?.let { (at, m) -> if (at == keptAt && (!DataFeed.due(kept) || !download)) return m }
        if (keptAt > 0 && (!DataFeed.due(kept) || !download)) {
            read(kept)?.let { return it }
            keptAt = 0L // it didn't parse and is gone: downloaded again
            if (!download) return null
        }
        if (!download) return null
        var got = try { DataFeed.get(base() + INDEX, kept.takeIf { keptAt > 0 }, INDEX_MAX, "The cheat index") } catch (e: IOException) {
            if (keptAt > 0) read(kept)?.let { return it }
            throw e
        }
        if (got is DataFeed.Got.Same) {
            read(kept)?.let { return it }
            keptAt = 0L // unchanged on the server but the kept copy didn't parse (and is gone): fetched whole
            got = DataFeed.get(base() + INDEX, null, INDEX_MAX, "The cheat index")
        }
        got as DataFeed.Got.New
        val text = String(got.bytes, Charsets.UTF_8)
        val parsed = try { CheatLogic.parseIndex(text) } catch (e: Exception) {
            JLog.e(TAG, "the cheat index doesn't parse" + "\n" + Log.getStackTraceString(e))
            if (keptAt > 0) read(kept)?.let { return it }
            throw IOException("bad index")
        }
        val changed = keptAt == 0L || kept.readText() != text
        dir.mkdirs()
        if (changed) dir.listFiles()?.filter { it.isDirectory }?.forEach { it.deleteRecursively() }
        writeWhole(kept, text)
        DataFeed.keep(kept, got)
        cached = kept.lastModified() to parsed
        return parsed
    }

    /**
     * The kept index, or null when it doesn't parse: it's deleted then, so the next look downloads it again. Its
     * JSONException reached the Cheats page and Settings › Video and ended the launcher (code audit 3, p2 L2).
     */
    private fun read(f: File): Map<String, Map<String, Int>>? = try {
        CheatLogic.parseIndex(f.readText()).also { cached = f.lastModified() to it }
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        JLog.e(TAG, "the kept cheat index doesn't parse, dropped: $e"); f.delete(); DataFeed.forget(f); null
    }

    private fun list(src: String, key: String, download: Boolean): String? {
        val f = File(dir, "$src/$key.json")
        if (f.exists()) return f.readText()
        if (!download) return null
        val text = try { String(get(base() + "$src/$key.json"), Charsets.UTF_8) } catch (e: FileNotFoundException) { return null }
        f.parentFile?.mkdirs()
        writeWhole(f, text)
        return text
    }

    private fun writeWhole(f: File, text: String) {
        val part = File(f.parentFile, f.name + ".part")
        part.writeText(text)
        if (!part.renameTo(f)) { part.delete(); throw IOException("can't keep ${f.name}") }
    }

    private fun get(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "Joey64/${BuildConfig.VERSION_NAME}")
        try {
            val code = c.responseCode
            if (code == 404) throw FileNotFoundException(url)
            if (code != 200) throw IOException("HTTP $code from $url")
            // The index is 91 KB and the biggest list 466 KB today (code audit 3, p1 L2: no cap before).
            return c.inputStream.use { com.joeysretro.joey64.Capped.bytes(it, 8 * com.joeysretro.joey64.Capped.MB, "A cheat list") }
        } finally {
            c.disconnect()
        }
    }

    /** `dist/` of the release branch; debug builds read a stand-in from `files/dev_cheats_base` (a feed on the PC). */
    private fun base(): String {
        if (BuildConfig.DEBUG) {
            val dev = try { File(context.filesDir, "dev_cheats_base").readText().trim() } catch (e: IOException) { "" }
            if (dev.isNotEmpty()) return dev.trimEnd('/') + "/"
        }
        return BASE
    }

    private companion object {
        const val TAG = "Joey64Cheats"
        const val BASE = "https://raw.githubusercontent.com/JoeysRetroHandhelds/joey64-data/release/dist/"
        const val INDEX = "index.json"
        /** The index is 91 KB today (code audit 3, p1 L2: no cap before). */
        const val INDEX_MAX = 8 * com.joeysretro.joey64.Capped.MB
    }
}
