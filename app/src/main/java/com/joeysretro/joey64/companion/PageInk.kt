package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Rect
import java.util.WeakHashMap

/** Horizontal extent of a picture or a run of glyphs. Keep the original
 * advances inside the run, then translate it once using its visible edges. */
internal class PageInk {
    private var left = Float.POSITIVE_INFINITY
    private var right = Float.NEGATIVE_INFINITY

    fun add(x: Float, width: Float, edges: Edges) {
        left = minOf(left, x + width * edges.start)
        right = maxOf(right, x + width * edges.end)
    }

    fun add(image: Bitmap, x: Float, width: Float, src: Rect? = null) {
        edges(image, src)?.let { add(x, width, it) }
    }

    fun shift(center: Float) = if (left <= right) center - (left + right) / 2 else 0f

    data class Edges(val start: Float, val end: Float)

    companion object {
        // Immutable decoded pictures have the same lifetime as the page.
        // Copy atlas coordinates as callers reuse their source rectangle.
        private val cache = WeakHashMap<Bitmap, MutableMap<Long, Edges?>>()

        fun measure(width: Int, height: Int, pixel: (Int, Int) -> Int): Edges? {
            fun visible(x: Int) = (0 until height).any { y -> pixel(x, y) ushr 24 >= 128 }
            val first = (0 until width).firstOrNull(::visible) ?: return null
            val last = (width - 1 downTo first).first(::visible)
            return Edges(first.toFloat() / width, (last + 1f) / width)
        }

        private fun edges(image: Bitmap, src: Rect?): Edges? = synchronized(cache) {
            val l = src?.left ?: 0
            val t = src?.top ?: 0
            val w = src?.width() ?: image.width
            val h = src?.height() ?: image.height
            val key = (l.toLong() shl 48) or (t.toLong() shl 32) or (w.toLong() shl 16) or h.toLong()
            val slices = cache.getOrPut(image) { mutableMapOf() }
            if (key !in slices) slices[key] = measure(w, h) { x, y -> image.getPixel(l + x, t + y) }
            slices[key]
        }

        fun start(image: Bitmap, center: Float, width: Float, src: Rect? = null): Float {
            val bounds = edges(image, src) ?: return center - width / 2
            return center - width * (bounds.start + bounds.end) / 2
        }
    }
}
