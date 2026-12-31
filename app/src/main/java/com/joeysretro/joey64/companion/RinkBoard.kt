package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

/** Gretzky 98. MBOX textures use a one-based 4 KiB history with 2 to 17 byte runs. */
internal object RinkBoard {
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..524288 && length in 2..524288 && start in 0..rom.limit()-length)
        val src = rom.duplicate().apply { position(start); limit(start+length) }
        fun next() = src.get().toInt() and 255
        val out = ByteArray(size)
        var pos = 0
        while (pos < size) {
            val mask = next()
            for (bit in 0..7) {
                if (pos==size) break
                if (mask and (1 shl bit)!=0) {
                    out[pos++] = src.get()
                } else {
                    val control = next()
                    val slot = (control and 240)*16+next()
                    val count = (control and 15)+2
                    require(count <= size-pos)
                    var from = pos-1-((pos-slot) and 4095)
                    repeat(count) {
                        out[pos++] = if (from < 0) 0 else out[from]
                        from++
                    }
                }
            }
        }
        return ByteBuffer.wrap(out)
    }

    private val scenes = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun scene(c: Canvas, left: Bitmap, right: Bitmap, paint: Paint, extend: Boolean = false) {
        val half = maxOf(620f,c.clipBounds.width()/2f)
        val joined = scenes.getOrPut(left) {
            val width = left.width+right.width
            val height = left.height+if (extend) 124 else 0
            val pixels = IntArray(width*height)
            left.getPixels(pixels,0,width,0,0,left.width,left.height)
            right.getPixels(pixels,left.width,width,0,0,right.width,right.height)
            if (extend) for (i in 0 until width*left.height) {
                val v = pixels[i]
                fun lift(bit: Int) = minOf(255,(v ushr bit and 255)*3) shl bit
                pixels[i] = -0x1000000 or lift(16) or lift(8) or lift(0)
            }
            // Continue the dark ice below the lettering for the two club marks.
            for (y in left.height until height) {
                val row = (left.height-1-(y-left.height)/6)*width
                pixels.copyInto(pixels,y*width,row,row+width)
            }
            Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
        }
        val field = scenes.getOrPut(joined) {
            val pixels = IntArray(640*(joined.height+60))
            joined.getPixels(pixels,30*640+160,640,0,0,320,joined.height)
            // Soften the outer margins progressively without changing the central art.
            for (y in -30 until joined.height+30) for (x in -160 until 480) {
                val dx = maxOf(0,-x,x-319)
                val dy = maxOf(0,-y,y-joined.height+1)
                val depth = maxOf(dx,dy)
                if (depth == 0) continue
                val radius = minOf(28,depth)
                val cx = x.coerceIn(0,319)
                val cy = y.coerceIn(0,joined.height-1)
                var r = 0
                var g = 0
                var b = 0
                var count = 0
                for (j in -radius..radius step maxOf(1,radius/4)) {
                    val row = (cy+j).coerceIn(0,joined.height-1)
                    val col = (cx+j).coerceIn(0,319)
                    val v = pixels[(row+30)*640+160+col]
                    r += v ushr 16 and 255
                    g += v ushr 8 and 255
                    b += v and 255
                    count++
                }
                fun dim(v: Int) = v*20/(count*(20+depth))
                pixels[(y+30)*640+160+x] = -0x1000000 or (dim(r) shl 16) or (dim(g) shl 8) or dim(b)
            }
            Bitmap.createBitmap(pixels,640,joined.height+60,Bitmap.Config.ARGB_8888)
        }
        val scale = if (extend) 3.45f else minOf(4.5f,half/160f)
        val top = if (extend) -84f else 540f-120f*scale
        c.drawBitmap(field,null,RectF(620f-320*scale,top-30*scale,620f+320*scale,top+(joined.height+30)*scale),paint)
    }
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        scene(c,mark,art.getValue("right"),Paint(Paint.FILTER_BITMAP_FLAG))

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art.getValue("green"),art.getValue("edge"),paint,true)
        // Only show a club when the selected index and its roster pointer agree.
        fun crest(side: String): Bitmap? {
            val id = values.getValue(side)
            if (values.getValue(side+"Roster") != 0x80200008.toInt()+82*id) return null
            return art["club"+id]
        }
        val left = crest("left") ?: return
        val right = crest("right") ?: return
        val source = art.getValue("signature")
        val signature = scenes.getOrPut(source) {
            val pixels = IntArray(source.width*source.height)
            source.getPixels(pixels,0,source.width,0,0,source.width,source.height)
            // Use the white autograph on black as a coverage mask.
            for (i in pixels.indices) pixels[i] = (pixels[i] shl 24) or 0xffffff
            Bitmap.createBitmap(pixels,source.width,source.height,Bitmap.Config.ARGB_8888)
        }
        c.drawBitmap(signature,null,RectF(428f,23f,812f,155f),paint)
        fun team(x: Float, emblem: Bitmap) {
            paint.color = 0xff011608.toInt()
            c.drawCircle(x,799f,170f,paint)
            paint.color = 0xff00a438.toInt()
            c.drawCircle(x,791f,170f,paint)
            paint.color = 0xffe2f0ea.toInt()
            c.drawCircle(x,791f,162f,paint)
            val start = PageInk.start(emblem,x,212f)
            c.drawBitmap(emblem,null,RectF(start,685f,start+212f,897f),paint)
        }
        team(202f,left)
        team(1038f,right)
        val period = values.getValue("period")-1
        if (values["rinkPeriod"] != 0x8027c9f0.toInt()+period*32) return
        val seconds = Float.fromBits(values.getValue("clockBits")).toInt()
        clock(c,art,period,seconds,paint)
    }

    fun clock(c: Canvas, art: Map<String, Bitmap>, period: Int, seconds: Int, paint: Paint) {
        val row = PageStrip(c,paint)
        fun ink(key: String, x: Float, y: Float, scale: Float) {
            val tile = art.getValue(key)
            val image = scenes.getOrPut(tile) {
                val pixels = IntArray(tile.width*tile.height)
                tile.getPixels(pixels,0,tile.width,0,0,tile.width,tile.height)
                for (i in pixels.indices) {
                    val level = pixels[i] ushr 16 and 255
                    // The HUD atlas includes the dark segments of a seven-segment display.
                    pixels[i] = if (tile.width == 8) {
                        if (level > 128) pixels[i] else 0
                    } else (minOf(level*2,255) shl 24) or 0xffffff
                }
                val width = 3*(tile.width+2)
                val height = 3*(tile.height+2)
                val padded = IntArray(width*height) { i ->
                    val col = i%width/3-1
                    val row = i/width/3-1
                    if (col in 0 until tile.width && row in 0 until tile.height) pixels[row*tile.width+col] else 0
                }
                Bitmap.createBitmap(padded,width,height,Bitmap.Config.ARGB_8888)
            }
            val w = scale*image.width/6
            val h = scale*image.height/6
            row.tile(image,x-w,y-h,2*w,2*h)
        }
        ink("period"+period,0f,687f,12f)
        row.draw(620f)
        val minute = seconds/60
        if (minute >= 10) ink("lamp"+minute/10,-184f,859f,13f)
        ink("lamp"+minute%10,-75f,859f,13f)
        ink("lamp"+seconds/10%6,75f,859f,13f)
        ink("lamp"+seconds%10,184f,859f,13f)
        val center = row.shift(620f)
        row.draw(620f)
        paint.color = 0xffefba00.toInt()
        c.drawCircle(center,834f,9f,paint)
        c.drawCircle(center,884f,9f,paint)
    }
}
