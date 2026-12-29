package com.joeysretro.joey64.onscreen

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words
import java.util.Locale
import kotlin.math.roundToInt

/** One reading of the stats overlay (twice a second). Null: not known on this device. */
data class StatsSample(
    val fps: Double = 0.0,          // frames the game drew a second
    val vps: Double = 0.0,          // emulated N64 refreshes a second
    val speed: Double = 0.0,        // percent of a real N64
    val frameMs: Double? = null,    // mean frame work time over the graph's span
    val slowestMs: Double? = null,
    val cpu: Int? = null, val gpu: Int? = null,
    val battery: Int? = null, val heatC: Double? = null,
    val charging: Boolean = false,
    /** Minutes the battery still lasts at this play's use; null while there's no telling ([BatteryLeft]). */
    val minutesLeft: Int? = null,
    /** The time of day as the device shows it, "9:12 PM" or "21:12". */
    val clock: String = "",
    val ramUsedGb: Double? = null, val ramTotalGb: Double? = null,
    val device: String = "", val driver: String = "", val renderer: String = "", val app: String = "",
    /** This game's settings that change how it runs, only those not at their default, as name to value ([GameSetting]). */
    val game: List<GameSetting> = emptyList(),
    /** Of the textures drawn now, how many come from the texture pack, and how many there are; null while no pack is on. */
    val texPack: Pair<Int, Int>? = null,
)

/**
 * One of This game's lines: "Run-ahead" "2", as shown. [key] says which it is ([RESOLUTION]'s is left out where the
 * renderer line already says it); it's the name unless the name is worded for the screen.
 */
data class GameSetting(val name: String, val value: String, val key: String = name) {
    companion object { const val RESOLUTION = "Resolution" }
}

/**
 * A line of text, dim for the quieter lines (as the mockup's grey ones), or the graph's place. Down the side
 * (stats mockup 2): [value] is the number on the right of the name, [heading] the small THIS GAME
 * line, [gap] the space before a group.
 */
data class StatsRow(val text: String, val dim: Boolean = false, val graph: Boolean = false, val value: String? = null,
                    val heading: Boolean = false, val gap: Boolean = false)

object StatsText {

    /** Live output, independent of saved choices. See NativeBridge.videoStats for the current frame mode. */
    internal fun videoSettings(w: Words, hdrEnabled: Boolean, hdrState: Int, interpolating: Boolean, mode: Int) = buildList {
        if (hdrEnabled && hdrState == 1) add(GameSetting(w.get(R.string.video_row_hdr), w.get(R.string.stats_game_on)))
        when (mode) {
            60, 120 -> if (interpolating) add(GameSetting(w.get(R.string.stats_game_interpolation), mode.toString()))
            -1 -> add(GameSetting(w.get(R.string.stats_game_black_frames), w.get(R.string.stats_game_on)))
        }
    }

    private fun f0(v: Double) = String.format(Locale.US, "%.0f", v)

