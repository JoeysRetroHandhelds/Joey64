package com.joeysretro.joey64.companion

import android.graphics.Bitmap

/**
 * A map whose brightest parts are still dark can't be told from the sky behind it. Every such map is raised by one
 * factor, so that its bright tenth begins at [LIFTED]; a map that starts brighter than [DARK] stays exactly as drawn.
 */
internal object MapLight {
    private const val DARK = 50
    private const val LIFTED = 96

    fun lifted(map: Bitmap): Bitmap {
        val pixels = IntArray(map.width * map.height)
        map.getPixels(pixels, 0, map.width, 0, 0, map.width, map.height)
        return if (lift(pixels)) Bitmap.createBitmap(pixels, map.width, map.height, Bitmap.Config.ARGB_8888) else map
    }

    /** Whether the map was dark, and is now raised. */
    fun lift(pixels: IntArray): Boolean {
        val bright = bright(pixels)
        if (bright !in 1 until DARK) return false
        val factor = LIFTED.toFloat() / bright
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = p ushr 16 and 255
            val g = p ushr 8 and 255
            val b = p and 255
            // A colour that is bright already goes no further than full, and keeps its hue.
            val by = minOf(factor, 255f / maxOf(r, g, b, 1))
            pixels[i] = p and (255 shl 24) or ((r * by).toInt() shl 16) or ((g * by).toInt() shl 8) or (b * by).toInt()
        }
        return true
    }

    /** The light that nine tenths of the map's own pixels don't pass, from 0 to 255; 0 for a map with none. */
    fun bright(pixels: IntArray): Int {
        val counts = IntArray(256)
        var all = 0
        for (p in pixels) if (p ushr 24 >= 128) {
            counts[(p ushr 16 and 255) * 77 + (p ushr 8 and 255) * 150 + (p and 255) * 29 ushr 8]++
            all++
        }
        var under = 0
        for (light in 0..255) {
            under += counts[light]
            if (under > all / 10 * 9) return light
        }
        return 0
    }
}
