package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Use the level menu's own crate count, label and storefront tiles. */
internal object StreetBlocks {
    private val scenes = java.util.WeakHashMap<Bitmap, Bitmap>()

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        // Keep the entire 240-row picture. At the narrowest width trim more of
        // the empty left margin so the last letter and the large 2 stay clear.
        val half = maxOf(620f, c.clipBounds.width()/2f)
        val center = 620f - (720f-half).coerceIn(0f, 100f) * .18f
        val scale = minOf(4.5f, half/150f)
        val scene = scenes.getOrPut(mark) {
            val width = 432
            val pixels = IntArray(width * 264)
            mark.getPixels(pixels, 24*width + 56, width, 0, 0, 320, 240)
            // Continue the border scenery in perspective past the 4:3 frame.
            for (y in 0 until 240) {
                val row = (y+24) * width
                for (i in 0 until 56) {
                    val inset = i * 24 / (24+i)
                    val shade = 255 - 2*i
                    fun edge(x: Int): Int {
                        val radius = i / 4
                        val lo = maxOf(0, y-radius)
                        val hi = minOf(239, y+radius)
                        var r = 0
                        var g = 0
                        var b = 0
                        for (j in lo..hi) {
                            val color = pixels[(j+24)*width+x]
                            r += (color ushr 16) and 255
                            g += (color ushr 8) and 255
                            b += color and 255
                        }
                        fun channel(sum: Int) = sum * shade / (255 * (hi-lo+1))
                        return 0xff000000.toInt() or (channel(r) shl 16) or
                            (channel(g) shl 8) or channel(b)
                    }
                    pixels[row+55-i] = edge(56+inset)
                    pixels[row+376+i] = edge(375-minOf(inset, 11))
                }
            }
            for (i in 0 until 24) {
                val from = (24+i/4)*width
                pixels.copyInto(pixels, (23-i)*width, from, from+width)
            }
            Bitmap.createBitmap(pixels, width, 264, Bitmap.Config.ARGB_8888)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        paint.color = 0xff000000.toInt()
        c.drawRect(620f-half, 0f, 620f+half, 1080f, paint)
        c.drawBitmap(scene, null, RectF(center-216*scale, 1080f-264*scale, center+216*scale, 1080f), paint)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val level = values.getValue("level")
        if (level !in 0..2 || values["saved"] != level || values["blocks"] != level+1) return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val half = maxOf(620f, c.clipBounds.width()/2f)
        paint.color = 0xff000035.toInt()
        c.drawRect(620f-half, 0f, 620f+half, 1080f, paint)
        fun tile(key: String, x: Float, y: Float, w: Float, h: Float) {
            c.drawBitmap(art.getValue(key), null, RectF(x-w/2, y, x+w/2, y+h), paint)
        }
        // Sesame Street brickwork, shop windows and the pavement beneath the crates.
        for (row in 0..7) for (col in -4..3) {
            tile("wall1",620f+128f+256f*col,128f*row,256f,128f)
        }
        for (col in -4..3) {
            val x = 620f+128f+256f*col
            tile("wall19",x,0f,256f,128f)
            tile("wall"+(9+(col+4)%4),x,496f,256f,128f)
            tile("wall18",x,624f,256f,128f)
            tile("wall59",x,752f,256f,128f)
            tile("wall59",x,880f,256f,128f)
            tile("wall59",x,1008f,256f,128f)
        }
        paint.color = 0x510a0314
        c.drawRect(620f-half,0f,620f+half,1080f,paint)
        paint.color = -1
        tile("sign", 620f, 105f, 656f, 328f)
        for (i in 0..level) tile("crate", 620f+(i-level/2f)*302f, 478f, 280f, 280f)
        tile("level$level", 620f, 780f, 512f, 256f)
    }
}
