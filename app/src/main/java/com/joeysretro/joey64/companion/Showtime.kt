package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.util.WeakHashMap

internal object Showtime {
    private val cache = WeakHashMap<Bitmap,Bitmap>()

    // The four CI8 banks cover a 384x240 video frame, shown at 4:3 by the VI.
    private fun frame(art: Map<String,Bitmap>, prefix: String): IntArray {
        val pixels = IntArray(384*240)
        for (i in 0..3) {
            val tile = art.getValue(if (prefix=="show" && i==0) "logo" else "$prefix$i")
            tile.getPixels(pixels,(i/2)*192+(i%2)*160*384,384,0,0,192,tile.height)
        }
        return IntArray(pixels.size) { i ->
            // The final two columns are VI padding, outside the visible broadcast frame.
            val x = i - maxOf(0,i%384-381)
            pixels[if (i/384%2==0) x else x xor 4] or -0x1000000
        }
    }

    fun pack(layers: Map<String,Bitmap>): Bitmap {
        val src = frame(layers,"show")
        // Extend the side colours into the extra width of a 16:9 panel.
        val wide = IntArray(512*300) { i ->
            val y = i/512-30
            val x = i%512-64
            if (x in 0..383 && y in 0..239) src[y*384+x] else {
                val depth = maxOf(-x,x-383,-y,y-239)
                val radius = minOf(14,depth/2)
                val center = y.coerceIn(0,239)
                val col = x.coerceIn(0,383)
                val start = maxOf(0,center-radius)
                val end = minOf(239,center+radius)
                val left = maxOf(0,col-radius)
                val right = minOf(383,col+radius)
                var r = 0
                var g = 0
                var b = 0
                for (v in start..end) for (u in left..right) {
                    val color = src[v*384+u]
                    r += color ushr 16 and 255
                    g += color ushr 8 and 255
                    b += color and 255
                }
                val count = (end-start+1)*(right-left+1)
                fun shade(sum: Int) = sum*32/(count*(32+depth))
                -0x1000000 or (shade(r) shl 16) or (shade(g) shl 8) or shade(b)
            }
        }
        return Bitmap.createBitmap(wide,512,300,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val half = maxOf(620f,c.clipBounds.width()/2f)
        val width = minOf(720f,half)*4/3
        val height = width*9/16
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(mark,null,RectF(620f-width,540f-height*1.25f,620f+width,540f+height*1.25f),paint)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val left = values.getValue("left")
        val right = values.getValue("right")
        if (left==right) return
        for (i in 0..1) if (values["left$i"]!=left || values["right$i"]!=right) return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val bg = cache.getOrPut(art.getValue("bg0")) {
            Bitmap.createBitmap(frame(art,"bg"),384,240,Bitmap.Config.ARGB_8888)
        }
        val half = maxOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(bg,null,RectF(620f-half,540f-half*.75f,620f+half,540f+half*.75f),paint)
        fun badge(id: Int, center: Float) {
            val raw = art.getValue("team$id")
            val logo = cache.getOrPut(raw) {
                val w = raw.width
                val h = raw.height
                val pixels = IntArray(w*h)
                raw.getPixels(pixels,0,w,0,0,w,h)
                val ci = IntArray(w*h) { i -> pixels[if (i/w%2==0) i else i xor 4] }
                Bitmap.createBitmap(ci,w,h,Bitmap.Config.ARGB_8888)
            }
            val scale = minOf(315f/logo.height,680f/(logo.width*5/6))
            val w = logo.width*scale*5/12
            val h = logo.height*scale/2
            c.drawCenteredImage(logo,null,405f,center-h,2*w,2*h,paint)
        }
        // The same odd-row word swap applies to the broadcast font as to the logos.
        fun text(value: String, x: Float, y: Float, size: Float) {
            val strip = PageStrip(c,paint)
            var cursor = 0f
            var colon: Float? = null
            for (ch in value) {
                if (ch==':') {
                    colon = cursor+2*size
                    cursor += 4*size
                    continue
                }
                val source = art.getValue("broadcast$ch")
                val letter = cache.getOrPut(source) {
                    val src = IntArray(64)
                    source.getPixels(src,0,8,0,0,8,8)
                    val pixels = IntArray(64) { i -> src[if (i/8%2==0) i else i xor 4] }
                    Bitmap.createBitmap(pixels,8,8,Bitmap.Config.ARGB_8888)
                }
                strip.tile(letter,cursor+.5f*size,y-4*size,8*size,8*size)
                cursor += 9*size
            }
            colon?.let {
                paint.color = 0xffffffff.toInt()
                for (dy in listOf(-1.5f,1.5f)) {
                    c.drawCircle(it+strip.shift(x),y+dy*size,.7f*size,paint)
                }
            }
            strip.draw(x)
        }
        fun score(side: String, y: Float) {
            val total = values.getValue(side+"Score").toString()
            paint.color = 0xffdca536.toInt()
            c.drawCircle(969f,y,182f,paint)
            paint.color = 0xff063e8b.toInt()
            c.drawCircle(969f,y,175f,paint)
            text(total,969f,y,minOf(16f,32f/total.length))
        }
        badge(left,247f)
        badge(right,833f)
        score("left",247f)
        score("right",833f)
        val quarter = values.getValue("period")
        val clock = "${values.getValue("minutes")}:${values.getValue("seconds").toString().padStart(2,'0')}"
        paint.color = 0xffe3b753.toInt()
        c.drawRect(162f,446f,1078f,634f,paint)
        paint.color = 0xff060b17.toInt()
        c.drawRect(169f,453f,1071f,627f,paint)
        text(if (quarter<4) "Q${quarter+1}" else "OT${quarter-3}",359f,540f,11f)
        text(clock,786f,540f,12f)
    }
}
