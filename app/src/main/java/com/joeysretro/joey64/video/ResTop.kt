package com.joeysretro.joey64.video

import android.content.Context
import com.joeysretro.joey64.GpuRules
import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import java.io.File

/**
 * How far Resolution goes on this GPU with the driver in use, for the pages that offer it: a step parallel-RDP can't draw
 * there is greyed, and one already saved says what it plays at. The launcher doesn't open Vulkan, so the game's start and the
 * pipeline warm-up keep what each driver reported ([remember]); until a driver has been seen nothing is greyed.
 */
internal object ResTop {
    /** What a driver said: its GPU and maxStorageBufferRange in MB. */
    data class Gpu(val vendor: GpuRules.Vendor, val model: Int, val rangeMb: Int)

    /** [autoId]: the driver Auto last ran, at a Resolution of [autoWhole]; [gpus]: by driver id ("system", a bundled one's, "user:<key>"); [rk3568]: as [GpuRules.Family.rk3568]. */
    data class Kept(val autoId: String? = null, val autoWhole: Int = 1, val gpus: Map<String, Gpu> = emptyMap(), val rk3568: Boolean = false)

    /** The driver the running game plays with, as its start took it: [custom] for any but the system's, [driver] null for one of the user's. */
    data class Running(val family: GpuRules.Family, val custom: Boolean, val driver: GpuRules.Driver?, val rangeMb: Int)

    /** Set at each game start; only the pages over that game read it ([here]). */
    @Volatile var running: Running? = null

    /** [plays]: what each step plays at. [top]: the highest that plays as it is. [byDriver]: the driver stops there, not the GPU. */
    class Here(val top: ResStep, val byDriver: Boolean, private val plays: Map<ResStep, ResStep>) {
        fun playsAt(s: ResStep): ResStep = plays[s] ?: s
        fun can(s: ResStep) = playsAt(s) == s
    }

    /** The driver Settings' [pick] runs [step] with. A driver picked in Settings that failed here runs as "auto". */
    fun driverFor(kept: Kept, pick: String, step: ResStep): String? {
        val seen = kept.gpus.values.firstOrNull() ?: return null
        fun auto(whole: Int) = GpuRules.autoDriver(GpuRules.Family(seen.vendor, seen.model, "", rk3568 = kept.rk3568), whole).value
        return when (pick) {
            // Auto's own driver goes by the step; one that Auto moved to on this device stays for every step.
            "auto", "" -> kept.autoId?.takeIf { it != auto(kept.autoWhole).id } ?: auto(step.whole).id
            "bundled" -> auto(step.whole).takeIf { it != GpuRules.Driver.SYSTEM }?.id ?: "turnip"
            in VideoChoices.REMOVED_DRIVERS -> driverFor(kept, "auto", step)
            else -> GpuRules.Driver.canonical(pick)
        }
    }

    /** What [step] plays at with [pick]: itself while that driver hasn't been seen. */
    fun plays(kept: Kept, pick: String, step: ResStep): ResStep {
        val id = driverFor(kept, pick, step) ?: return step
        val g = kept.gpus[id]?.takeIf { it.rangeMb > 0 } ?: return step
        return GpuRules.effectiveUpscale(step, GpuRules.Family(g.vendor, g.model, ""), id != SYSTEM, GpuRules.Driver.byId(id), g.rangeMb)
    }

    /** Null while every step plays as it is, or nothing is known. */
    fun of(kept: Kept, pick: String): Here? {
        val plays = ResStep.ALL.associateWith { plays(kept, pick, it) }
        val top = ResStep.ALL.last { plays[it] == it }
        val over = ResStep.ALL.firstOrNull { plays[it] != it } ?: return null
        val id = driverFor(kept, pick, over)
        val g = kept.gpus[id]
        return Here(top, g != null && byDriver(GpuRules.Family(g.vendor, g.model, ""), id != SYSTEM, GpuRules.Driver.byId(id), g.rangeMb), plays)
    }

    /** As [of] for the running game: its driver stays until the next start, whatever Settings has now. */
    fun of(kept: Kept, r: Running): Here? {
        val plays = ResStep.ALL.associateWith { GpuRules.effectiveUpscale(it, r.family, r.custom, r.driver, r.rangeMb) }
        if (plays.all { (s, p) -> s == p }) return null
        val top = highest(r.family, r.custom, r.driver, r.rangeMb)
        // Another driver seen here goes further: then it isn't the GPU that stops.
        val further = kept.gpus.any { (id, g) -> g.rangeMb > 0 &&
            highest(GpuRules.Family(g.vendor, g.model, ""), id != SYSTEM, GpuRules.Driver.byId(id), g.rangeMb).samples > top.samples }
        return Here(top, further || byDriver(r.family, r.custom, r.driver, r.rangeMb), plays)
    }

    /** Whether the driver stops below what the GPU's storage range has room for (other Turnip builds on an Adreno 8xx). */
    fun byDriver(f: GpuRules.Family, custom: Boolean, driver: GpuRules.Driver?, rangeMb: Int): Boolean =
        custom && highest(f, true, driver, rangeMb).samples < highest(f, false, null, rangeMb).samples

    /** The highest step that is drawn as it is. */
    fun highest(f: GpuRules.Family, custom: Boolean, driver: GpuRules.Driver?, rangeMb: Int): ResStep =
        ResStep.ALL.last { GpuRules.effectiveUpscale(it, f, custom, driver, rangeMb) == it }

    // The words, one place for the tab, the popup of narrow screens and the panel over a game.

