package com.joeysretro.joey64.video

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * Reads whether the screen runs at 100 Hz or more into [VideoKey.highRefresh] (Frame pacing's default follows it): the
 * fastest of the screen's modes at its current size that the game window would pick ([gameRate]), not the rate it happens to run at now, which on screens that
 * change their rate (60 Hz while idle, 120 Hz in motion) gave a different default from one start to the next (review
 * 2026-11-15).
 */
object ScreenRefresh {
    fun update(ctx: Context) {
        val d = ctx.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        val now = d?.mode
        if (now != null && now.physicalWidth > 0 && now.physicalHeight > 0)
            VideoKey.screenShape = maxOf(now.physicalWidth, now.physicalHeight).toFloat() / minOf(now.physicalWidth, now.physicalHeight)
        val modes = d?.supportedModes?.filter { now == null || (it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight) }
        val hz = modes?.maxOfOrNull { it.refreshRate } ?: d?.refreshRate ?: 0f
        // Every rate the screen offers at this size, alternatives included (the Odin 2 Portal lists 60 with 120 as its alternative).
        val rates = modes?.flatMap { m -> listOf(m.refreshRate) + (if (android.os.Build.VERSION.SDK_INT >= 31) m.alternativeRefreshRates.toList() else emptyList()) }
            ?: listOf(hz)
        VideoKey.bfiModes = rates.any { VideoKey.bfiRate(it) }
        // Frame pacing Auto and its "on this N Hz screen" go by the rate the game will run at (settings audit 2026-12-10,
        // V6): the game window asks only for a whole multiple of 60 Hz (MainActivity.topRefreshMode), so a 60/144 Hz
        // phone plays at 60 Hz, not 144.
        val game = gameRate(modes?.map { it.refreshRate } ?: emptyList(), hz)
        VideoKey.highRefresh = game >= 100f
        VideoKey.screen120 = rates.any { is120(it) }
        VideoKey.screenAt120 = is120(game)
        if (game > 0f) VideoKey.refreshHz = Math.round(game)
        if (hz > 0f) VideoKey.refreshRate = hz
        // The screen this activity is on (a TV has numbers of its own), not always the first one.
        val on = if (android.os.Build.VERSION.SDK_INT >= 30) try { ctx.display } catch (e: UnsupportedOperationException) { null } else null
        Hdr.update(on ?: d)
    }

    private fun is120(hz: Float) = kotlin.math.abs(hz - 120f) < 1f

    /** The fastest of [rates] that is a whole multiple of 60 Hz (as the game window picks), else [fastest]. */
    fun gameRate(rates: List<Float>, fastest: Float): Float =
        rates.filter { val k = Math.round(it / 60f); k >= 1 && kotlin.math.abs(it - 60f * k) < 1f }.maxOrNull() ?: fastest
}
