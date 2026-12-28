package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object Townsville {
    // Five-bit channel conversion used when loading the game's colour planes.
    private val levels = intArrayOf(0,3,6,7,9,10,11,12,13,14,15,16,17,18,19,20,
        21,21,22,23,24,24,25,26,26,27,28,28,29,30,30,31)

    fun unpack(rom: ByteBuffer, start: Int, width: Int, height: Int, mask: Int): ByteBuffer {
        require(width in 1..320 && height in 1..240 && start in 0 until rom.limit())
        val stride = (width+15)/16*8
        require(mask in 0..rom.limit()-stride*height)
        val src = rom.duplicate()
        src.position(start)
        val buffer = ByteBuffer.allocate(width*height*4)
        var at = 0
        while (at < width*height) {
            val word = src.short.toInt() and 65535
            val run = word and 1 != 0
            val count = if (run) word ushr 1 else 1
            require(count in 1..width*height-at)
            val value = if (run) src.short.toInt() and 65535 else word
            fun channel(bit: Int) = levels[(value ushr bit) and 31]*255/31
            val rgb = (channel(11) shl 24) or (channel(6) shl 16) or (channel(1) shl 8)
            repeat(count) {
                val x = at%width
                val y = at/width
                val alpha = if (mask == 0) 255 else {
                    val pair = rom.get(mask+y*stride+x/2).toInt()
                    ((pair ushr (if (x%2 == 0) 4 else 0)) and 15)*17
                }
                buffer.putInt(4*((height-1-y)*width+x),rgb or alpha)
                at++
            }
        }
        return buffer
    }

    private val backgrounds = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun backdrop(c: Canvas, image: Bitmap, paint: Paint) {
        val plate = backgrounds.getOrPut(image) {
            val pixels = IntArray(480*240)
            val sky = if (image.height == 160) 38 else 0
            val top = 240-image.height+sky
            image.getPixels(pixels,top*480+80,480,0,0,320,image.height-sky)
            for (y in top..239) {
                val at = y*480
                for (i in 0..79) {
                    if (sky == 0) {
                        // Continue the title rays radially from the border, clear of the logo.
                        val edge = (120+(y-120)*160/(160+i)).coerceIn(0,239)*480
                        pixels[at+79-i] = pixels[edge+80]
                        pixels[at+400+i] = pixels[edge+399]
                    } else {
                        pixels[at+79-i] = pixels[at+80+i]
                        pixels[at+400+i] = pixels[at+399-i]
                    }
                }
            }
            for (y in 0 until top) pixels.copyInto(pixels,y*480,top*480,(top+1)*480)
            Bitmap.createBitmap(pixels,480,240,Bitmap.Config.ARGB_8888)
        }
        c.drawBitmap(plate,null,RectF(-460f,0f,1700f,1080f),paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        backdrop(c,mark,Paint(Paint.FILTER_BITMAP_FLAG))

    private val sprites = java.util.WeakHashMap<Bitmap,Array<Bitmap>>()
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        // The match loads the two portrait planes directly after the star, in HUD order.
        // Exclude selection screens, duplicate slots and incomplete loads.
        val star = values.getValue("star")
        var left = -1
        var right = -1
        for (i in 0..9) {
            when (values.getValue("head$i")) {
                0 -> continue
                star+4160 -> if (left == -1) left = i else return
                star+8320 -> if (right == -1) right = i else return
                else -> return
            }
        }
        if (left < 0 || right < 0) return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art.getValue("city"),paint)
        fun piece(key: String, x: Float, y: Float, scale: Float) {
            val src = art.getValue(key)
            // The left HUD portrait samples right to left. Pad both edges for filtering.
            val tile = sprites.getOrPut(src) {
                val stride = src.width+2
                val pixels = IntArray(stride*(src.height+2))
                src.getPixels(pixels,stride+1,stride,0,0,src.width,src.height)
                Array(2) { side ->
                    if (side == 1) for (row in 1..src.height) {
                        pixels.reverse(row*stride,(row+1)*stride)
                    }
                    Bitmap.createBitmap(pixels,stride,src.height+2,Bitmap.Config.ARGB_8888)
                }
            }[if (x < 620f) 1 else 0]
            val w = tile.width*scale/2
            val h = tile.height*scale/2
            c.drawBitmap(tile,null,RectF(x-w,y-h,x+w,y+h),paint)
        }
        piece("brand",620f,195f,5f)
        piece("face$left",252f,636f,10f)
        piece("vs",620f,636f,4f)
        piece("face$right",988f,636f,10f)
    }
}
