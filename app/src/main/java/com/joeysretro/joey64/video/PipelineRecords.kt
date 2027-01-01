package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.Capped
import com.joeysretro.joey64.DataFeed
import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Per-game pipeline records for the import warm-up. joey64-data's `pipelines/` (release branch) holds, per game (the ROM
 * header's CRC1 and CRC2, as the core names its own lists: `parallel-rdp-pipelines-<crc1><crc2>.bin`) and per [gpuClass],
 * the PRDPPIPE list of pipelines that game built in its first 45 s, 1-6 KB each, and `index.json`:
 * `{"scheme": 1, "games": {"<crc1crc2>": {"<class>": "<md5 of the list>", ...}, ...}}`.
 *
 * Two steps. The library's import step ([prefetch]) keeps the index (a [DataFeed] file: looked at again every 15 minutes,
 * a 304 when unchanged) and notes which of the library's games it has ([wantedFile]); the warm-up's own process, which
 * knows the driver, GPU and scale it builds for, then fetches only that class's lists of those games ([fetchFor]) and
 * compiles them after the shared list ([listsFor]). A list is kept only when its md5 is the index's, so a changed list is
 * fetched again and a damaged one never reaches the core. Nothing fetched (offline, no index, no lists for this GPU):
 * the warm-up runs as before.
 *
 * Records outlive core updates: the core writes a record's program as its name tag (Device::tag_program, a hash of the
 * program's name, not of its SPIR-V) and a record by tag resolves to this core's program, so the class carries no core
 * build. What a record means (the list version, the spec constant layout) is [SCHEME]: an index of another scheme is
 * ignored. A record that fits nothing here only costs a compile: the driver looks a pipeline up by its whole state.
 */
object PipelineRecords {
    private const val TAG = "Joey64Warm"
    /** The record scheme this app reads: the core's PRDPPIPE version 1 with records by program tag. */
    const val SCHEME = 1
    const val BASE = "https://raw.githubusercontent.com/JoeysRetroHandhelds/joey64-data/release/pipelines/"
    private const val INDEX = "index.json"
    private const val MAX_INDEX = 4 * Capped.MB
    private const val MAX_LIST = 64 * 1024L
    private val KEY = Regex("[0-9a-f]{16}")
    private val CLASS = Regex("s[0-9]+-[a-z0-9]+-[a-z0-9]+-[0-9]+x[0-9]?")
    private val MD5 = Regex("[0-9a-f]{32}")

    fun dir(ctx: Context) = File(PipelineWarmup.dir(ctx), "games")
    fun indexFile(ctx: Context) = File(dir(ctx), INDEX)
    /** The library's games that have lists in the index, one key a line, the last played first, then sorted (the launcher writes, :warm reads). */
    fun wantedFile(ctx: Context) = File(dir(ctx), "wanted.txt")

    /** The header key "CRC1-CRC2-CC" as the core's list name: 16 lower-case hex digits. */
    fun gameKey(headerKey: String?): String? =
        headerKey?.split('-')?.takeIf { it.size >= 2 && it[0].length == 8 && it[1].length == 8 }
            ?.let { (it[0] + it[1]).lowercase() }?.takeIf { KEY.matches(it) }

    /**
     * The records' class: the scheme, the driver, the GPU family and the scale, e.g. "s1-joey64-adreno740-1x". The same
     * game's records differ by driver and GPU (other subgroup sizes: Odin 3 830 on the system driver against the Mangmi 650
     * on Turnip, 68 of 490 records the same) and by scale (the rasterizer variants carry it), so each is its own class.
     */
    fun gpuClass(driverId: String, family: GpuRules.Family, step: ResStep): String {
        fun tidy(s: String) = s.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.ifEmpty { "x" }
        return "s$SCHEME-${tidy(driverId)}-${tidy(family.vendor.name)}${family.model}-${step.option}"
    }

