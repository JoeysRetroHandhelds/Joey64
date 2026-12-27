package com.joeysretro.joey64

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.joeysretro.joey64.onscreen.GameSetting
import com.joeysretro.joey64.onscreen.OnScreen
import com.joeysretro.joey64.onscreen.StatsGraph
import com.joeysretro.joey64.onscreen.StatsBackground
import com.joeysretro.joey64.onscreen.StatsLine
import com.joeysretro.joey64.onscreen.StatsMode
import com.joeysretro.joey64.onscreen.StatsRow
import com.joeysretro.joey64.onscreen.StatsSample
import com.joeysretro.joey64.onscreen.StatsText
import java.io.File
import java.io.RandomAccessFile

/**
 * Settings › On screen › Stats over the game (Stats overlay mockup, 2026-11-07): a
 * non-focusable, non-touchable panel window in the chosen corner, updated twice a second. Off
 * shows nothing, unless `--es env N64_BENCH=1`, which keeps the old dev counter for benchmarks.
 * [device], [driver], [renderer] are what MainActivity knows about how the game runs.
 * Stats mockup 2 (2026-11-10, scratchpad build_stats2.py): a slight dark panel behind the stats, Layout
 * (down the black bar beside the picture, one stat a line, or the corner), the line graph, and THIS GAME from [game].
 * [sideBar]: the width in px of the black bar each side of the picture (0: the picture fills the width).
 */
class StatsOverlay(private val activity: Activity, private val wm: WindowManager, private val other: com.joeysretro.joey64.video.OtherWindow? = null, private val withGame: Boolean = false) {
    // [other]: on another screen's window, where there is nothing but the stats (Settings › Video › Other screen, Menu and
    // stats): with Stats off they are Full there, since that is what the screen was given over to. [withGame]: that screen has
    // the game, so they are over it as they are on the device.
    var device = ""
    var driver = ""
    var renderer = ""
    var game: () -> List<GameSetting> = { emptyList() }
    var sideBar: () -> Int = { 0 }
    /** How many of the textures drawn now come from the texture pack, and how many there are (null: no pack on). */
    var texPack: () -> Pair<Int, Int>? = { null }
    /** Whether it charges and how long it still lasts (the game screen's BatteryWatch). */
    var batteryNow: () -> com.joeysretro.joey64.onscreen.BatteryNow = { com.joeysretro.joey64.onscreen.BatteryNow() }
    private val app = "Joey64 ${versionName()} (${BuildConfig.GIT_COMMIT})"
    private val bench = android.system.Os.getenv("N64_BENCH") == "1"
    private val handler = Handler(Looper.getMainLooper())
    private val dp = (other?.context ?: activity).resources.displayMetrics.density
    private val view = StatsView(other?.context ?: activity)
    private var added = false
    /** The other screen went away before Android said so: its window can't be placed any more. */
    var gone: () -> Unit = {}
    private var settings = OnScreen()
    private var lastFrames = 0; private var lastDrawn = 0; private var lastTime = 0L
    private var lastCpu: LongArray? = null
    private val times = FloatArray(128)

    private fun versionName() = try { activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }

    /** Applies [o] (game start, and the hotkey); adds, moves or hides the window. Main thread. */
    fun apply(asked: OnScreen) {
        if (other == null) { place(asked); return }
        try { place(asked) } catch (e: RuntimeException) { // BadTokenException, InvalidDisplayException, or no longer attached
            JLog.w(MainActivity.TAG, "stats: can't place them on the other screen: $e")
            added = false
            gone()
        }
    }

    private fun place(asked: OnScreen) {
        val o = if (other != null && !withGame && asked.stats == StatsMode.Off) asked.copy(stats = StatsMode.Full) else asked
        settings = o
        view.textSp = o.size.sp
        view.sideScale = 1f
        view.lineGraph = o.graph == StatsGraph.Line
        val show = o.stats != StatsMode.Off || bench
        if (!show) { if (added) { wm.removeView(view); added = false }; return }
        val lp = (if (added) view.layoutParams as WindowManager.LayoutParams else WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)).apply {
            gravity = (if (o.corner.top) Gravity.TOP else Gravity.BOTTOM) or (if (o.corner.left) Gravity.START else Gravity.END)
            // tucked into the corner (2026-11-04); on a TV inside the safe area (TV audit 2026-11-29)
            val safe = if (other?.builtIn == false) com.joeysretro.joey64.launcher.layout.Tv.edgePx(other.context) else com.joeysretro.joey64.launcher.layout.Tv.safePx(activity)
            x = (4 * dp).toInt() + safe.first; y = (2 * dp).toInt() + safe.second
            token = other?.token ?: activity.window.decorView.windowToken
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        view.alignRight = !o.corner.left
        if (added) wm.updateViewLayout(view, lp) else { wm.addView(view, lp); added = true; if (other == null) com.joeysretro.joey64.video.HdrDim.attach(view) }
        // The new layout's rows at once, from the last speeds measured (B5: the old rows stayed until the next tick, up
        // to 500 ms, at the new size, so a change grew or shrank the panel and then changed it again).
        if (measured && o.stats != StatsMode.Off) render()
        view.requestLayout(); view.invalidate()
    }