    /** U+2007, a digit's width: pads the corner's numbers so "99%" to "100%" doesn't slide the line (player, 2026-12-05). */
    const val FIGURE_SPACE = '\u2007'
    private fun padded(text: String, digits: Int) = text.padStart(digits, FIGURE_SPACE)
    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)

    /** The overlay's rows for [lines], top to bottom, as the Full screen shows them. */
    fun rows(w: Words, s: StatsSample, lines: Set<StatsLine>): List<StatsRow> {
        val out = ArrayList<StatsRow>()
        val dot = w.get(R.string.common_separator)
        val top = listOfNotNull(
            if (StatsLine.Fps in lines) w.get(R.string.stats_fps, padded(f0(s.fps), 2)) else null,
            if (StatsLine.Vps in lines) w.get(R.string.stats_vps, padded(f0(s.vps), 2)) else null,
            if (StatsLine.Speed in lines) w.get(R.string.stats_percent, padded(f0(s.speed), 3)) else null)
        if (top.isNotEmpty()) out += StatsRow(top.joinToString(dot))
        if (StatsLine.Graph in lines) {
            if (s.frameMs != null) out += StatsRow(w.get(R.string.stats_frame_line, f1(s.frameMs)) + (s.slowestMs?.let { dot + w.get(R.string.stats_slowest_part, f1(it)) } ?: ""), dim = true)
            out += StatsRow("", graph = true)
        }
        if (StatsLine.Load in lines) {
            val l = listOfNotNull(s.cpu?.let { w.get(R.string.stats_cpu, it) }, s.gpu?.let { w.get(R.string.stats_gpu, it) })
            if (l.isNotEmpty()) out += StatsRow(l.joinToString(dot))
        }
        if (StatsLine.Battery in lines) {
            val l = listOfNotNull(BatteryLeft.line(w, BatteryNow(s.battery, s.charging, s.minutesLeft)), s.heatC?.let { w.get(R.string.stats_heat, it.roundToInt()) })
            if (l.isNotEmpty()) out += StatsRow(l.joinToString(dot))
        }
        if (StatsLine.Clock in lines && s.clock.isNotEmpty()) out += StatsRow(s.clock)
        if (StatsLine.Ram in lines && s.ramUsedGb != null && s.ramTotalGb != null)
            out += StatsRow(w.get(R.string.stats_ram, f1(s.ramUsedGb), s.ramTotalGb.roundToInt()))
        // The game's settings fold into one line here (mockup 2 screen 3): "Widescreen 16:9 · Run-ahead 2".
        if (StatsLine.Game in lines) {
            val g = s.game.filter { !(it.key == GameSetting.RESOLUTION && StatsLine.Renderer in lines && s.renderer.isNotEmpty()) }
            if (g.isNotEmpty()) out += StatsRow(g.joinToString(dot) { w.get(R.string.stats_game_setting, it.name, it.value) })
        }
        if (StatsLine.TexPack in lines && s.texPack != null)
            out += StatsRow(w.get(R.string.stats_game_setting, w.get(R.string.ingame_texpack_label), w.get(R.string.stats_n_of, s.texPack.first, s.texPack.second)))
        if (StatsLine.Device in lines && s.device.isNotEmpty()) out += StatsRow(s.device, dim = true)
        val run = listOfNotNull(
            s.driver.takeIf { StatsLine.Driver in lines && it.isNotEmpty() },
            s.renderer.takeIf { StatsLine.Renderer in lines && it.isNotEmpty() })
        if (run.isNotEmpty()) out += StatsRow(run.joinToString(dot), dim = true)
        if (StatsLine.Driver in lines && s.app.isNotEmpty()) out += StatsRow(s.app, dim = true)
        return out
    }

    /**
     * Down the side (stats mockup 2, screen 1): one stat a line, name left and number right; the graph;
     * THIS GAME; then device, driver and renderer one a line, dimmer, without the build in brackets.
     */
    fun sideRows(w: Words, s: StatsSample, lines: Set<StatsLine>): List<StatsRow> {
        val out = ArrayList<StatsRow>()
        fun r(name: String, value: String) { out += StatsRow(name, value = value) }
        fun pc(v: Any) = w.get(R.string.stats_percent, v)
        if (StatsLine.Fps in lines) r(w.get(R.string.stats_name_fps), f0(s.fps))
        if (StatsLine.Vps in lines) r(w.get(R.string.stats_name_vps), f0(s.vps))
        if (StatsLine.Speed in lines) r(w.get(R.string.stats_name_speed), pc(f0(s.speed)))
        if (StatsLine.Graph in lines) {
            s.frameMs?.let { r(w.get(R.string.stats_name_frame), w.get(R.string.stats_ms, f1(it))) }
            s.slowestMs?.let { r(w.get(R.string.stats_name_slowest), f1(it)) }
            out += StatsRow("", graph = true)
        }
        if (StatsLine.Load in lines) { s.cpu?.let { r(w.get(R.string.stats_name_cpu), pc(it)) }; s.gpu?.let { r(w.get(R.string.stats_name_gpu), pc(it)) } }
        if (StatsLine.Battery in lines) {
            s.battery?.let {
                r(w.get(R.string.stats_name_battery), if (s.charging) pc(it) + w.get(R.string.common_separator) + w.get(R.string.stats_charging) else pc(it))
                if (!s.charging && s.minutesLeft != null) r(w.get(R.string.stats_name_time_left), BatteryLeft.text(w, s.minutesLeft))
            }
            s.heatC?.let { r(w.get(R.string.stats_name_heat), w.get(R.string.stats_heat, it.roundToInt())) }
        }
        if (StatsLine.Clock in lines && s.clock.isNotEmpty()) r(w.get(R.string.stats_name_clock), s.clock)
        if (StatsLine.Ram in lines && s.ramUsedGb != null && s.ramTotalGb != null)
            r(w.get(R.string.stats_name_ram), w.get(R.string.stats_ram_side, f1(s.ramUsedGb), s.ramTotalGb.roundToInt()))
        val tex = if (StatsLine.TexPack in lines) s.texPack?.let { GameSetting(w.get(R.string.ingame_texpack_label), w.get(R.string.stats_n_of, it.first, it.second)) } else null
        // After Resolution, which comes first.
        val game = (if (StatsLine.Game in lines) s.game else emptyList()).let { g ->
            if (tex == null) g else g.takeWhile { it.key == GameSetting.RESOLUTION }.let { r -> r + tex + g.drop(r.size) }
        }
        if (game.isNotEmpty()) {
            out += StatsRow("", gap = true); out += StatsRow(w.get(R.string.stats_this_game), heading = true)
            for (g in game) r(g.name, g.value)
        }
        val quiet = ArrayList<String>()
        // The device line is put together with " · " in English (MainActivity's device name, chip and GPU: names).
        if (StatsLine.Device in lines) quiet += s.device.split(" · ").filter { it.isNotEmpty() }
        if (StatsLine.Driver in lines && s.driver.isNotEmpty()) quiet += s.driver
        if (StatsLine.Renderer in lines && s.renderer.isNotEmpty())
            // "parallel-RDP 2x": the 2x is THIS GAME's Resolution line when that shows.
            quiet += if (game.any { it.key == GameSetting.RESOLUTION }) s.renderer.replace(Regex(" [\\d.]+x$"), "") else s.renderer
        if (StatsLine.Driver in lines && s.app.isNotEmpty()) quiet += s.app.substringBefore(" (")
        if (quiet.isNotEmpty()) {
            if (out.isNotEmpty()) out += StatsRow("", gap = true)
            for (q in quiet) out += StatsRow(q, dim = true)
        }
        return out
    }

    /** Busy percent between two /proc/stat "cpu" lines (user nice system idle iowait irq softirq steal ...). */
    fun cpuBusy(before: LongArray, after: LongArray): Int? {
        if (before.size < 4 || after.size < 4) return null
        val d = LongArray(minOf(before.size, after.size, 8)) { after[it] - before[it] }
        val total = d.sum()
        if (total <= 0) return null
        val idle = d[3] + (if (d.size > 4) d[4] else 0)
        return ((total - idle) * 100.0 / total).roundToInt().coerceIn(0, 100)
    }

    fun parseCpuLine(line: String?): LongArray? {
        if (line == null || !line.startsWith("cpu ")) return null
        return line.substring(4).trim().split(Regex("\\s+")).mapNotNull { it.toLongOrNull() }.toLongArray().takeIf { it.size >= 4 }
    }

    /** "5 %" (kgsl gpu_busy_percentage) or "52" -> 52. */
    fun parsePercent(text: String?): Int? = text?.trim()?.removeSuffix("%")?.trim()?.toIntOrNull()?.coerceIn(0, 100)

    /** Mean and slowest of the frame times (ms); null when empty. */
    fun frameSummary(ms: FloatArray, n: Int): Pair<Double, Double>? {
        if (n <= 0) return null
        var sum = 0.0; var max = 0.0
        for (i in 0 until n) { sum += ms[i]; if (ms[i] > max) max = ms[i].toDouble() }
        return sum / n to max
    }

    /**
     * A slow frame: its work took over a quarter more than the game's frame (20.8 ms at 60 Hz), so the
     * game falls behind (GLideN64's times include its vsync wait, hence the margin).
     */
    fun slow(ms: Float, refreshMs: Double = 1000.0 / 60) = ms > refreshMs * 1.25
}
