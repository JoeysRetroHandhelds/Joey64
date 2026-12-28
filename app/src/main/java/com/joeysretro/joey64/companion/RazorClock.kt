package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object RazorClock {
    fun unpack(rom: ByteBuffer, start: Int): ByteBuffer {
        fun expand(offset: Int, expected: Int): ByteArray {
            val src = rom.duplicate()
            src.position(offset)
            require(src.int == 0x43505831 && src.int == expected)
            val length = src.int
            require(length in 1..src.limit()-offset-16)
            src.position(offset+16)
            src.limit(offset+16+length)
            val out = ByteArray(expected)
            var at = 0
            fun byte() = src.get().toInt() and 255
            while (at < expected) {
                val flags = byte()
                for (bit in 0..7) {
                    if (at == expected) break
                    if (flags and (1 shl bit) != 0) {
                        out[at++] = src.get()
                    } else {
                        val low = byte()
                        val token = byte()
                        var distance = low + ((token and 240) shl 4)
                        var count = (token and 15) + 3
                        if (count == 18) count += byte()
                        if (distance >= 3840) distance += byte()*256
                        require(distance in 1..at && count <= expected-at)
                        repeat(count) {
                            out[at] = out[at-distance]
                            at++
                        }
                    }
                }
            }
            return out
        }
        if (start == 0x8f483) return ByteBuffer.wrap(expand(start,4096))
        require(start == 0x9a5ab)
        // The third menu plate indexes pairs of RGBA16 samples.
        val pairs = ByteBuffer.wrap(expand(0x9060e,45056))
        val indices = expand(start,698784)
        val plate = ByteBuffer.allocate(320*240*2)
        for (i in 76800 until 115200) {
            plate.putInt(pairs.getInt(1024+4*(indices[i].toInt() and 255)))
        }
        plate.rewind()
        return plate
    }

    private val plates = java.util.WeakHashMap<Bitmap, Bitmap>()
    private fun scene(c: Canvas, src: Bitmap, paint: Paint, clock: Boolean = false) {
        val plate = plates.getOrPut(src) {
            val pixels = IntArray(480*240)
            src.getPixels(pixels,80,480,0,0,320,240)
            for (row in 0 until 240) {
                val p = row*480
                if (clock && row in 88..156) pixels.fill(pixels[130*480+240],p,p+480)
                // Finish the scooter silhouettes inside the plate before extending the margins.
                if (row < 88) {
                    val charcoal = pixels[80]
                    for (x in 0..11) for (at in intArrayOf(p+80+x, p+399-x)) {
                        val rgb = pixels[at]
                        fun blend(shift: Int) = (((rgb ushr shift and 255)*x +
                            (charcoal ushr shift and 255)*(12-x))/12) shl shift
                        pixels[at] = -0x1000000 or blend(16) or blend(8) or blend(0)
                    }
                }
                pixels.fill(pixels[p+80],p,p+80)
                pixels.fill(pixels[p+399],p+400,p+480)
            }
            Bitmap.createBitmap(pixels,480,240,Bitmap.Config.ARGB_8888)
        }
        c.drawBitmap(plate,null,RectF(-460f,0f,1700f,1080f),paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        scene(c,mark,Paint(Paint.FILTER_BITMAP_FLAG))

    // Source rectangles in the HUD's I4 atlas, in order 0..9, colon, TIME.
    private val glyphs = arrayOf(
        intArrayOf(50,36,7), intArrayOf(56,24,4), intArrayOf(0,0,7),
        intArrayOf(8,0,8), intArrayOf(32,0,7), intArrayOf(8,48,8),
        intArrayOf(16,0,8), intArrayOf(17,48,8), intArrayOf(24,0,8),
        intArrayOf(57,0,7), intArrayOf(47,84,5), intArrayOf(40,68,5),
        intArrayOf(43,60,2), intArrayOf(0,68,7), intArrayOf(23,60,4)
    )
    private val fonts = java.util.WeakHashMap<Bitmap, List<Bitmap>>()
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art.getValue("plate"),paint,true)
        val sheet = art.getValue("font")
        val font = fonts.getOrPut(sheet) {
            glyphs.mapIndexed { i, (x,y,w) ->
                val h = if (i < 11) 11 else 7
                val pixels = IntArray((w+2)*(h+2))
                sheet.getPixels(pixels,w+3,w+2,x,y,w,h)
                val ink = if (i < 11) 0x252579 else 0xffffff
                for (k in pixels.indices) pixels[k] = (pixels[k] and -0x1000000) or ink
                val stride = 3*(w+2)
                val block = IntArray(stride*3*(h+2)) { k -> pixels[k/stride/3*(w+2)+k%stride/3] }
                Bitmap.createBitmap(block,stride,3*(h+2),Bitmap.Config.ARGB_8888)
            }
        }
        fun line(ids: IntArray, center: Float, scale: Float) {
            var x = 620f - (ids.sumOf { font[it].width/3 } - 2)*scale/2
            for (id in ids) {
                val tile = font[id]
                val h = tile.height*scale/6
                c.drawBitmap(tile,null,RectF(x-scale,center-h,x+(tile.width/3-1)*scale,center+h),paint)
                x += tile.width/3*scale
            }
        }
        val seconds = values.getValue("ticks") ushr 12
        line(intArrayOf(11,12,13,14),209f,19f)
        line(intArrayOf(seconds/60,10,seconds/10%6,seconds%10),550f,21f)
    }
}
