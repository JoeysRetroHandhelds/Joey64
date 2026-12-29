package com.joeysretro.joey64.video

/** Everything here uses the current game window, never the device's nominal orientation. */
internal object PortraitLayout {
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    /** A touch owns the space until player one uses a controller, even across rotation. */
    class Input {
        var pad: Int? = null
            private set
        private var touched = false

        fun touch() { touched = true; pad = null }
        fun press(id: Int) { touched = false; pad = id }
        fun connected(first: Int?) { if (!touched) pad = first }
        fun clear() { pad = null }
    }

    /** Explicit assignments take priority. On a phone the unclaimed pad fills the built-in slot. */
    fun firstPad(players: Map<Int, Int>, phoneSlot: Boolean): Int? =
        players.entries.firstOrNull { it.value == 0 }?.key
            ?: players.entries.firstOrNull { phoneSlot && it.value == UNASSIGNED }?.key

    const val UNASSIGNED = -2

    fun wanted(enabled: Boolean, controller: Boolean, touch: Boolean, single: Boolean,
               resumed: Boolean, playing: Boolean, leaving: Boolean, w: Int, h: Int) =
        enabled && controller && !touch && single && resumed && playing && !leaving && w > 0 && h > w

    fun below(w: Int, h: Int, edge: Int, left: Int, right: Int, bottom: Int): Box? {
        if (w <= 0 || h <= w || edge !in 1..999999 || left < 0 || right < 0 || bottom < 0) return null
        val y = ((edge.toLong()*h + 500000)/1000000).toInt()
        if (left >= w || right >= w-left || bottom >= h-y) return null
        return Box(left, y, w-left-right, h-bottom-y)
    }
}
