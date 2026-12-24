package com.joeysretro.joey64.controls

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Whether a pad's triggers can be pressed part way, for the Stick choice "Left stick and triggers" (approved triggers
 * mockup 2026-12-22, screen 3). A pad with no trigger axis only clicks. Some that only click report an axis all the same
 * (it goes from 0 straight to 1), or have one that never moves (a handheld's trigger setting on Digital), so every window
 * that sees the pad notes its triggers here: [CLICKS] presses with nothing between, and it counts as clicking only.
 * One part-way reading settles it the other way.
 */
class TriggerDepth {
    private class Seen { var partWay = false; var clicks = 0; var moved = false; var keys = 0; var l = 0f; var r = 0f }
    private val seen = HashMap<Int, Seen>()
    /** Goes up when a pad's answer changes, so a page showing it draws again. */
    private var changes by mutableIntStateOf(0)

    private inline fun note(s: Seen, block: () -> Unit) { val was = clicksOnly(s); block(); if (clicksOnly(s) != was) changes++ }
    private fun clicksOnly(s: Seen) = !s.partWay && (s.clicks >= CLICKS || (!s.moved && s.keys >= CLICKS))

    /** An L2 / R2 key press from [device]. */
    @Synchronized fun key(device: Int, code: Int) {
        if (code != KeyEvent.KEYCODE_BUTTON_L2 && code != KeyEvent.KEYCODE_BUTTON_R2) return
        seen.getOrPut(device) { Seen() }.let { note(it) { if (!it.moved) it.keys++ } }
    }

    /** The triggers' depths (0-1) from [device]. */
    @Synchronized fun axes(device: Int, l: Float, r: Float) {
        val s = seen.getOrPut(device) { Seen() }
        note(s) { for ((was, now) in listOf(s.l to l, s.r to r)) {
            if (now > REST) s.moved = true
            if (now > REST && now < FULL) s.partWay = true
            if (was <= REST && now >= FULL) s.clicks++
        } }
        s.l = l; s.r = r
    }

    /** Every reading in [e], the ones between two frames too. */
    fun axes(e: MotionEvent) {
        for (h in 0 until e.historySize) axes(e.deviceId,
            maxOf(e.getHistoricalAxisValue(MotionEvent.AXIS_LTRIGGER, h), e.getHistoricalAxisValue(MotionEvent.AXIS_BRAKE, h)),
            maxOf(e.getHistoricalAxisValue(MotionEvent.AXIS_RTRIGGER, h), e.getHistoricalAxisValue(MotionEvent.AXIS_GAS, h)))
        axes(e.deviceId, maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)),
            maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)))
    }

    /** [device]'s triggers, as far as they've been pressed, only click. */
    @Synchronized fun onlyClicked(device: Int): Boolean = changes >= 0 && seen[device]?.let(::clicksOnly) == true

    companion object {
        const val REST = 0.05f
        const val FULL = 0.95f
        const val CLICKS = 3
        /** The one every window shares. */
        val ui = TriggerDepth()

        /** [d] reports both triggers as axes, as a pair of their own or as gas and brake. */
        fun hasAxes(d: InputDevice): Boolean =
            (d.getMotionRange(MotionEvent.AXIS_LTRIGGER) ?: d.getMotionRange(MotionEvent.AXIS_BRAKE)) != null &&
                (d.getMotionRange(MotionEvent.AXIS_RTRIGGER) ?: d.getMotionRange(MotionEvent.AXIS_GAS)) != null

        /** [d]'s triggers only click. False for a pad that isn't connected ([d] null): nothing says it can't. */
        fun onlyClicks(d: InputDevice?): Boolean = d != null && (!hasAxes(d) || ui.onlyClicked(d.id))
    }
}