    fun start() { lastTime = 0L; handler.removeCallbacks(tick); handler.post(tick) }
    fun stop() { handler.removeCallbacks(tick) }
    fun destroy() { stop(); if (added) { try { wm.removeViewImmediate(view) } catch (e: Exception) {}; added = false } }   // Immediate: see GameOverlay.destroy

    private val tick = object : Runnable {
        override fun run() {
            sample()
            handler.postDelayed(this, 500)
        }
    }

    private fun sample() {
        val now = SystemClock.elapsedRealtime()
        val frames = NativeBridge.framesRun()
        val drawn = NativeBridge.framesDrawn()
        val target = NativeBridge.contentFps()
        if (lastTime != 0L && now > lastTime) {
            val vps = (frames - lastFrames) * 1000.0 / (now - lastTime)
            val fps = (drawn - lastDrawn) * 1000.0 / (now - lastTime)
            // Speed over the last 2 s (4 samples), not one 0.5 s window: a window holds whole frames and the Handler
            // stretches it a few ms, so one window wobbled about 3% and a full-speed game read 99% (RP5, 2026-12-07).
            val (oldFrames, oldTime) = speedRing[speedAt]
            val span = if (oldTime != 0L && now > oldTime) oldFrames to oldTime else lastFrames to lastTime
            val speedVps = (frames - span.first) * 1000.0 / (now - span.second)
            val speed = if (target > 0) speedVps * 100 / target else 0.0
            // Kept while hidden too, so the hotkey turning the stats on shows today's speeds at once ([apply]).
            lastVps = vps; lastFps = fps; lastSpeed = speed; lastTarget = target; measured = true
            // Read every tick, shown or not: it needs the reading before, so a layout that adds CPU has it at once (B5).
            cpuBusy = cpu()
            if (added) {
                // N64_BENCH: the dev counter as before (emulated frames, frames drawn, speed).
                if (settings.stats == StatsMode.Off) view.set(listOf(StatsRow("%.0f FPS | %.0f DL/s | %.0f%% SPEED".format(vps, fps, speed))), null, 0, target, false)
                else render()
            }
        }
        if (lastTime == 0L) speedRing.fill(0 to 0L)
        speedRing[speedAt] = frames to now; speedAt = (speedAt + 1) % speedRing.size
        lastFrames = frames; lastDrawn = drawn; lastTime = now
    }

    /** The last 4 samples' (framesRun, time), oldest at [speedAt]; cleared when sampling starts again. */
    private val speedRing = Array(4) { 0 to 0L }
    private var speedAt = 0

    private var lastVps = 0.0; private var lastFps = 0.0; private var lastSpeed = 0.0; private var lastTarget = 0.0
    private var measured = false
    private var cpuBusy: Int? = null

