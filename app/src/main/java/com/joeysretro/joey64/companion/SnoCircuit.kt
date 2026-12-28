package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer
import org.json.JSONObject

internal object SnoCircuit {
    fun unpack(data: ByteBuffer, bank: JSONObject): ByteBuffer {
        val base = bank.optInt("grid",-1)
        if (base == -1) {
            require(data.limit() == 0x97000 && data.getInt(0x26008) == 0x40010000)
            val out = ByteBuffer.allocate(320*240*4)
            for (i in 0 until 320*240) {
                val value = java.lang.Short.reverseBytes(data.getShort(0x26010+2*i)).toInt()
                fun channel(bit: Int) = ((value ushr bit) and 31)*255/31
                out.putInt(i*4,(channel(0) shl 24) or (channel(5) shl 16) or (channel(10) shl 8) or 255)
            }
            return out
        }
        // The model describes the grid, while its texture block stores low nibble first CI4.
        val width = bank.getInt("width")
        val height = bank.getInt("height")
        require(width in 1..216 && height in 1..120)
        val out = ByteBuffer.allocate(width*height*4)
        val sizes = bank.getJSONArray("sizes")
        val count = data.getInt(base+4)
        require(count in 1..64 && sizes.length() == count)
        var x = 0
        var y = 0
        var rowHeight = 0
        for (i in 0 until count) {
            val entry = base+16+i*20
            val w = sizes.getInt(i) ushr 8
            val h = sizes.getInt(i) and 255
            require(w in 1..64 && h in 1..64 && x+w <= width && y+h <= height)
            if (x == 0) rowHeight = h
            require(rowHeight == h)
            val src = base+data.getInt(entry+12)-data.getInt(base)
            val palette = base+data.getInt(entry+16)-data.getInt(base)
            require(src >= base && palette-src == w*h/2 && palette <= data.limit()-64)
            repeat(w*h) { k ->
                val idx = (data.get(src+k/2).toInt() ushr (4*(k%2))) and 15
                val rgba = data.getInt(palette+4*idx)
                out.putInt(((y+k/w)*width+x+k%w)*4,rgba)
            }
            x += w
            if (x == width) {
                x = 0
                y += h
            }
        }
        require(x == 0 && y == height)
        return out
    }

    private val plates = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun background(c: Canvas, src: Bitmap, paint: Paint) {
        val plate = plates.getOrPut(src) {
            val pixels = IntArray(480*240)
            src.getPixels(pixels,80,480,0,0,320,240)
            // Fill the prompt from adjacent snowmobile bodywork, preserving scanline parity.
            for (y in 141..167) for (x in 181..299) {
                val a = pixels[(138+y%2)*480+x]
                val b = pixels[(168+y%2)*480+x]
                val t = (y-138)/2
                fun mix(bit: Int) = (((a ushr bit and 255)*(15-t)+(b ushr bit and 255)*t)/15) shl bit
                pixels[y*480+x] = -0x1000000 or mix(16) or mix(8) or mix(0)
            }
            for (y in 0 until 240) {
                val at = y*480
                for (i in 0..79) {
                    fun fade(rgb: Int): Int {
                        fun dim(bit: Int) = ((rgb ushr bit and 255)*(80-i)/80) shl bit
                        return -0x1000000 or dim(16) or dim(8) or dim(0)
                    }
                    pixels[at+79-i] = fade(pixels[at+80])
                    pixels[at+400+i] = fade(pixels[at+399])
                }
            }
            Bitmap.createBitmap(pixels,480,240,Bitmap.Config.ARGB_8888)
        }
        c.drawBitmap(plate,null,RectF(-460f,0f,1700f,1080f),paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        background(c,mark,Paint(Paint.FILTER_BITMAP_FLAG))

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val key = values.getValue("course")
        val index = (key ushr 16 and 255)*10+(key ushr 8 and 255)-528
        if (index !in 1..10 || key != 0x6b303000 + (index/10 shl 16) + (index%10 shl 8)) return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        background(c,art.getValue("sled"),paint)
        val map = art.getValue("track$index")
        // The HUD draws a 64 sample tile with dsdx=0x6ee and dtdy=0x400.
        val ratio = 1024f/0x6ee
        val scale = minOf(570f/map.height,1020f/(map.width*ratio))
        val w = map.width*ratio*scale/2
        val h = map.height*scale/2
        c.drawBitmap(map,null,RectF(620f-w,756f-h,620f+w,756f+h),paint)
    }
}
