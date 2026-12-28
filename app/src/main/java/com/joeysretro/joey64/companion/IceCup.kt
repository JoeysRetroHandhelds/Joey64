package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object IceCup {
    private val cache = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun stamp(c: Canvas, image: Bitmap, x: Float, y: Float, s: Float, paint: Paint) {
        val w = image.width*s/2
        val h = image.height*s/2
        c.drawBitmap(image,null,RectF(x-w,y-h,x+w,y+h),paint)
    }

    private fun field(c: Canvas, tile: Bitmap, paint: Paint) {
        val background = cache.getOrPut(tile) {
            val width = tile.width
            val height = tile.height
            val src = IntArray(width*height)
            tile.getPixels(src,0,width,0,0,width,height)
            val padding = if (width==512) 24 else 0
            val pixels = IntArray(width*(height+2*padding)*2)
            for (y in -padding until height+padding) for (x in -width/2 until width*3/2) {
                val col = x.coerceIn(0,width-1)
                val row = y.coerceIn(0,height-1)
                val depth = maxOf(-x,x+1-width,-y,y+1-height)
                val dest = (y+padding)*width*2+x+width/2
                if (depth <= -16) {
                    pixels[dest] = src[row*width+col] or -0x1000000
                    continue
                }
                // Diffuse the edge colors without repeating letters from the collage.
                val radius = minOf(40,(depth+16)/2)
                val step = maxOf(1,radius/8)
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (dy in -radius..radius step step) {
                    val offset = (row+dy).coerceIn(0,height-1)*width
                    for (dx in -radius..radius step step) {
                        val color = src[offset+(col+dx).coerceIn(0,width-1)]
                        r += color ushr 16 and 255
                        g += color ushr 8 and 255
                        b += color and 255
                        count++
                    }
                }
                fun shade(value: Int) = value*64/(count*(64+maxOf(0,depth)))
                pixels[dest] = -0x1000000 or (shade(r) shl 16) or (shade(g) shl 8) or shade(b)
            }
            Bitmap.createBitmap(pixels,width*2,height+2*padding,Bitmap.Config.ARGB_8888)
        }
        stamp(c,background,620f,540f,1080f/background.height,paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        field(c,mark,Paint(Paint.FILTER_BITMAP_FLAG))

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        // Three 16-bit samples identify each scoreboard logo, including the alternate LA directory order.
        fun team(side: String): Pair<Bitmap,Bitmap>? {
            fun word(s: String) = values.getValue(side+s)
            val key = (word("A")*31+word("B"))*31+word("C")
            val crest = art["logo$key"] ?: return null
            val name = art["name$key"] ?: return null
            return crest to name
        }
        val left = team("away") ?: return
        val right = team("home") ?: return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        field(c,art.getValue("ice"),paint)
        stamp(c,art.getValue("banner"),620f,181f,4.5f,paint)
        fun club(pair: Pair<Bitmap,Bitmap>, x: Float) {
            val (crest,name) = pair
            stamp(c,crest,x,580f,minOf(484f/crest.width,398f/crest.height),paint)
            paint.color = 0xff9c713c.toInt()
            c.drawRect(x-272f,828f,x+272f,988f,paint)
            paint.color = 0xffdae3ed.toInt()
            c.drawRect(x-272f,835f,x+272f,981f,paint)
            stamp(c,name,x,908f,minOf(4f,502f/name.width),paint)
        }
        club(left,313f)
        club(right,927f)
    }
}