    /** The rows for the settings in use, from the last speeds measured and fresh readings of the rest. */
    private fun render() {
        val vps = lastVps; val fps = lastFps; val speed = lastSpeed; val target = lastTarget
        val lines = settings.lines
        // The graph's span: the last second of frames (60 bars at 60 Hz).
        val span = if (target > 0) Math.round(target).toInt().coerceIn(1, times.size) else 60
        var count = 0
        var bars: FloatArray? = null
        if (StatsLine.Graph in lines) { bars = FloatArray(span); count = NativeBridge.frameTimes(bars) }
        val summary = bars?.let { StatsText.frameSummary(it, count) }
        val bat = if (StatsLine.Battery in lines) battery() else null to null
        val now = if (StatsLine.Battery in lines) batteryNow() else com.joeysretro.joey64.onscreen.BatteryNow()
        val mem = ram()
        val s = StatsSample(fps = fps, vps = vps, speed = speed, frameMs = summary?.first, slowestMs = summary?.second,
            cpu = if (StatsLine.Load in lines) cpuBusy else null, gpu = if (StatsLine.Load in lines) gpu() else null,
            battery = bat.first, heatC = bat.second, charging = now.charging, minutesLeft = now.minutes,
            clock = if (StatsLine.Clock in lines) com.joeysretro.joey64.onscreen.clockNow(activity) else "", ramUsedGb = mem?.first, ramTotalGb = mem?.second,
            device = device, driver = driver, renderer = renderer, app = app,
            game = if (StatsLine.Game in lines) game() else emptyList(), texPack = if (StatsLine.TexPack in lines) texPack() else null)
        val words = com.joeysretro.joey64.launcher.text.ContextWords(activity)
        val sideRows = StatsText.sideRows(words, s, lines)
        // Always one stat a line (statsbg mockup 2026-12-14: no Layout row). With a black bar the text is made
        // smaller to fit it and its gap to the edge (the window sits 4 dp in), down to Small's; without one the rows sit
        // over the picture at Position's corner. AMOLED black: no panel while they fit in the bar.
        val bar = sideBar()
        val inBar = bar > 0 && view.fitSide(sideRows, bar - 6 * dp)
        view.black = settings.background == StatsBackground.Black && inBar
        view.set(sideRows, bars, count, target, true)
    }

    // ---- readings ---------------------------------------------------------------------------

    private fun cpu(): Int? {
        val line = try { RandomAccessFile("/proc/stat", "r").use { it.readLine() } } catch (e: Exception) { null }
        val cur = StatsText.parseCpuLine(line) ?: return null
        val busy = lastCpu?.let { StatsText.cpuBusy(it, cur) }
        lastCpu = cur
        return busy
    }

    /** Adreno (kgsl, read on the Thor); the Mali path is the common one, not checked on a device yet. */
    private fun gpu(): Int? = GPU_FILES.firstNotNullOfOrNull { f ->
        try { if (File(f).canRead()) StatsText.parsePercent(File(f).readText()) else null } catch (e: Exception) { null }
    }

    private fun battery(): Pair<Int?, Double?> {
        val i: Intent = activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null to null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return (if (level >= 0 && scale > 0) level * 100 / scale else null) to (if (temp != Int.MIN_VALUE) temp / 10.0 else null)
    }

    private fun ram(): Pair<Double, Double>? {
        if (StatsLine.Ram !in settings.lines) return null
        val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val gb = 1024.0 * 1024 * 1024
        return (mi.totalMem - mi.availMem) / gb to mi.totalMem / gb
    }

    private companion object {
        val GPU_FILES = listOf("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage", "/sys/kernel/gpu/gpu_busy")
    }
}

/**
 * Draws the stats on the slight dark panel (mockup 2: rgba(8,12,28,.55), 8 dp corners). In the corner: the rows
 * (white, the quieter ones grey) with a dark shadow, as built. Down the side ([side]): name left in grey, number
 * right in white, at 12/13 of the corner's size, the small THIS GAME heading and the quiet lines smaller, no shadow.
 * The frame times as a line (green, red where a frame was slow) or bars; dashed: one refresh; top: two.
 */
