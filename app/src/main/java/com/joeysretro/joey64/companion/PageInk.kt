package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.util.WeakHashMap

/** These labels use the default left-aligned paint. The advance also includes
 * space before and after the ink, which can differ even on a single digit. */
internal fun Canvas.drawCenteredText(text: String, x: Float, y: Float, paint: Paint) {
    val ink = Rect()
    paint.getTextBounds(text, 0, text.length, ink)
    drawText(text, x - (ink.left + ink.right) * .5f, y, paint)
}

internal fun Canvas.drawCenteredImage(image: Bitmap, src: Rect?, center: Float, top: Float,
                                      width: Float, height: Float, paint: Paint) {
    val left = PageInk.start(image, center, width, src)
    drawBitmap(image, src, RectF(left, top, left + width, top + height), paint)
}

/** A row can mix different atlas slices and sizes. Measure without drawing
 * first so the same shift applies to every tile, including internal spaces. */
internal class PageStrip(private val canvas: Canvas, private val paint: Paint) {
    fun paddedRow(art: Map<String, Bitmap>, text: String, center: Float, y: Float, scale: Float) {
        var x = 0f
        for (ch in text) {
            if (ch == ' ') {
                x += 6*scale
                continue
            }
            val image = art.getValue("@padded/"+ch)
            tile(image,x,y-6*scale,image.width*scale,12*scale)
            x += image.width*scale
        }
        draw(center)
    }

    private var bounds = PageInk()
    private val tiles = mutableListOf<Tile>()
    private data class Tile(val image: Bitmap, val src: Rect?, val box: RectF)

    fun tile(image: Bitmap, x: Float, y: Float, w: Float, h: Float, src: Rect? = null) {
        bounds.add(image, x, w, src)
        tiles.add(Tile(image, src, RectF(x, y, x + w, y + h)))
    }

    fun reserve(image: Bitmap, x: Float, width: Float) = bounds.add(image, x, width)

    fun shift(center: Float) = bounds.shift(center)

    fun atlas(text: String, sheet: Bitmap, glyphs: Map<Char, Rect>, center: Float,
              y: Float, scaleX: Float, scaleY: Float, gap: Float) {
        var x = 0f
        for (ch in text) {
            val src = glyphs.getValue(ch)
            val w = src.width()*scaleX
            val h = src.height()*scaleY
            tile(sheet,x,y-h/2,w,h,src)
            x += w+gap
        }
        draw(center)
    }

    fun draw(center: Float) {
        val shift = shift(center)
        for ((image, src, box) in tiles) {
            box.offset(shift, 0f)
            canvas.drawBitmap(image, src, box, paint)
        }
        tiles.clear()
        bounds = PageInk()
    }
}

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

    /** Billiard numbers are printed on opaque white squares inside white discs. */
    fun addDarkNumber(image: Bitmap, width: Float) {
        val number = synchronized(cache) {
            val slices = cache.getOrPut(image) { mutableMapOf() }
            if (-2L !in slices) {
                slices[-2L] = measure(image.width,image.height) { x,y ->
                    val pixel = image.getPixel(x,y)
                    if ((pixel and 255) < 128) pixel else 0
                }
            }
            slices[-2L]
        }
        if (number != null) add(0f,width,number)
    }

    /** After a counterclockwise quarter turn, source rows run left to right. */
    fun addQuarterTurn(image: Bitmap, x: Float, width: Float) {
        val rows = synchronized(cache) {
            val slices = cache.getOrPut(image) { mutableMapOf() }
            if (-1L !in slices) {
                slices[-1L] = measure(image.height,image.width) { u,v -> image.getPixel(v,u) }
            }
            slices[-1L]
        }
        if (rows != null) add(x,width,rows)
    }

    fun shift(center: Float) = if (left <= right) center - (left + right) / 2 else 0f
    fun gapTo(next: PageInk, fallback: Float): Float =
        if (right.isFinite() && next.left.isFinite()) (right + next.left) / 2 else fallback
    fun include(row: PageInk, offset: Float) {
        left = minOf(left,row.left+offset)
        right = maxOf(right,row.right+offset)
    }

    fun fit(limit: Float) = if (right-left > limit) limit/(right-left) else 1f

    /** Locate a row before adding a symmetric sampling border to its glyphs. */
    fun digitRow(digits: List<Bitmap>, center: Float, scale: Float, pitch: Float? = null,
                 stamp: (Bitmap, Float) -> Unit) {
        var x = 0f
        for (digit in digits) {
            val w = digit.width * scale
            add(digit, if (pitch == null) x else x - w / 2, w)
            x += pitch ?: (w + 2 * scale)
        }
        x = shift(center)
        for (digit in digits) {
            val w = digit.width * scale
            stamp(digit, if (pitch == null) x + w / 2 else x)
            x += pitch ?: (w + 2 * scale)
        }
    }

    fun centered(image: Bitmap, x: Float, height: Float) {
        val width = height * image.width / image.height
        add(image, PageInk.start(image, x, width), width)
    }

    data class Edges(val start: Float, val end: Float)

    companion object {
        /** Give the two labels flanking a value equal visible widths. */
        fun widthForInk(image: Bitmap, visible: Float): Float {
            val span = edges(image, null) ?: return visible
            return visible / (span.end - span.start)
        }

        // Immutable decoded pictures have the same lifetime as the page.
        // Copy atlas coordinates as callers reuse their source rectangle.
        private val cache = WeakHashMap<Bitmap, MutableMap<Long, Edges?>>()

        fun measure(width: Int, height: Int, pixel: (Int, Int) -> Int): Edges? {
            fun visible(x: Int) = (0 until height).any { y -> pixel(x, y) ushr 24 >= 128 }
            val first = (0 until width).firstOrNull(::visible) ?: return null
            val last = (width - 1 downTo first).first(::visible)
            return Edges(first.toFloat() / width, (last + 1f) / width)
        }

        fun extent(image: Bitmap): Edges? = edges(image, null)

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