    /** index.json's games: key -> (class -> md5), only well-formed entries; empty for another [SCHEME] or a bad file. */
    fun parseIndex(text: String): Map<String, Map<String, String>> = try {
        val o = org.json.JSONObject(text)
        if (o.optInt("scheme", -1) != SCHEME) emptyMap() else {
            val games = o.getJSONObject("games")
            val out = HashMap<String, Map<String, String>>()
            for (k in games.keys()) {
                if (!KEY.matches(k)) continue
                val cls = games.optJSONObject(k) ?: continue
                val m = HashMap<String, String>()
                for (c in cls.keys()) { val md5 = cls.optString(c).lowercase(); if (CLASS.matches(c) && MD5.matches(md5)) m[c] = md5 }
                if (m.isNotEmpty()) out[k] = m
            }
            out
        }
    } catch (_: Exception) { emptyMap() }

    /**
     * The library's games ([headerKeys]) that [index] has lists for: [played]'s in its order (the last played first), then
     * the rest sorted. The warm-up builds them in this order, so one a start cuts short has the likeliest games' done.
     */
    fun wanted(index: Map<String, Map<String, String>>, headerKeys: Collection<String?>, played: List<String?> = emptyList()): List<String> {
        val all = headerKeys.mapNotNull { gameKey(it) }.filter { it in index }.toSortedSet()
        return (played.mapNotNull { gameKey(it) }.filter { it in all } + all).distinct()
    }

    /**
     * What the warm-up's key holds of the records: the wanted games and their lists' md5s, hashed. A new game with lists,
     * or a list recorded again, warms again; a scan that adds a game without lists doesn't, nor does their order.
     */
    fun stampOf(index: Map<String, Map<String, String>>, wanted: List<String>): String {
        if (wanted.isEmpty()) return "0"
        val h = MessageDigest.getInstance("MD5")
        for (k in wanted.sorted()) { h.update(k.toByteArray()); index[k]?.toSortedMap()?.forEach { (c, m) -> h.update("$c=$m;".toByteArray()) } }
        return h.digest().joinToString("") { "%02x".format(it) }.take(8)
    }

    fun index(ctx: Context): Map<String, Map<String, String>> = try { parseIndex(indexFile(ctx).readText()) } catch (_: IOException) { emptyMap() }
    fun readWanted(ctx: Context): List<String> =
        try { wantedFile(ctx).readLines().map { it.trim() }.filter { KEY.matches(it) } } catch (_: IOException) { emptyList() }

    /** For [PipelineWarmup.key]. */
    fun stamp(ctx: Context): String = stampOf(index(ctx), readWanted(ctx))

    /**
     * What a game's start needs of the warm-up, for [PipelineWarmup.gameDone]: its [key] and its lists' stamp, or [COMMON]
     * for a game without lists here (the shared list is all there is for it).
     */
    fun target(index: Map<String, Map<String, String>>, wanted: List<String>, key: String?): String =
        if (key != null && key in wanted && key in index) "$key=${stampOf(index, listOf(key))}" else COMMON
    fun target(ctx: Context, key: String?): String = target(index(ctx), readWanted(ctx), key)
    /** [target]'s game, null for [COMMON]. */
    fun gameOf(target: String): String? = target.substringBefore('=').takeIf { KEY.matches(it) }
    const val COMMON = "common"

    /** The feed: debug builds may name their own (files/dev_pipes_base, a server on the PC); else joey64-data's release. */
    private fun base(ctx: Context): String {
        if (BuildConfig.DEBUG) {
            val dev = try { File(ctx.filesDir, "dev_pipes_base").readText().trim() } catch (_: IOException) { "" }
            if (dev.isNotEmpty()) return dev.trimEnd('/') + "/"
        }
        return BASE
    }

