package com.joeysretro.joey64.video

/** Everything here uses the current game window, never the device's nominal orientation. */
internal object PortraitLayout {
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    /** Input changes only affect the touch overlay, never the page or game bounds. */
    fun wanted(enabled: Boolean, single: Boolean,
               resumed: Boolean, playing: Boolean, leaving: Boolean, w: Int, h: Int) =
        enabled && single && resumed && playing && !leaving && w > 0 && h > w

    fun below(w: Int, h: Int, edge: Int, left: Int, right: Int, bottom: Int): Box? {
        if (w <= 0 || h <= w || edge !in 1..999999 || left < 0 || right < 0 || bottom < 0) return null
        val y = ((edge.toLong()*h + 500000)/1000000).toInt()
        if (left >= w || right >= w-left || bottom >= h-y) return null
        return Box(left, y, w-left-right, h-bottom-y)
    }
}
