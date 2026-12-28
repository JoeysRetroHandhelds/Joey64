package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

/** World Cup 98. The two SHPN shields loaded for the match, independent of menu language. */
internal object CupBoard {
    // EA 10 FB stream. Each command copies literals before its overlapping history run.
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..262144 && length in 6..262144 && start in 0..rom.limit()-length)
        var pos = start
        fun next(): Int {
            require(pos < start+length)
            return rom.get(pos++).toInt() and 255
        }
        require(next()==16 && next()==251 && next()*65536+next()*256+next()==size)
        val out = ByteArray(size)
        var cursor = 0
        fun literal(count: Int) {
            require(count <= size-cursor)
            repeat(count) { out[cursor++] = next().toByte() }
        }
        fun copy(count: Int, back: Int) {
            require(back in 1..cursor && count <= size-cursor)
            repeat(count) { out[cursor] = out[cursor-back]; cursor++ }
        }
        while (true) {
            val op = next()
            when {
                op >= 252 -> {
                    literal(op and 3)
                    require(cursor==size)
                    return ByteBuffer.wrap(out)
                }
                op >= 224 -> literal((op-223)*4)
                op >= 192 -> {
                    val back = 1+(op and 16)*4096+next()*256+next()
                    val count = 5+(op and 12)*64+next()
                    literal(op and 3)
                    copy(count, back)
                }
                op >= 128 -> {
                    val control = next()
                    val back = 1+(control and 63)*256+next()
                    literal(control ushr 6)
                    copy(4+(op and 63), back)
                }
                else -> {
                    val back = 1+(op and 96)*8+next()
                    literal(op and 3)
                    copy(3+((op ushr 2) and 7), back)
                }
            }
        }
    }

    // Filter the assembled image so bilinear sampling crosses both tile boundaries.
    private val scenes = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun scene(c: Canvas, art: Map<String, Bitmap>, first: Bitmap, prefix: String) {
        val joined = scenes.getOrPut(first) {
            val width = first.width*2
            val height = first.height+art.getValue(prefix+2).height
            val pixels = IntArray(width*height)
            for (i in 0..3) {
                val image = if (i==0) first else art.getValue(prefix+i)
                val start = (i%2)*first.width+(i/2)*first.height*width
                image.getPixels(pixels,start,width,0,0,image.width,image.height)
            }
            Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
        }
        val half = maxOf(620f,c.clipBounds.width()/2f)
        c.drawBitmap(joined,null,RectF(620f-half,0f,620f+half,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        scene(c,art,mark,"cup")

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        // Three CI4 samples distinguish every one of the 42 shield textures.
        fun flag(side: String): Bitmap? {
            val key = (values.getValue(side+"A")*31+values.getValue(side+"B"))*31+values.getValue(side+"C")
            return art["flag"+key]
        }
        scene(c,art,art.getValue("pitch0"),"pitch")
        val home = flag("home") ?: return
        val away = flag("away") ?: return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun badge(x: Float, image: Bitmap) {
            paint.color = 0xff392820.toInt()
            c.drawRect(x-228f,316f,x+228f,780f,paint)
            paint.color = 0xffebce83.toInt()
            c.drawRect(x-228f,308f,x+228f,764f,paint)
            paint.color = 0xff302323.toInt()
            c.drawRect(x-218f,318f,x+218f,754f,paint)
            c.drawBitmap(image,null,RectF(x-211f,325f,x+211f,747f),paint)
        }
        badge(295f,home)
        badge(945f,away)
        c.drawBitmap(art.getValue("ball"),null,RectF(540f,456f,700f,616f),paint)
    }
}
