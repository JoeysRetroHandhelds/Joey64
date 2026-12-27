package com.joeysretro.joey64.video

import android.app.Activity
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge

/**
 * Android's own compositor deadline, for the dev switch N64_PACE_DEADLINE=1 (vk_context.cpp paceFrame: lead floor =
 * max(today's base, deadline + 1.5 ms) in place of GpuRules.PACE_LEAD_US). Read after the game starts and again after
 * a display change; logged every game whatever the switch (pacing review ideas 2 and 7, 2026-12-09).
 * - API 33+: the preferred Choreographer frame timeline's expected presentation minus its deadline, the median of
 *   [SAMPLES] frames. SurfaceFlinger's current work duration: with the game GPU-composed it includes the early-GL wake.
 * - Below 33: Display.getPresentationDeadlineNanos minus 1 ms (SurfaceFlinger's "late" work duration; static).
 * A later measurement never raises the deadline for the same refresh rate (`kept`): measured while the game is behind
 * (after a display change), the timeline gives a two-refresh deadline (30333 us at 60 Hz, 31786 at 61), and a floor of
 * deadline + 1.5 ms then held the game behind for good (adaptive lead, GNL GoldenEye 2026-12-10: 51.4 -> 41.6 fps).
 */
class PaceDeadline(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private var listener: DisplayManager.DisplayListener? = null
    private var stopped = false
    /** The other screen the game is on (GameDisplay): the frame timelines are the device's own screen's, so its display says. */
    var other: Display? = null
        set(d) { if (field === d) return; field = d; frames.end(); if (listener != null) schedule(CHANGE_DELAY_MS) }
    private var lastUs = -1
    /** The lowest deadline measured this play per display and refresh rate (whole Hz): two 60 Hz screens have their own. */
    private val lowest = HashMap<Int, HashMap<Int, Int>>()
    private val frames = PaceSamples(SAMPLES)
    private val measure = Runnable { measureNow() }

    /** The header line (always), then the first measurement once the game's frames are on screen. Main thread. */
    fun start() {
        stopped = false
        val d = display()
        if (d != null) JLog.i(TAG, "pacing: display presentation deadline ${d.presentationDeadlineNanos / 1000} us, " +
            "app vsync offset ${d.appVsyncOffsetNanos / 1000} us, ${"%.2f".format(d.refreshRate)} Hz, API ${Build.VERSION.SDK_INT}")
        schedule(START_DELAY_MS)
        val dm = activity.getSystemService(DisplayManager::class.java) ?: return
        listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            override fun onDisplayChanged(displayId: Int) { if (displayId == (display()?.displayId ?: Display.DEFAULT_DISPLAY)) schedule(CHANGE_DELAY_MS) }
        }.also { dm.registerDisplayListener(it, handler) }
    }

    fun stop() {
        stopped = true
        frames.end()
        handler.removeCallbacks(measure)
        listener?.let { activity.getSystemService(DisplayManager::class.java)?.unregisterDisplayListener(it) }
        listener = null
    }

    private fun schedule(delayMs: Long) {
        handler.removeCallbacks(measure)
        handler.postDelayed(measure, delayMs)
    }

    @Suppress("DEPRECATION")
    private fun display(): Display? = other ?: if (Build.VERSION.SDK_INT >= 30) activity.display else activity.windowManager.defaultDisplay

    private fun measureNow() {
        if (stopped) return
        if (Build.VERSION.SDK_INT >= 33 && other == null) {
            sampleFrame(frames.begin(screen()))
        } else {
            val d = display() ?: return
            publish(((d.presentationDeadlineNanos - 1_000_000L) / 1000).toInt(), "display", PaceScreen.of(d))
        }
    }

    private fun screen() = PaceScreen.of(display())

    /** One frame of measurement [run]: a callback still under way when the game changed screens belongs to none. */
    private fun sampleFrame(run: Int) {
        if (Build.VERSION.SDK_INT < 33 || stopped || other != null) return
        Choreographer.getInstance().postVsyncCallback { data ->
            val t = data.preferredFrameTimeline
            val on = screen()
            when (val s = frames.add(run, on, t.expectedPresentationTimeNanos - t.deadlineNanos)) {
                PaceSamples.OLD -> if (frames.runs(run)) schedule(CHANGE_DELAY_MS) // the screen or its rate changed under it
                PaceSamples.MORE -> if (!stopped) sampleFrame(run)
                else -> publish((s / 1000).toInt(), "choreographer", on)
            }
        }
    }

    private fun publish(measured: Int, source: String, on: PaceScreen) {
        if (stopped || measured <= 0) return
        val hz = on.hz
        val us = kept(lowest.getOrPut(on.id) { HashMap() }, hz, measured)
        NativeBridge.setPaceDeadline(us)
        if (us != lastUs || us != measured) JLog.i(TAG, "pacing: Android deadline $us us ($source" +
            (if (us != measured) ", measured $measured us, kept this play's lowest at $hz Hz)" else ")"))
        lastUs = us
    }

    companion object {
        /** The refresh rate the kept deadline is filed under: the panel's mode, not Display.refreshRate, which on
         *  Android 14 is this app's render rate (a 30 fps game on a 61 Hz panel reads 30.5 Hz: a new key with no lowest). */
        internal fun keyHz(modeHz: Float, renderHz: Float): Int = Math.round(if (modeHz > 0f) modeHz else renderHz)
        /** The deadline to use: the lowest measured so far at this refresh rate (0 = unknown, taken as measured). */
        internal fun kept(lowest: MutableMap<Int, Int>, hz: Int, measured: Int): Int {
            if (hz <= 0) return measured
            val us = minOf(lowest[hz] ?: measured, measured)
            lowest[hz] = us
            return us
        }
        private const val TAG = "Joey64"
        private const val SAMPLES = 30
        /** After the game's first frames, so a GPU-composed layer's early-GL deadline is what the timeline shows. */
        private const val START_DELAY_MS = 3000L
        private const val CHANGE_DELAY_MS = 1000L
    }
}

/** The screen a deadline belongs to, at its refresh rate (whole Hz). */
internal data class PaceScreen(val id: Int, val hz: Int) {
    companion object {
        fun of(d: Display?) = PaceScreen(d?.displayId ?: Display.DEFAULT_DISPLAY, PaceDeadline.keyHz(d?.mode?.refreshRate ?: 0f, d?.refreshRate ?: 0f))
    }
}

/**
 * The frames of one measurement, [count] of them on one screen. A frame callback can't be called back, so each names its
 * measurement: one from before the game changed screens, or on another screen or rate than it began on, isn't counted.
 */
internal class PaceSamples(private val count: Int) {
    private val leads = ArrayList<Long>()
    private var run = 0
    private var on: PaceScreen? = null

    /** A new measurement on [screen]; the one before it ends. */
    fun begin(screen: PaceScreen): Int { end(); on = screen; return run }
    fun end() { run++; on = null; leads.clear() }
    fun runs(of: Int) = of == run && on != null

    /** The median lead (ns) once there are enough, [MORE] until then, [OLD] when this frame isn't the measurement's. */
    fun add(of: Int, screen: PaceScreen, leadNs: Long): Long {
        if (!runs(of) || screen != on) return OLD
        if (leadNs in 1..MAX_NS) leads.add(leadNs)
        if (leads.size < count) return MORE
        leads.sort()
        return leads[leads.size / 2].also { end() }
    }

    companion object {
        const val MORE = 0L
        const val OLD = -1L
        private const val MAX_NS = 100_000_000L
    }
}
