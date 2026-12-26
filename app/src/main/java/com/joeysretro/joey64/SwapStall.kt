package com.joeysretro.joey64

/**
 * Tells a driver that can't make a swapchain from a window that is changing. The host counts failed creates in a row
 * (NativeBridge.swapchainFails), and besides its try every 250 ms each resize of the window is one more, so a count alone
 * says little: a turn while the game starts can add several in a moment, and a pause leaves an old count standing. So the
 * count must go up at [rises] looks and over [ms], with the game in front on one surface that stays as it is.
 */
class SwapStall(private val ms: Long, private val rises: Int) {
    private var from = -1L
    private var last = 0
    private var seen = 0

    /** The surface came, went or changed its size: what was counted says nothing about the driver any more. */
    fun reset() { from = -1L }

    /** One look at [now] ms with [fails] failed creates in a row. [steady]: in front, on a surface, not paused. True: give the driver up. */
    fun tick(now: Long, fails: Int, steady: Boolean): Boolean {
        if (!steady) { reset(); return false }
        // The first look, or a swapchain (or a new window) since the last one.
        if (from < 0 || fails < last) { from = now; last = fails; seen = 0; return false }
        // The time runs from the last look before the count began to rise, not from an old count.
        if (fails == last) { if (seen == 0) from = now; return false }
        last = fails
        seen++
        return seen >= rises && now - from >= ms
    }
}
