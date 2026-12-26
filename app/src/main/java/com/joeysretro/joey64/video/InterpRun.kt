package com.joeysretro.joey64.video

import androidx.annotation.StringRes
import com.joeysretro.joey64.R

/**
 * Interpolation over one play, from the host's word on it ([com.joeysretro.joey64.NativeBridge.interpolationState]) once a second: when to
 * say it is off, and what the session's report carries. [engine] as Settings has it, [asked] 60 or 120.
 */
internal class InterpRun(private val engine: String, private val asked: Int) {
    /** Why it turned itself off. [line]: the pop-up's second line. */
    enum class Off(val report: String, @StringRes val line: Int) {
        NotFilled("notFilled", R.string.ingame_interp_off_line),
        /** Not filled, but the GPU was too busy for every picture at some time: says nothing about the game. */
        DeviceBusy("deviceBusy", R.string.ingame_interp_off_line),
        Behind("behind", R.string.ingame_interp_off_behind),
        Gpu("gpu", R.string.video_interp_ls_driver),
    }

    private var off: Off? = null
    private var offAt = -1L
    private var isOff = false
    private var backAt = -1L
    private var step = 0
    private var stepAt = -1L
    private var ran120 = false
    private var at60 = false        // 120 is tried again after a while at 60

    /** [seconds] of play so far. The reason when it turned off for the first time in this play, else null. */
    fun sample(state: Int, seconds: Long): Off? {
        if (state and 256 != 0) ran120 = true
        val s = state shr 4 and 3
        at60 = s != 0
        if (s != 0 && step == 0) { step = s; stepAt = seconds }
        val now = when (state and 3) {
            1 -> if (state and 512 != 0) Off.DeviceBusy else Off.NotFilled
            2 -> Off.Behind
            3 -> Off.Gpu
            else -> null
        }
        if (now == null && isOff && backAt < 0) backAt = seconds
        isOff = now != null
        if (now == null || off != null) return null
        off = now; offAt = seconds
        return now
    }

    companion object {
        /** The report of a play our engine was picked for and left out of because of the texture pack: the pack is why, not the game. */
        fun packOn(engine: String, asked: Int): Map<String, Any> =
            mapOf("interp.engine" to engine, "interp.asked" to asked, "interp.off" to "texturePack")
    }

    /** For the session's settings. The rate is the one it ran at: 60 when 120 was picked but never ran, or was left and not gone back to. */
    fun report(): Map<String, Any> = buildMap {
        put("interp.engine", engine)
        put("interp.asked", asked)
        put("interp.rate", if (ran120 && !at60) 120 else 60)
        if (step != 0) { put("interp.to60", listOf("waits", "behind", "notFilled")[step - 1]); put("interp.to60At", stepAt) }
        put("interp.off", off?.report ?: "no")
        if (off != null) {
            put("interp.offAt", offAt)
            put("interp.retry", if (backAt < 0) "none" else if (isOff) "offAgain" else "stayed")
            if (backAt >= 0) put("interp.backAt", backAt)
        }
    }
}
