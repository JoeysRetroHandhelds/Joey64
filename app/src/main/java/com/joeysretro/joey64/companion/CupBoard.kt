package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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

    // Three CI4 samples distinguish every one of the 42 shield textures.
    private fun flag(values: Map<String, Int>, side: String): String {
        val key = (values.getValue(side+"A")*31+values.getValue(side+"B"))*31+values.getValue(side+"C")
        return "flag$key"
    }

    fun matches(values: Map<String, Int>, pictures: Set<String>): Boolean {
        // The two observed allocations move both shields by the same amount.
        val shift = values.getValue("homePtr") - 0x80360cf0.toInt()
        return (shift == 0 || shift == 0x290) &&
            values.getValue("awayPtr") == 0x8034c2c8.toInt() + shift &&
            flag(values, "home") in pictures && flag(values, "away") in pictures
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val home = art[flag(values,"home")] ?: return
        val away = art[flag(values,"away")] ?: return
        scene(c,art,art.getValue("pitch0"),"pitch")
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun badge(x: Float, image: Bitmap) {
            paint.color = 0xff392820.toInt()
            c.drawRect(x-228f,316f,x+228f,780f,paint)
            paint.color = 0xffebce83.toInt()
            c.drawRect(x-228f,308f,x+228f,764f,paint)
            paint.color = 0xff302323.toInt()
            c.drawRect(x-218f,318f,x+218f,754f,paint)
            c.drawCenteredImage(image,null,x,325f,422f,422f,paint)
        }
        badge(295f,home)
        badge(945f,away)
        c.drawCenteredImage(art.getValue("ball"),null,620f,456f,160f,160f,paint)

        // FN07 stores proportional figures in three rows on the same intensity sheet.
        val digits = art.getValue("digits")
        fun number(text: String, center: Float, y: Float, scale: Float, half: Boolean=false) {
            val row = PageStrip(c,paint)
            if (half) row.tile(art.getValue("letters"),0f,116f,120f,88f,Rect(176,9,191,20))
            var x = if (half) 128f else 0f
            var colon: Float? = null
            for (ch in text) {
                if (ch==':') {
                    colon = x+7*scale
                    x += 14*scale
                } else {
                    val cell = figures[ch-'0']
                    val right = x+(cell.width()+1)*scale
                    row.tile(digits,x+scale,y-14*scale,cell.width()*scale,28*scale,cell)
                    x = right+scale
                }
            }
            colon?.let {
                paint.color = 0xffffffff.toInt()
                val cx = it+row.shift(center)
                for (dy in listOf(-6f,6f)) c.drawCircle(cx,y+dy*scale,2.5f*scale,paint)
            }
            row.draw(center)
        }
        fun goals(side: String, center: Float) {
            val first = values.getValue(side+"First").toChar()
            val next = values.getValue(side+"Next")
            val text = if (next==0) first.toString() else "$first${next.toChar()}"
            paint.color = 0xff302323.toInt()
            c.drawRect(center-204f,776f,center+204f,1010f,paint)
            paint.color = 0xffebce83.toInt()
            c.drawRect(center-204f,1010f,center+204f,1018f,paint)
            number(text,center,890f,6f)
        }
        goals("home",295f)
        goals("away",945f)
        val seconds = values.getValue("seconds")
        val clock = "${seconds/60}:${(seconds%60).toString().padStart(2,'0')}"
        paint.color = 0xe6302323.toInt()
        c.drawRect(210f,66f,1030f,254f,paint)
        number(values.getValue("half").toString(),350.5f,160f,3.2f,true)
        paint.color = 0xffebce83.toInt()
        c.drawRect(491f,103f,497f,217f,paint)
        number(clock,763.5f,160f,if (clock.length>5) 2.7f else 3.3f)
    }

    private val figures = arrayOf(
        Rect(28,28,54,56), Rect(30,0,49,28), Rect(50,0,81,28), Rect(82,0,112,28),
        Rect(0,28,27,56), Rect(0,0,30,28), Rect(54,28,79,56), Rect(80,28,110,56),
        Rect(0,56,29,84), Rect(30,56,56,84)
    )
}
