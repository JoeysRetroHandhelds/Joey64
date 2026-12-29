package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.nio.ByteBuffer

internal object Blades {
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..262144 && length in 1..262144 && start in 0..rom.limit()-length)
        val src = rom.duplicate().apply { position(start); limit(start+length) }
        fun next() = src.get().toInt() and 255
        val out = ByteArray(size)
        var pos = 0
        while (pos<size) {
            val tag = next()
            when {
                tag<128 -> {
                    val distance = (tag and 3)*256+next()
                    val count = (tag ushr 2)+2
                    require(distance in 1..pos && count<=size-pos)
                    repeat(count) {
                        out[pos] = out[pos-distance]
                        pos++
                    }
                }
                tag<192 -> {
                    val count = tag-128
                    require(count in 1..size-pos)
                    src.get(out,pos,count)
                    pos += count
                }
                else -> {
                    val count = if (tag==255) next()+2 else (tag and 31)+2
                    require(count<=size-pos)
                    if (tag<224) out.fill(src.get(),pos,pos+count)
                    pos += count
                }
            }
        }
        return ByteBuffer.wrap(out)
    }

    private val cache = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun stamp(c: Canvas, tile: Bitmap, x: Float, y: Float, scale: Float, paint: Paint) {
        val w = tile.width*scale/2
        val h = tile.height*scale/2
        c.drawBitmap(tile,null,RectF(x-w,y-h,x+w,y+h),paint)
    }

    private fun scene(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap, play: Boolean, paint: Paint) {
        val src = art.getValue("rink")
        val ice = cache.getOrPut(src) {
            // Continue the light trails beyond the title's central band.
            val colors = IntArray(304*200)
            src.getPixels(colors,0,304,0,0,304,200)
            val pixels = IntArray(480*240)
            for (y in 0 until 240) for (x in -88 until 392) {
                val row = if (y<200) y else 399-y
                val col = when {
                    x<0 -> -x-1
                    x>=304 -> 607-x
                    else -> x
                }
                val v = colors[row*304+col]
                val light = 64f/(64+maxOf(0,-x,x-303)+maxOf(0,y-199)*4)
                fun shade(bit: Int) = ((v ushr bit and 255)*light).toInt() shl bit
                pixels[y*480+x+88] = -0x1000000 or shade(16) or shade(8) or shade(0)
            }
            Bitmap.createBitmap(pixels,480,240,Bitmap.Config.ARGB_8888)
        }
        stamp(c,ice,620f,540f,4.5f,paint)
        if (play) {
            paint.color = 0x66060a19
            c.drawRect(-460f,0f,1700f,1080f,paint)
            paint.alpha = 255
        }
        stamp(c,mark,620f,if (play) 249f else 515f,if (play) 4.4f else 5.4f,paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        scene(c,art,mark,false,Paint(Paint.FILTER_BITMAP_FLAG))

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val home = values.getValue("home")
        val away = values.getValue("away")
        if (values["teams"] != ((home shl 16) or away)) return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art,art.getValue("logo"),true,paint)

        stamp(c,art.getValue("club"+away),278f,658f,6.25f,paint)
        stamp(c,art.getValue("shield"),620f,637f,2.35f,paint)
        stamp(c,art.getValue("club"+home),962f,658f,6.25f,paint)
        val letters = art.getValue("letters")
        fun label(text: String, center: Float, y: Float, scale: Float) {
            var x = center-(text.sumOf { glyphs.getValue(it).width()+1 }-1)*scale/2
            for (ch in text) {
                val r = glyphs.getValue(ch)
                val width = r.width()*scale
                c.drawBitmap(letters,r,RectF(x,y-4*scale,x+width,y+4*scale),paint)
                x += width+scale
            }
        }
        label(values.getValue("awayScore").toString(),278f,949f,19f)
        label(values.getValue("homeScore").toString(),962f,949f,19f)
        label(listOf("1ST","2ND","3RD","OT")[values.getValue("period")],620f,813f,10f)
        val time = values.getValue("tenths")/10
        label("${time/60}:${(time%60).toString().padStart(2,'0')}",620f,944f,11f)
    }

    private val glyphs = "0123456789:DNORST".toList().zip(listOf(
        Rect(0,16,6,24), Rect(8,16,12,24), Rect(14,16,20,24), Rect(21,16,27,24),
        Rect(28,16,34,24), Rect(35,16,41,24), Rect(42,16,48,24), Rect(49,16,55,24),
        Rect(56,16,62,24), Rect(63,16,69,24), Rect(166,8,169,16), Rect(22,0,28,8),
        Rect(88,0,94,8), Rect(95,0,101,8), Rect(117,0,123,8), Rect(124,0,130,8),
        Rect(131,0,138,8)
    )).toMap()
}
