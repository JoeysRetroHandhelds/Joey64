package com.joeysretro.joey64.video

import com.joeysretro.joey64.touch.PortraitSize
import com.joeysretro.joey64.touch.TouchLayouts
import com.joeysretro.joey64.touch.TouchSettings
import com.joeysretro.joey64.touch.TouchShow

/** Everything here uses the current game window, never the device's nominal orientation. */
internal object PortraitLayout {
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    /** Finger activity must never move the picture. */
    fun wanted(enabled: Boolean, single: Boolean,
               resumed: Boolean, playing: Boolean, leaving: Boolean, w: Int, h: Int) =
        enabled && single && resumed && playing && !leaving && w > 0 && h >= w

    /** Use the placed faces, including edited sizes, so changing the page never moves a control. */
    fun fitPage(box: Box, w: Int, h: Int, settings: TouchSettings?): Box {
        if (settings == null || settings.show == TouchShow.Never ||
            !settings.pageSize.scaled(w, h)) return box
        val width = w.toFloat()
        val height = h.toFloat()
        val gap = 10f * width / TouchLayouts.UNITS
        val top = settings.resolved(true, width, height).filterNot { it.hidden }.minOfOrNull {
            val face = TouchLayouts.place(it, width, height, true)
            face.cy - face.h / 2
        } ?: return box
        // A custom layout may even cover the game. Keep a page available in that case.
        if (top <= box.top) return box
        val room = (top - box.top - minOf(gap, (top - box.top) / 4)).toInt().coerceIn(1, box.height)
        // Keep the same aspect as the sample page on a tall phone.
        val pageWidth = minOf(box.width, (room * 54L / 55).toInt().coerceAtLeast(1))
        if (pageWidth * 3L < w) return box
        return Box(box.left + (box.width - pageWidth) / 2, box.top, pageWidth, room)
    }

    // Preview the portrait 4:3 window in either menu orientation. During play the actual
    // video edge and insets can leave less room, so fitPage also checks the final width.
    fun sizes(settings: TouchSettings, width: Int, height: Int): List<PortraitSize> {
        val w = minOf(width, height)
        val h = maxOf(width, height)
        val top = (w * .75f + h * .048f).toInt()
        val area = Box(0, top, w, h - top)
        val preview = settings.copy(pageSize = PortraitSize.Scaled, show = TouchShow.NoController)
        return if (w > 0 && top < h && fitPage(area, w, h, preview) != area) PortraitSize.entries
            else listOf(PortraitSize.Automatic, PortraitSize.Full)
    }

    fun below(w: Int, h: Int, edge: Int, left: Int, right: Int, bottom: Int): Box? {
        if (w <= 0 || h < w || edge !in 1..999999 || left < 0 || right < 0 || bottom < 0) return null
        val y = ((edge.toLong()*h + 500000)/1000000).toInt()
        if (left >= w || right >= w-left || bottom >= h-y) return null
        return Box(left, y, w-left-right, h-bottom-y)
    }
}
