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
            val scale = minOf(420f/logo.height,1020f/(logo.width*5/6))
            val w = logo.width*scale*5/12
            val h = logo.height*scale/2
            c.drawBitmap(logo,null,RectF(620f-w,center-h,620f+w,center+h),paint)
        }
        badge(left,288f)
        badge(right,792f)
    }
}
