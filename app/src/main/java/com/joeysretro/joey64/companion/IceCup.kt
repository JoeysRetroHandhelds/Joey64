package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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

        stamp(c,art.getValue("banner"),620f,156f,3.8f,paint)
        fun club(pair: Pair<Bitmap,Bitmap>, x: Float) {
            val (crest,name) = pair
            stamp(c,crest,x,455f,minOf(405f/crest.width,300f/crest.height),paint)
            paint.color = 0xff9c713c.toInt()
            c.drawRect(x-272f,618f,x+272f,778f,paint)
            paint.color = 0xffdae3ed.toInt()
            c.drawRect(x-272f,625f,x+272f,771f,paint)
            stamp(c,name,x,698f,minOf(4f,502f/name.width),paint)
        }
        club(left,304f)
        club(right,936f)
        val sheet = art.getValue("arena")
        val ink = lettering.getOrPut(sheet) {
            val pixels = IntArray(128*94)
            sheet.getPixels(pixels,0,128,0,0,128,94)
            for (i in pixels.indices) pixels[i] = (pixels[i] and -0x1000000) or 0xf4faff
            Bitmap.createBitmap(pixels,128,94,Bitmap.Config.ARGB_8888)
        }
        fun label(text: String, cx: Float, cy: Float, scale: Float) {
            var x = cx-(text.sumOf { glyphs.getValue(it).width()+1 }-1)*scale/2
            for (ch in text) {
                val r = glyphs.getValue(ch)
                val width = r.width()*scale
                val height = r.height()*scale
                c.drawBitmap(ink,r,RectF(x,cy-height/2,x+width,cy+height/2),paint)
                x += width+scale
            }
        }
        label(values.getValue("awayScore").toString(),304f,900f,13f)
        label(values.getValue("homeScore").toString(),936f,900f,13f)
        val time = values.getValue("seconds")
        label(listOf("1ST","2ND","3RD","OT")[values.getValue("period")],620f,842f,5f)
        label("${time/60}:${(time%60).toString().padStart(2,'0')}",620f,943f,6.5f)
    }

    private val lettering = java.util.WeakHashMap<Bitmap,Bitmap>()
    private val glyphs = "0123456789:DNORST".toList().zip(listOf(
        Rect(66,49,73,62), Rect(60,49,66,62), Rect(36,49,44,62), Rect(28,49,36,62),
        Rect(20,49,28,62), Rect(88,36,96,49), Rect(72,36,80,49), Rect(56,36,64,49),
        Rect(72,23,80,36), Rect(56,23,64,36), Rect(24,10,27,20), Rect(70,10,79,23),
        Rect(28,23,37,36), Rect(94,49,103,62), Rect(74,49,83,62), Rect(8,62,17,75),
        Rect(80,23,88,36)
    )).toMap()
}
