package com.joeysretro.joey64.video

/**
 * Whether the GPU driver never came back from a call that shows a picture (screen_call.h: the next picture, showing one,
 * making the swapchain). Those calls have no limit of their own, and a real one takes milliseconds. Only time the
 * player sees the game standing counts: with the screen off, or the game behind another app, such a call may wait as
 * long as it likes. So [tick] adds up its own steps instead of reading how old the call is, and starts over with every
 * new call and every [reset] (another surface).
 */
class PresentHang(private val limitMs: Long = LIMIT_MS) {
    private var calls = LongArray(0)
    private var stood = LongArray(0)
    private var last = 0L

    fun reset() { calls = LongArray(0) }

    /** [since] as NativeBridge.screenCalls gives it. The thread that hangs, or -1. */
    fun tick(nowMs: Long, since: LongArray, inFront: Boolean): Int {
        val step = (nowMs - last).coerceIn(0L, MAX_STEP_MS)
        last = nowMs
        if (!inFront) { reset(); return -1 }
        if (calls.size != since.size) { calls = since.copyOf(); stood = LongArray(since.size); return -1 }
        for (i in since.indices) {
            stood[i] = if (since[i] != 0L && since[i] == calls[i]) stood[i] + step else 0L
            calls[i] = since[i]
        }
        return stood.indexOfFirst { it >= limitMs }
    }

    companion object {
        /** Twice the 5 s a frame's own GPU work gets. Swapchains took 43 ms at most in 115 of players' starts. */
        const val LIMIT_MS = 10_000L
        /** A step this long at most: a main thread that was held, or a frozen app, isn't the player waiting. */
        const val MAX_STEP_MS = 1_000L
    }
}
