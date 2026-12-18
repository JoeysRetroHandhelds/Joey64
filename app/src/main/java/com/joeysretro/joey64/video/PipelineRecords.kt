package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.Capped
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Per-game pipeline records for the import warm-up (2026-12-17; Joey: "Yes, build them"). joey64-data's
 * `pipelines/` holds, per game (the ROM header's CRC1 and CRC2, as the core names its own lists:
 * `parallel-rdp-pipelines-<crc1><crc2>.bin`), the PRDPPIPE list of pipelines that game builds in play, 1-2.5 KB each,
 * per GPU class ([gpuClass]). The library's import step fetches the records of the library's games ([prefetch]) and the
 * warm-up compiles them after the shared list ([listsFor]). A record only names a pipeline to build: the driver looks a
 * pipeline up by its whole state, so a record that doesn't fit this GPU only costs a compile, never changes a picture.
 * Debug builds only for now: the feed is `files/dev_pipes_base` (a server on the PC, like dev_cheats_base); with no
 * base nothing is fetched and the warm-up runs as before.
 */
object PipelineRecords {
    private const val TAG = "Joey64Warm"
    private const val INDEX = "index.json"
    private const val MAX_LIST = 64 * 1024L

    fun dir(ctx: Context) = File(PipelineWarmup.dir(ctx), "games")

    /** The header key "CRC1-CRC2-CC" as the core's list name: 16 lower-case hex digits. */
    fun gameKey(headerKey: String?): String? =
        headerKey?.split('-')?.takeIf { it.size >= 2 && it[0].length == 8 && it[1].length == 8 }?.let { (it[0] + it[1]).lowercase() }

    /**
     * The records' GPU class: which driver family built them and whether the picture is upscaled (the upscaled passes
     * have other pipelines). "turnip" = our Turnip or another Mesa Adreno driver, "adreno" = Qualcomm's, "mali" = any Mali.
     */
    fun gpuClass(driverId: String, family: com.joeysretro.joey64.GpuRules.Family, upscale: Int): String {
        val drv = when {
            family.vendor == com.joeysretro.joey64.GpuRules.Vendor.MALI -> "mali"
            driverId == "system" -> "adreno"
            else -> "turnip"
        }
        return "$drv-${if (upscale > 1) "up" else "1x"}"
    }

    private fun base(ctx: Context): String? {
        if (!BuildConfig.DEBUG) return null
        val dev = try { File(ctx.filesDir, "dev_pipes_base").readText().trim() } catch (_: IOException) { "" }
        return dev.takeIf { it.isNotEmpty() }?.trimEnd('/')?.plus("/")
    }

    /** The import step: every library game's records not kept yet (all classes the feed has for it). Returns how many came. */
    fun prefetch(ctx: Context, headerKeys: Collection<String?>): Int {
        val base = base(ctx) ?: return 0
        val index = try { org.json.JSONObject(String(get(base + INDEX, 4 * Capped.MB))).getJSONObject("games") } catch (e: Exception) {
            JLog.w(TAG, "pipeline records: no index: $e"); return 0
        }
        var got = 0
        val keys = headerKeys.mapNotNull { gameKey(it) }.toSet()
        for (k in keys) {
            val classes = index.optJSONArray(k) ?: continue
            for (i in 0 until classes.length()) {
                val c = classes.getString(i).takeIf { it.matches(Regex("[a-z0-9-]+")) } ?: continue
                val f = File(dir(ctx), "$c/$k.bin")
                if (f.exists()) continue
                try {
                    val bytes = get("${base}$c/$k.bin", MAX_LIST)
                    f.parentFile?.mkdirs()
                    val part = File(f.path + ".part")
                    part.writeBytes(bytes)
                    if (!part.renameTo(f)) part.delete() else got++
                } catch (e: IOException) { JLog.w(TAG, "pipeline records: $c/$k: $e") }
            }
        }
        if (got > 0) JLog.i(TAG, "pipeline records: $got lists for ${keys.size} games")
        return got
    }

    /** How many record lists are kept: part of the warm-up's key, so new ones warm again. */
    fun count(ctx: Context): Int = dir(ctx).listFiles()?.sumOf { c -> c.listFiles { f -> f.name.endsWith(".bin") }?.size ?: 0 } ?: 0

    /** The kept lists for [cls], joined with ':' for the core (after the shared list). */
    fun listsFor(ctx: Context, cls: String): List<File> =
        File(dir(ctx), cls).listFiles { f -> f.name.endsWith(".bin") }?.sortedBy { it.name }.orEmpty()

    private fun get(url: String, max: Long): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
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
