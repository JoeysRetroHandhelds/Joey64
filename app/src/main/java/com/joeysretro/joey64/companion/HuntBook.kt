package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object HuntBook {
    /** Decode the literal, fill and copy commands, then place each tile at its printed coordinates. */
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 552..131072 && length in 2..131072 && start in 0..rom.limit()-length)
        val src = rom.duplicate().apply { position(start); limit(start+length) }
        val data = ByteArray(size)
        fun next() = src.get().toInt() and 255
        var at = 0
        while (at < size) {
            val tag = next()
            when {
                tag in 1..63 -> {
                    require(tag <= size-at)
                    src.get(data, at, tag)
                    at += tag
                }
                tag in 65..127 -> {
                    val count = tag-64
                    require(count <= size-at)
                    data.fill(src.get(), at, at+count)
                    at += count
                }
                tag >= 128 -> {
                    val token = (tag-128)*256 + next()
                    val back = token ushr 5
                    val count = token and 31
                    require(back in 1..at && count in 1..size-at)
                    repeat(count) {
                        data[at] = data[at-back]
                        at++
                    }
                }
                else -> error("early end of image")
            }
        }
        require(next() == 0 && !src.hasRemaining())
        val buf = ByteBuffer.wrap(data)
        fun word(i: Int) = buf.getShort(i).toInt() and 65535
        val count = word(0)
        val palette = word(16)
        val base = word(14)
        val stride = if (palette == 24+12*count) 12 else 16
        require(count in 1..64 && base == palette+512 && palette == 24+stride*count)
        val width = word(10) * if (stride == 12) word(2) else 1
        val height = word(12) * if (stride == 12) word(4) else 1
        require(width in 1..512 && height in 1..240 && size == base+width*height)
        val out = ByteArray(512+width*height)
        data.copyInto(out, 0, palette, base)
        for (j in 0 until count) {
            val pos = 24+j*stride
            val rect = pos+stride-12
            val w = word(if (stride == 12) 10 else pos)
            val h = word(if (stride == 12) 12 else pos+2)
            val x = word(rect)
            val y = word(rect+2)
            val off = buf.getInt(rect+4)
            require(w in 1..width-x && h in 1..height-y && off in 0..size-base-w*h)
            for (r in 0 until h) {
                val row = base+off+r*w
                data.copyInto(out, 512+(y+r)*width+x, row, row+w)
            }
        }
        return ByteBuffer.wrap(out)
    }

    private val scenes = java.util.WeakHashMap<Bitmap, Bitmap>()

    // The game displays its 512 samples on a 320-wide TV canvas.
    private fun backdrop(c: Canvas, source: Bitmap, paint: Paint) {
        val image = scenes.getOrPut(source) {
            val pixels = IntArray(800*264)
            source.getPixels(pixels, 144+24*800, 800, 0, 0, 512, 240)
            // Row zero contains palette debris in the overscan area.
            pixels.copyInto(pixels, 24*800+144, 25*800+144, 25*800+656)
            for (y in 24..263) {
                val row = y*800
                for (j in 0 until 144) {
                    val radius = j/3
                    val offset = j/8
                    fun edge(x: Int): Int {
                        val lo = maxOf(24, y-radius)
                        val hi = minOf(263, y+radius)
                        var red = 0
                        var green = 0
                        var blue = 0
                        for (r in lo..hi) {
                            val color = pixels[r*800+x]
                            red += (color ushr 16) and 255
                            green += (color ushr 8) and 255
                            blue += color and 255
                        }
                        fun channel(sum: Int) = sum*(255-j)/((hi-lo+1)*255)
                        return 0xff000000.toInt() or (channel(red) shl 16) or
                            (channel(green) shl 8) or channel(blue)
                    }
                    pixels[row+143-j] = edge(144+offset)
                    pixels[row+656+j] = edge(655-offset)
                }
            }
            // Keep the bottom of the photograph flush with the screen.
            for (j in 0 until 24) {
                val from = (24+j/4)*800
                for (x in 0 until 800) {
                    val color = pixels[from+x]
                    fun channel(bits: Int) = ((color ushr bits) and 255)*(255-7*j)/255
                    pixels[(23-j)*800+x] = 0xff000000.toInt() or (channel(16) shl 16) or
                        (channel(8) shl 8) or channel(0)
                }
            }
            Bitmap.createBitmap(pixels, 800, 264, Bitmap.Config.ARGB_8888)
        }
        val scale = minOf(4.5f, maxOf(1240f, c.clipBounds.width().toFloat())/300f)
        val x = 250f*scale
        val y = 264f*scale
        c.drawBitmap(image, null, RectF(620f-x, 1080f-y, 620f+x, 1080f), paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        backdrop(c, mark, Paint(Paint.FILTER_BITMAP_FLAG))

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val board = values.getValue("board")
        if (values["setup"] != board || values["game"] != board) return
        var active = -1
        for (i in 0..7) {
            val pointer = values.getValue("portrait$i")
            if (pointer == 0) continue
            if (active >= 0 || pointer !in 0x80010000.toInt()..0x803ff000.toInt()) return
            active = i
        }
        if (active < 0 || (active >= 4) != (board == 2)) return
        backdrop(c, art.getValue("paper"), paint)
        fun piece(name: String, x: Float, y: Float, scale: Float) {
            val src = art.getValue(name)
            // Give the filter a transparent neighbour even when ink reaches the tile edge.
            val tile = scenes.getOrPut(src) {
                val width = src.width+2
                val height = src.height+2
                val pixels = IntArray(width*height)
                src.getPixels(pixels, width+1, width, 0, 0, src.width, src.height)
                Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            }
            val w = tile.width*scale/2 * (320f/512f)
            val h = tile.height*scale/2
            c.drawBitmap(tile, null, RectF(x-w, y-h, x+w, y+h), paint)
        }
        piece("baby"+active%4, 620f, 286f, 9f)
        when (board) {
            0 -> piece("statue", 640f, 775f, 7.5f)
            1 -> piece("chest", 646f, 764f, 10f)
            2 -> for (i in 0..2) piece("treat$i", 370f+250f*i, 764f, 10f)
        }
    }
}
