package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Super Bowling stores the final 64 columns after the first 256. Join before scaling. */
internal object BowlRack {
    private val scenes = java.util.WeakHashMap<Bitmap, Bitmap>()

    private fun scene(c: Canvas, left: Bitmap, edge: Bitmap, height: Int, paint: Paint) {
        val joined = scenes.getOrPut(left) {
            val width = left.width + edge.width
            val pad = if (height == 180) 44 else 0
            val pixels = IntArray(width * (height + 2 * pad))
            left.getPixels(pixels, pad * width, width, 0, 0, left.width, height)
            edge.getPixels(pixels, pad * width + left.width, width, 0, 0, edge.width, height)
            // Keep the lettering proportional on narrow panels. Continue the upper
            // shadow and the two alternating scanlines below the mark into the margins.
            for (i in 0 until pad) {
                val top = pad * width
                val bottom = (pad + height - 2 + i % 2) * width
                pixels.copyInto(pixels, i * width, top, top + width)
                val dst = (pad + height + i) * width
                for (x in 0 until width) {
                    val source = width/2 + (x - width/2) * 52 / (53 + i)
                    pixels[dst + x] = pixels[bottom + source]
                }
            }
            Bitmap.createBitmap(pixels, width, height + 2 * pad, Bitmap.Config.ARGB_8888)
        }
        val half = maxOf(620f, c.clipBounds.width() / 2f)
        val vertical = if (height == 180) maxOf(540f, half * joined.height / joined.width) else 540f
        c.drawBitmap(joined, null, RectF(620f-half, 540f-vertical, 620f+half, 540f+vertical), paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        scene(c, mark, art.getValue("right"), 180, Paint(Paint.FILTER_BITMAP_FLAG))

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        scene(c, art.getValue("lane"), art.getValue("edge"), 240, paint)
        val dot = art.getValue("dot")
        // Pin heads in the physics array are centred at 30.25 on a settled rack.
        // A cleared slot has both coordinates zero. Suppress the rack during impacts.
        val depth = intArrayOf(0xc489, 0xc48c, 0xc48c, 0xc48f, 0xc48f, 0xc48f, 0xc492, 0xc492, 0xc492, 0xc492)
        var standing = 0
        for (i in depth.indices) {
            val z = values.getValue("z$i")
            when (values.getValue("pin$i")) {
                0 -> if (z != 0) return
                0x41f20000 -> {
                    if (z != depth[i]) return
                    standing = standing or (1 shl i)
                }
                else -> return
            }
        }
        if (standing == 0) return
        var pin = 0
        for (row in 0..3) {
            val y = 838f - row * 208f
            for (column in 0..row) {
                val x = 620f + (column - row/2f) * 252f
                val up = standing and (1 shl pin++) != 0
                paint.color = 0xff000000.toInt()
                c.drawCircle(x, y, 108f, paint)
                paint.color = if (up) 0xff00ff00.toInt() else 0xff174020.toInt()
                c.drawCircle(x, y, 96f, paint)
                paint.color = 0xff010409.toInt()
                c.drawCircle(x, y, 85f, paint)
                // The green disc is centred at (17,11) in its padded 32 x 24 tile.
                if (up) c.drawBitmap(dot, null, RectF(x-85f, y-55f, x+75f, y+65f), paint)
            }
        }
    }
}