private class StatsView(context: Context) : View(context) {
    var textSp = 13f
        set(v) {
            field = v
            val px = v * resources.displayMetrics.scaledDensity
            paint.textSize = px; dim.textSize = px
            val b = px * 12f / 13f * sideScale
            sName.textSize = b; sValue.textSize = b; sHead.textSize = b * 10.5f / 12f; sQuiet.textSize = b * 11f / 12f
        }
    /** Down the side: the text this much smaller, to fit the black bar (Auto; [fitSide]). */
    var sideScale = 1f
        set(v) { field = v; if (v >= 1f) tight = false; textSp = textSp }
    /** Down the side at the smallest text and still too wide: less padding, no spare (Auto; [fitSide]). */
    private var tight = false
    var alignRight = true
    var lineGraph = true
    /** AMOLED black in the black bar: no panel behind the stats. */
    var black = false
        set(v) { if (v != field) { field = v; invalidate() } }
    var side = false
        private set
    private val density = resources.displayMetrics.density
    // Tabular digits (every digit one width, as the figure-space padding assumes) on fonts that have both kinds.
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); fontFeatureSettings = "tnum"
        setShadowLayer(3 * density, 0f, 0f, Color.BLACK)
    }
    private val dim = Paint(paint).apply { color = DIM; typeface = Typeface.DEFAULT; setShadowLayer(3 * density, 0f, 0f, Color.BLACK) }
    private val sName = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DIM; typeface = Typeface.DEFAULT }
    private val sValue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); fontFeatureSettings = "tnum" }
    private val sHead = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = HEAD; typeface = Typeface.DEFAULT; letterSpacing = 0.03f }
    private val sQuiet = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DIM; typeface = Typeface.DEFAULT }
    private val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(140, 8, 12, 28) }
    private val bar = Paint()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f * density; strokeCap = Paint.Cap.ROUND }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; alpha = 128; strokeWidth = density; style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(3 * density, 2 * density), 0f)
    }
    private var rows: List<StatsRow> = emptyList()
    /** The corner's widest text so far for these rows: the panel only grows, so its padding stays even. */
    private var cornerW = 0f
    private var bars: FloatArray? = null
    private var count = 0
    private var refreshMs = 1000.0 / 60

    init { textSp = 13f }

    fun set(rows: List<StatsRow>, bars: FloatArray?, count: Int, contentFps: Double, side: Boolean) {
        if (side != this.side || rows.size != this.rows.size) cornerW = 0f
        val relayout = side != this.side || rows.size != this.rows.size ||
            rows.zip(this.rows).any { (a, b) -> a.text.length != b.text.length || a.value?.length != b.value?.length }
        this.rows = rows; this.bars = bars; this.count = count; this.side = side
        if (contentFps > 0) refreshMs = 1000.0 / contentFps
        if (relayout) requestLayout()
        invalidate()
    }

    // ---- the corner (mockup 2 screen 3: panel padding 6 x 8) ----
    private val lineH get() = paint.fontSpacing
    private val graphW get() = 150f / 13f * textSp * density
    private val graphH get() = 26f / 13f * textSp * density
    private val padH get() = 8 * density
    private val padV get() = 6 * density

    // ---- down the side (mockup 2 screen 1: 12 px text, 1.38 lines, 7 px gaps, the graph 84 x 36, padding 6 x 7) ----
    private val base get() = sValue.textSize
    private val sPadH get() = (if (tight) 4 else 7) * density

    /**
     * The side panel's content width: the widest line; with a graph at least the mockup's 84 at 12 (without one, Simple's
     * two lines, that minimum made the panel wider than the Flip's 4:3 bar, 2026-12-06 item 61).
     */
    private fun sideContent(rows: List<StatsRow>): Float {
        var w = if (rows.any { it.graph }) base * 7f else 0f
        for (r in rows) w = maxOf(w, when {
            r.value != null -> sName.measureText(r.text) + (if (tight) 4 else 6) * density + sValue.measureText(r.value)
            r.heading -> sHead.measureText(r.text)
            r.dim -> sQuiet.measureText(r.text)
            else -> 0f
        })
        return w + (if (tight) 0 else 4) * density // spare, so a number growing a digit doesn't move the window each tick
    }

    /** The side panel's width for [rows]. */
    private fun sideWidth(rows: List<StatsRow>): Float = sideContent(rows) + 2 * sPadH

    /**
     * Auto: true when [rows] fit in [room] px down the side, at the size in use, or else made smaller in steps, no
     * smaller than Small's side text (11 sp in the corner, so 10.2 sp). The size only shrinks during a play; [sideScale]
     * goes back to 1 with the settings ([StatsOverlay.apply]). At the smallest size, still too wide: the padding narrows
     * ([tight]). False: too wide even then.
     */
    fun fitSide(rows: List<StatsRow>, room: Float): Boolean {
        if (sideWidth(rows) <= room) return true
        // No smaller than Small's side text, or the size picked when that is smaller (Extra small).
        val min = minOf(11f, textSp) / textSp
        var s = sideScale
        while (s > min) {
            s = maxOf(min, s - 0.04f)
            sideScale = s
            if (sideWidth(rows) <= room) return true
        }
        tight = true
        requestLayout()
        return sideWidth(rows) <= room
    }

    private fun sideRowH(r: StatsRow) = when {
        r.graph -> base * 36f / 12f + 7 * density
        r.gap -> base * 7f / 12f
        r.dim -> sQuiet.textSize * 1.3f
        else -> base * 1.38f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (rows.isEmpty()) { setMeasuredDimension(0, 0); return }
        if (side) {
            setMeasuredDimension(sideWidth(rows).toInt(), (rows.sumOf { sideRowH(it).toDouble() }.toFloat() + 2 * padV).toInt())
            return
        }
        var w = 0f; var h = 0f
        for (r in rows) {
            if (r.graph) { w = maxOf(w, graphW); h += graphH + 6 * density }
            else { w = maxOf(w, (if (r.dim) dim else paint).measureText(r.text)); h += lineH }
        }
        // The widest so far, so a number growing a digit doesn't move the window each tick. It was a fixed 12 dp spare,
        // all of it left of right-aligned text: the left gap looked wider than the right (player, 2026-12-05).
        cornerW = maxOf(cornerW, w)
        setMeasuredDimension(kotlin.math.ceil(cornerW + 2 * padH).toInt(), (h + 2 * padV).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (rows.isEmpty()) return
        val r8 = 8 * density
        if (!black) canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r8, r8, panel)
        if (side) drawSide(canvas) else drawCorner(canvas)
    }

    private fun drawCorner(canvas: Canvas) {
        var y = padV
        val right = width - padH
        for (r in rows) {
            if (r.graph) {
                y += 3 * density
                drawGraph(canvas, if (alignRight) right - graphW else padH, y, graphW, graphH)
                y += graphH + 3 * density
                continue
            }
            val p = if (r.dim) dim else paint
            val x = if (alignRight) right - p.measureText(r.text) else padH
            canvas.drawText(r.text, x, y - p.ascent(), p)
            y += lineH
        }
    }

    private fun drawSide(canvas: Canvas) {
        var y = padV
        val left = sPadH
        val right = width - sPadH
        for (r in rows) {
            val h = sideRowH(r)
            when {
                r.graph -> drawGraph(canvas, left, y + 4 * density, right - left, base * 36f / 12f)
                r.gap -> {}
                r.value != null -> {
                    val baseline = y + (h - (sValue.descent() - sValue.ascent())) / 2 - sValue.ascent()
                    canvas.drawText(r.text, left, baseline, sName)
                    canvas.drawText(r.value, right - sValue.measureText(r.value), baseline, sValue)
                }
                else -> {
                    val p = if (r.heading) sHead else sQuiet
                    canvas.drawText(r.text, left, y + (h - (p.descent() - p.ascent())) / 2 - p.ascent(), p)
                }
            }
            y += h
        }
    }

    private fun drawGraph(canvas: Canvas, left: Float, top: Float, gw: Float, gh: Float) {
        val b = bars ?: return
        val top33 = refreshMs * 2 // the graph's full height: two refreshes
        bar.color = Color.argb(90, 0, 0, 0)
        canvas.drawRect(left, top, left + gw, top + gh, bar)
        // Newest on the right; a short run (game just started) fills from the right.
        val start = b.size - count
        if (lineGraph) {
            val dx = gw / (b.size - 1).coerceAtLeast(1)
            fun yOf(v: Float) = top + gh - (v / top33).toFloat().coerceIn(0f, 1f) * gh
            for (i in 1 until count) {
                stroke.color = if (StatsText.slow(b[i], refreshMs) || StatsText.slow(b[i - 1], refreshMs)) SLOW else ON_TIME
                canvas.drawLine(left + (start + i - 1) * dx, yOf(b[i - 1]), left + (start + i) * dx, yOf(b[i]), stroke)
            }
        } else {
            val w = gw / b.size.coerceAtLeast(1)
            for (i in 0 until count) {
                val v = b[i]
                val bh = (v / top33).toFloat().coerceIn(0.05f, 1f) * gh
                bar.color = if (StatsText.slow(v, refreshMs)) SLOW else ON_TIME
                val x = left + (start + i) * w
                canvas.drawRect(x, top + gh - bh, x + w - 0.6f * density.coerceAtMost(1f), top + gh, bar)
            }
        }
        val y = top + gh - (refreshMs / top33).toFloat() * gh
        canvas.drawLine(left, y, left + gw, y, line)
    }

    private companion object {
        // The mockup's colours: grey lines #C9CFE4, heading #8C96B8, on time #9FE0A8, slow #F28B82.
        val DIM = Color.rgb(0xC9, 0xCF, 0xE4)
        val HEAD = Color.rgb(0x8C, 0x96, 0xB8)
        val ON_TIME = Color.rgb(0x9F, 0xE0, 0xA8)
        val SLOW = Color.rgb(0xF2, 0x8B, 0x82)
    }
}