    /**
     * The import step (the launcher, off the main thread): the index when it is due a look, then [wantedFile] for the
     * library's games ([played]: those played, the last one first). Returns how many of them have lists. A failed look keeps the last index.
     */
    fun prefetch(ctx: Context, headerKeys: Collection<String?>, played: List<String?> = emptyList()): Int {
        val kept = indexFile(ctx)
        if (DataFeed.due(kept)) try {
            when (val got = DataFeed.get(base(ctx) + INDEX, kept, MAX_INDEX, "The pipeline index")) {
                is DataFeed.Got.New -> {
                    kept.parentFile?.mkdirs()
                    PipelineWarmup.writeWhole(kept, String(got.bytes))
                    DataFeed.keep(kept, got)
                }
                DataFeed.Got.Same -> {}
            }
        } catch (e: java.io.FileNotFoundException) {
            // No index on the feed: no lists (and none kept from an index that went).
            if (kept.exists()) { kept.delete(); DataFeed.forget(kept) }
        } catch (e: Exception) { JLog.w(TAG, "pipeline records: no index: $e") }
        val wanted = wanted(index(ctx), headerKeys, played)
        val text = wanted.joinToString("\n", postfix = if (wanted.isEmpty()) "" else "\n")
        val f = wantedFile(ctx)
        if (readWanted(ctx) != wanted || (wanted.isEmpty() && f.exists())) {
            if (wanted.isEmpty()) f.delete() else { f.parentFile?.mkdirs(); PipelineWarmup.writeWhole(f, text) }
        }
        return wanted.size
    }

    /**
     * In the warm-up's process: the wanted games' lists of [cls] that aren't kept yet, or whose md5 isn't the index's;
     * with [target] only that start's. Returns how many came. A failure leaves that game's list out (the warm-up runs without it).
     */
    fun fetchFor(ctx: Context, cls: String, target: String? = null): Int {
        if (!CLASS.matches(cls)) return 0
        val index = index(ctx)
        val keys = readWanted(ctx).filter { target == null || it == gameOf(target) }
        if (keys.isEmpty()) return 0
        val base = base(ctx)
        var got = 0; var failed = 0
        for (k in keys) {
            val want = index[k]?.get(cls) ?: continue
            val f = File(dir(ctx), "$cls/$k.bin")
            if (f.isFile && md5(f.readBytes()) == want) continue
            try {
                val bytes = get("$base$cls/$k.bin", MAX_LIST)
                if (md5(bytes) != want) throw IOException("list does not match the index")
                f.parentFile?.mkdirs()
                val part = File(f.path + ".part")
                part.writeBytes(bytes)
                if (part.renameTo(f)) got++ else part.delete()
            } catch (e: IOException) { failed++; if (failed <= 3) JLog.w(TAG, "pipeline records: $cls/$k: $e") }
        }
        JLog.i(TAG, "pipeline records: $cls: $got fetched, $failed failed, ${keys.size} library games with lists")
        return got
    }

    /** How many of the wanted games have a list of [cls] in the index, but for [target]'s. */
    fun others(ctx: Context, cls: String, target: String): Int {
        val index = index(ctx)
        return readWanted(ctx).count { it != gameOf(target) && index[it]?.containsKey(cls) == true }
    }

    /** The kept lists of [cls] for the wanted games whose md5 is the index's, for the core (after the shared list); with [target] only that start's. */
    fun listsFor(ctx: Context, cls: String, target: String? = null): List<File> {
        val index = index(ctx)
        return readWanted(ctx).filter { target == null || it == gameOf(target) }.mapNotNull { k ->
            val want = index[k]?.get(cls) ?: return@mapNotNull null
            File(dir(ctx), "$cls/$k.bin").takeIf { it.isFile && it.length() <= MAX_LIST && md5(it.readBytes()) == want }
        }
    }

    fun md5(b: ByteArray): String = MessageDigest.getInstance("MD5").digest(b).joinToString("") { "%02x".format(it) }

    private fun get(url: String, max: Long): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.useCaches = false
        c.setRequestProperty("User-Agent", "Joey64/${BuildConfig.VERSION_NAME}")
        try {
            val code = c.responseCode
            if (code != 200) throw IOException("HTTP $code from $url")
            return c.inputStream.use { Capped.bytes(it, max, "A pipeline list") }
        } finally {
            c.disconnect()
        }
    }
}
