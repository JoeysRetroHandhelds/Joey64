package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.util.Locale

internal object RallyTime {
    // The US title is one type-1 archive. A clear flag reads a length and
    // an absolute slot in a 4096-byte history, including overlapping copies.
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        val indexed = size == 0x27250 && length == 0x16a88
        require((indexed || size == 155904 && length == 0x9efc) && start in 0..rom.limit()-length)
        val src = rom.duplicate().apply { position(start); limit(start+length) }
        require(src.int == 0x01000000 + size)
        val bank = ByteArray(size)
        var pos = 0
        while (pos < size) {
            val flags = src.get().toInt()
            for (bit in 7 downTo 0) {
                if (pos == size) break
                if ((flags and (1 shl bit)) != 0) {
                    bank[pos++] = src.get()
                } else {
                    val token = src.short.toInt() and 65535
                    val count = (token ushr 12) + 2
                    val from = pos - 1 - ((pos - 1 - token) and 4095)
                    require(from >= 0 && count <= size-pos)
                    repeat(count) { bank[pos++] = bank[from+it] }
                }
            }
        }
        require(!src.hasRemaining())
        // Join at native resolution. Only the last ten tiles are half height.
        val picture = ByteBuffer.allocate(320*240*2)
        if (indexed) {
            // Rally '99 stores the right eight columns first, then the left two.
            for (y in 0 until 240) for (x in 0 until 320) {
                val left = x < 64
                val columns = if (left) 2 else 8
                val column = if (left) x/32 else x/32-2
                val tile = if (y < 224) {
                    (if (left) 0x23478 else 0x13d70) + (y/32*columns+column)*0x418
                } else {
                    (if (left) 0x26dc8 else 0x222b0) + column*0x218
                }
                val index = bank[tile + y%32*32 + x%32].toInt() and 255
                picture.put(bank,0x13960+2*index,2)
            }
            picture.rewind()
            return picture
        }
        for (i in 0 until 80) {
            val offset = if (i < 70) 0x170+i*0x818 else 0x23800+(i-70)*0x418
            repeat(if (i < 70) 32 else 16) { row ->
                picture.position((i/10*32+row)*640+i%10*64)
                picture.put(bank,offset+row*64,64)
            }
        }
        picture.rewind()
        return picture
    }

    fun title(c: Canvas, mark: Bitmap) {
        val half = maxOf(641f,621f-c.clipBounds.left,c.clipBounds.right-619f)
        val height = half*1.5f
        val top = if (height < 1080f) (1080f-height)/2 else (1080f-height)*.27f
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        if (top > 0f) {
            // Continue the sky and asphalt past the photograph on narrow screens.
            for (sky in listOf(true,false)) {
                val y = if (sky) 0 else mark.height-1
                val strip = Rect(0,y,mark.width,y+1)
                val bounds = if (sky) RectF(620f-half,-1f,620f+half,top+2f)
                    else RectF(620f-half,top+height-2f,620f+half,1081f)
                c.drawBitmap(mark,strip,bounds,ink)
            }
        }
        c.drawBitmap(mark,null,RectF(620f-half,top,620f+half,top+height),ink)
        if (top > 0f) {
            ink.shader = LinearGradient(0f,top+height-70f,0f,1080f,0,Color.BLACK,Shader.TileMode.CLAMP)
            c.drawRect(620f-half,top+height-70f,620f+half,1081f,ink)
        }
    }
    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val left = c.clipBounds.left - 1f
        val right = c.clipBounds.right + 1f
        ink.shader = LinearGradient(0f,0f,0f,1080f,0xff303442.toInt(),0xff07080e.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,ink)
        ink.shader = null
        // Repeat the title flag on either side of the countdown.
        for (i in (left/48).toInt()-1..(right/48).toInt()+1) {
            if (i in 8..17) continue
            repeat(3) { j ->
                ink.color = if ((i+j)%2 == 0) 0xffa1a4ae.toInt() else 0xff101221.toInt()
                c.drawRect(i*48f,88f+j*48,i*48f+48,136f+j*48,ink)
            }
        }
        for (top in listOf(326f,688f)) {
            ink.color = 0xff060711.toInt()
            c.drawRect(left,top,right,top+339f,ink)
            ink.color = 0xffdb241a.toInt()
            c.drawRect(left,top,right,top+6f,ink)
        }
        ink.color = Color.WHITE
        val strip = PageStrip(c,ink)
        fun stamp(key: String, x: Float, y: Float, scale: Float) {
            val im = art.getValue("@padded/"+key)
            val w = im.width*scale/2
            val h = im.height*scale/2
            strip.tile(im,x-w,y-h,2*w,2*h)
        }
        val seconds = values.getValue("seconds").toString()
        for (i in seconds.indices) {
            stamp(('A'+seconds[i].digitToInt()).toString(),620f+(2*i-seconds.length+1)*106f,160f,14f)
        }
        strip.draw(620f)
        fun row(label: String, field: String, y: Float) {
            stamp(label,0f,y,10f)
            strip.draw(620f)
            val t = values.getValue(field)
            val digits = "%02d'%02d\"%02d".format(Locale.ROOT,t/6000,t/100%60,t%100)
            var x = 620f - 69f*6f
            for (ch in digits) {
                val key = if (ch == '"') "double" else ch.toString()
                val width = if (key == "'") 60f else 96f
                stamp(key,x+width/2,if (ch.isDigit()) y+142f else y+94f,12f)
                x += width+12f
            }
            strip.draw(620f)
        }
        row("lap","time",406f)
        row("best","goal",768f)
    }
}
