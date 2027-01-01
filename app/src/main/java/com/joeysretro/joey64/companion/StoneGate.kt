package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import org.json.JSONObject

internal object StoneGate {
    /** Each picture is run-length coded, and most are RNC packed around that.
     * A row is offset, stored bytes, bytes once unpacked, pixels to skip, pixels to keep.
     * The pictures come out one after the other on 8-byte bounds, then the palettes. */
    fun decode(rom: ByteBuffer, bank: JSONObject, unpack: (Int, Int, Int) -> ByteBuffer): ByteBuffer {
        val pictures = bank.getJSONArray("pictures")
        val palettes = bank.getJSONArray("palettes")
        require(pictures.length() in 1..64 && palettes.length() in 1..16)
        val rows = List(pictures.length()) { pictures.getJSONArray(it) }
        val sizes = rows.map { row -> row.getInt(4).also { require(it in 1..65536) } }
        val out = ByteArray(sizes.sumOf { (it + 7) and -8 } + 512 * palettes.length())
        var at = 0
        rows.forEachIndexed { i, row ->
            val start = row.getString(0).toInt(16)
            val length = row.getInt(1)
            val size = row.getInt(2)
            require(start >= 0 && length in 1..rom.limit() - start && size >= length - 18)
            val packed = if (size == length) rom.duplicate().apply { position(start); limit(start + length) }.slice()
                else unpack(start, length, size)
            pixels(packed, row.getInt(3), sizes[i]).copyInto(out, at)
            at += (sizes[i] + 7) and -8
        }
        for (i in 0 until palettes.length()) {
            rom.duplicate().apply { position(palettes.getString(i).toInt(16)) }.get(out, at, 512)
            at += 512
        }
        return ByteBuffer.wrap(out)
    }

    /** The top two bits say what the low six are: clear pixels, one colour twice,
     * one colour once, or a count for the colour in the next byte. */
    private fun pixels(src: ByteBuffer, skip: Int, size: Int): ByteArray {
        require(skip >= 0)
        val out = ByteArray(size)
        val end = skip + size
        var n = 0
        while (n < end) {
            val token = src.get().toInt() and 255
            val low = token and 63
            val count: Int
            val colour: Byte
            when (token shr 6) {
                0 -> { count = low; colour = 0 }
                1 -> { count = 2; colour = low.toByte() }
                2 -> { count = 1; colour = low.toByte() }
                else -> { count = low; colour = src.get() }
            }
            for (k in maxOf(n, skip) until minOf(n + count, end)) out[k - skip] = colour
            n += count
        }
        return out
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.BLACK)
        fun tile(key:String,x:Float,y:Float,scale:Float) {
            val im=art.getValue("@padded/"+key)
            val w=im.width*scale/2
            val h=im.height*scale/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),p)
        }
        val wall=art.getValue("arch")
        val size=maxOf(1080f*40/43,c.clipBounds.width().toFloat())
        c.drawBitmap(wall,null,RectF(620-size/2,0f,620+size/2,size*43/40),p)
        c.drawColor(0x60000000)
        val clock=values.getValue("clock").toString().padStart(2,'0')
        val left=clock[0].toString()
        val right=clock[1].toString()
        tile(left,604f-art.getValue(right).width*8.5f,163f,17f)
        tile(right,636f+art.getValue(left).width*8.5f,163f,17f)
        repeat(2) { i ->
            val y=403f+382*i
            val side = if (i == 0) "A" else "B"
            tile("name" + values.getValue("duel$side"),620f,y,11f)
            val bar=values.getValue("bar$side")
            c.save()
            c.translate(620f,y+160)
            if(i==0) c.scale(-1f,1f)
            tile("green",0f,0f,9.5f)
            if (bar<116) {
                c.save()
                c.clipRect(-513f+1026f*bar/116,-68f,558f,68f)
                tile("lost",0f,0f,9.5f)
                c.restore()
            }
            tile("rim",0f,0f,9.5f)
            c.restore()
        }
    }
}