    /** The box over the choices. [plays]: false when the game plays at Native whatever is set (a shader that takes the source size). */
    fun note(words: Words, here: Here, saved: String, plays: Boolean = true): String {
        val s = ResStep.of(saved)
        return if (s == null || here.can(s) || !plays) words.get(if (here.byDriver) R.string.restop_note_driver else R.string.restop_note, here.top.label)
        else words.get(if (here.byDriver) R.string.restop_note_saved_driver else R.string.restop_note_saved, s.label, here.top.label, here.playsAt(s).label)
    }

    /** Both sentences in the one box, how far the GPU goes first; no space after a Chinese full stop. */
    fun join(top: String?, speed: String?): String? =
        if (top == null || speed == null) top ?: speed else if (top.endsWith('。')) top + speed else "$top $speed"

    /** The one box over the choices, in Settings and over a game: how far the GPU goes ([here]), then this device's speed warning; null for neither. */
    fun box(words: Words, here: Here?, saved: String, plays: Boolean, speed: ResNote.Note?): String? =
        join(here?.let { note(words, it, saved, plays) }, speed?.words { id, args -> words.get(id, *args) })

    /** The choice's line, null for a step that plays as it is. */
    fun detail(words: Words, here: Here?, value: String, saved: String, plays: Boolean = true): String? {
        val s = ResStep.of(value)?.takeIf { here != null && !here.can(it) } ?: return null
        val size = "${320 * s.across} × ${240 * s.down}"
        return if (value == saved && plays) words.get(R.string.restop_choice_set, size, here!!.playsAt(s).label)
        else words.get(if (here!!.byDriver) R.string.restop_choice_not_driver else R.string.restop_choice_not, size)
    }

    /** The one that is set stays open, so focus lands on it. */
    fun open(here: Here?, value: String, saved: String): Boolean = value == saved || here == null || ResStep.of(value)?.let { here.can(it) } != false

    /** The row's value: [label], or "8x, plays at 4x". */
    fun value(words: Words, here: Here?, saved: String, label: String): String {
        val s = ResStep.of(saved)?.takeIf { here != null && !here.can(it) } ?: return label
        return words.get(R.string.restop_row, s.label, here!!.playsAt(s).label)
    }

    /**
     * Whether a Resolution picked over a game is the running game's: a Global one isn't when the game has its [own], so
     * its steps go by the driver Global's settings give.
     */
    fun played(global: Boolean, own: Map<VideoKey, String>?): Boolean = !global || own == null || VideoKey.Resolution !in own

    /**
     * What is known for these settings on this device; null on GLideN64, which has its own scale. [live]: a pick changes the
     * running game at once, so its own driver counts, not the one saved for the next start.
     */
    fun here(context: Context, v: VideoSettings, live: Boolean = false): Here? {
        if (live) running?.let { return of(read(context), it) }
        val prefs = context.getSharedPreferences("device", Context.MODE_PRIVATE)
        val gl = when (v[VideoKey.Renderer]) { "parallel" -> false; "gliden64" -> true; else -> prefs.getString("auto_renderer", null) == "gliden64" }
        if (gl) return null
        val pick = v[VideoKey.Driver]
        val failed = try {
            GpuRules.failedPicks(prefs.getString("driver_failed", null), context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString())
        } catch (e: Exception) { emptyMap() }
        return of(read(context), if (pick in failed) "auto" else pick)
    }

    private fun file(context: Context) = File(context.noBackupFilesDir, "res-top")

    fun read(context: Context): Kept = parse(try { file(context).readText() } catch (_: java.io.IOException) { "" })

    /** [id]: the driver in use; [autoWhole]: the Resolution Auto picked it for, null when Settings or a game's rule did. Another process may read it: written whole. */
    fun remember(context: Context, id: String, family: GpuRules.Family, rangeMb: Int, autoWhole: Int?, rk3568: Boolean) {
        if (rangeMb <= 0 || family.vendor == GpuRules.Vendor.OTHER) return
        val old = read(context)
        val new = old.copy(autoId = if (autoWhole != null) id else old.autoId, autoWhole = autoWhole ?: old.autoWhole,
            gpus = old.gpus + (id to Gpu(family.vendor, family.model, rangeMb)), rk3568 = rk3568)
        if (new == old) return
        val f = file(context)
        try {
            val part = File(f.path + "." + android.os.Process.myPid())
            part.writeText(write(new))
            if (!part.renameTo(f)) part.delete()
        } catch (_: java.io.IOException) {}
    }

    /** "auto|<whole>|<id>", "rk3568" on that chip, then "<vendor>|<model>|<MB>|<id>" a driver. */
    fun write(k: Kept): String = (listOfNotNull(k.autoId?.let { "auto|${k.autoWhole}|$it" }, "rk3568".takeIf { k.rk3568 }) +
        k.gpus.map { (id, g) -> "${g.vendor.name}|${g.model}|${g.rangeMb}|$id" }).joinToString("\n")

    fun parse(text: String): Kept {
        var kept = Kept()
        for (line in text.lines()) {
            if (line.startsWith("auto|")) {
                val p = line.split('|', limit = 3).takeIf { it.size == 3 && it[2].isNotEmpty() } ?: continue
                kept = kept.copy(autoId = p[2], autoWhole = p[1].toIntOrNull() ?: continue)
            } else if (line == "rk3568") kept = kept.copy(rk3568 = true)
            else {
                val p = line.split('|', limit = 4).takeIf { it.size == 4 && it[3].isNotEmpty() } ?: continue
                val vendor = GpuRules.Vendor.entries.firstOrNull { it.name == p[0] } ?: continue
                kept = kept.copy(gpus = kept.gpus + (p[3] to Gpu(vendor, p[1].toIntOrNull() ?: continue, p[2].toIntOrNull() ?: continue)))
            }
        }
        return kept
    }

    private const val SYSTEM = "system"
}
