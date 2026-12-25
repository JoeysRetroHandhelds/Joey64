package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.Capped
import com.joeysretro.joey64.BuildConfig
import com.joeysretro.joey64.DataFeed
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException

/**
 * Games an interpolation engine can't draw enough extra pictures in, by ROM MD5 and engine ([Interpolation.OWN], [Interpolation.LS]): the
 * engine is greyed there and never started ([Interpolation.OWN_120]: only its 120 is). joey64-data's `interp/off.tsv` on release, else the one in the app; the launcher looks at it
 * again when the kept copy is 15 minutes old ([refresh]; [DataFeed]). Only for a game that isn't filled on a fast device: one that is slow,
 * or whose GPU was too busy (reports' interp.off "behind", "deviceBusy"), never goes on it.
 */
internal object InterpList {
    /** Lines of MD5, engine, title; # a comment. Anything else is left out. */
    fun parse(text: String): Map<String, Set<String>> {
        val out = HashMap<String, Set<String>>()
        for (line in text.lineSequence()) {
            if (line.startsWith("#")) continue
            val p = line.trim().split('\t')
            val md5 = p[0].lowercase()
            if (p.size < 2 || !MD5.matches(md5) || p[1] !in ENGINES) continue
            out[md5] = out[md5].orEmpty() + p[1]
        }
        return out
    }

    /** A published list starts with its comment line, also when no game is left on it. */
    fun isList(text: String) = text.startsWith("#")

    /** The engines that can't be used in the game with [md5]. A kept copy replaces the app's list whole, so a game can come off it too. */
    fun of(ctx: Context, md5: String?): Set<String> {
        val key = md5?.lowercase() ?: return emptySet()
        val kept = try { file(ctx).takeIf { it.isFile && it.length() > 0 }?.readText() } catch (_: IOException) { null }
        val text = kept ?: try { ctx.assets.open(ASSET).bufferedReader().use { it.readText() } } catch (_: IOException) { return emptySet() }
        return parse(text)[key].orEmpty()
    }

    /** Network: call off the main thread. */
    fun refresh(ctx: Context) {
        val f = file(ctx)
        if (!DataFeed.due(f)) return
        try {
            val got = DataFeed.get(base(ctx) + PATH, f, 64 * Capped.KB, "off.tsv")
            if (got !is DataFeed.Got.New) return
            if (!isList(String(got.bytes, Charsets.UTF_8))) throw IOException("not a list")
            f.parentFile?.mkdirs()
            val part = File(f.parentFile, f.name + ".part")
            part.writeBytes(got.bytes)
            if (!part.renameTo(f)) { part.delete(); throw IOException("can't keep ${f.name}") }
            DataFeed.keep(f, got)
        } catch (e: DataFeed.NotPublished) {
            // None published: kept empty (the app's list counts), looked at again like a kept file.
            f.parentFile?.mkdirs(); f.writeText(""); DataFeed.forget(f)
        } catch (e: Exception) {
            JLog.w("Joey64Video", "interpolation list not read ($e)")
        }
    }

    private fun file(ctx: Context) = File(File(ctx.filesDir, "video"), "interp-off.tsv")

    /** joey64-data's release branch; debug builds read a stand-in from files/dev_drivers_base, as GpuOrder does. */
    private fun base(ctx: Context): String {
        if (BuildConfig.DEBUG) {
            val dev = try { File(ctx.filesDir, "dev_drivers_base").readText().trim() } catch (_: IOException) { "" }
            if (dev.isNotEmpty()) return dev.trimEnd('/') + "/"
        }
        return com.joeysretro.joey64.staterequest.StateRequests.BASE
    }

    private val MD5 = Regex("[0-9a-f]{32}")
    private val ENGINES = setOf(Interpolation.OWN, Interpolation.OWN_120, Interpolation.LS)
    const val ASSET = "interpoff.tsv"
    private const val PATH = "interp/off.tsv"
}
