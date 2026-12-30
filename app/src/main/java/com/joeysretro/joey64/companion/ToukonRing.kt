package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Toukon Road singles. The four damage counters at each corner have different maxima in the two games. */
internal object ToukonRing {
    fun title(c: Canvas, image: Bitmap) {
        val crop = if (image.height == 192) Rect(14, 0, 306, 192) else Rect(22, 0, 298, 240)
        c.drawBitmap(image, crop, RectF(0f, 0f, 1240f, 1080f), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        ring(c, art, values, 120)

    fun second(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        ring(c, art, values, 135)

    private fun ring(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, maximum: Int) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in 0..7) {
            val x = i % 2 * 620f
            val y = i / 2 * 270f
            c.drawBitmap(art.getValue("mat$i"), null, RectF(x, y, x + 620, y + 270), p)
        }
        fun corner(name: String, y: Float, color: Int) {
            p.color = 0xee0a1324.toInt()
            c.drawRect(60f, y, 1180f, y + 178, p)
            p.color = color
            c.drawRect(60f, y, 76f, y + 178, p)
            c.drawBitmap(art.getValue(name), null, RectF(96f, y + 29, 576f, y + 149), p)
            for (i in 0..3) {
                val top = y + 23 + 36 * i
                p.color = 0xff48505b.toInt()
                c.drawRect(612f, top, 1140f, top + 24, p)
                p.color = color
                c.drawRect(612f, top, 612f + 528f * values.getValue(name + i) / maximum, top + 24, p)
            }
        }
        corner("red", 40f, 0xffff5440.toInt())
        corner("blue", 862f, 0xff49acff.toInt())
    }
}
