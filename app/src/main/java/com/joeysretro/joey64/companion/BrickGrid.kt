package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object BrickGrid {
    // JAM bitmaps carry a BGR palette, followed by independent blocks.
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 33..262144 && length in 12..262144 && start in 0..rom.limit()-length)
        var at = start
        var end = start+length
        fun next(): Int {
            require(at<end)
            return rom.get(at++).toInt() and 255
        }
        fun short() = next() or (next() shl 8)
        val depth = next()
        require(depth==4 || depth==8)
        val entries = 1 shl depth
        val last = next()
        val w = short()
        val h = short()
        require(last in 1 until entries && w in 2..1024 && h in 1..512 && w%2==0 && w*h*depth/8+entries*2==size)
        val out = ByteBuffer.allocate(size)
        for (i in 0..last) {
            val b = next() shr 3
            val g = next() shr 3
            val r = next() shr 3
            val alpha = if (depth==4 && r+g+b<=3) 0 else 1
            out.putShort(((r shl 11) or (g shl 6) or (b shl 1) or alpha).toShort())
        }
        out.position(entries*2)
        while (out.hasRemaining()) {
            val n = short()
            val k = short()
            require(n in 1..1000 && n<=out.remaining() && k in 4..end-at)
            val base = out.position()
            val limit = base+n
            end = at+k
            out.put(next().toByte())
            var bits = 0
            while (true) {
                if (bits and 255==0) bits = (next() shl 1) or 1
                val copy = bits and 256!=0
                bits = bits shl 1
                if (copy) {
                    val v = next()
                    val distance = ((v and 240) shl 4)+next()
                    if (distance==0 && v==0) break
                    val count = if (v and 15==0) 18+next() else 18-(v and 15)
                    require(distance in 1..out.position()-base && count<=limit-out.position())
                    repeat(count) { out.put(out.get(out.position()-distance)) }
                } else {
                    require(out.position()<limit)
                    out.put(next().toByte())
                }
            }
            require(out.position()==limit && at==end)
            end = start+length
        }
        require(at==end)
        out.rewind()
        return out
    }

    private fun board(c: Canvas, p: Paint) {
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        p.color = 0xff00158c.toInt()
        c.drawRect(left,0f,right,1080f,p)
        for (i in -12..12) for (j in -5..5) {
            val x = 620f+i*124
            val y = 540f+j*124
            p.color = 0xff00094b.toInt()
            c.drawCircle(x+5,y+8,43f,p)
            p.color = 0xff294de2.toInt()
            c.drawCircle(x,y,41f,p)
            p.color = 0xff001ba0.toInt()
            c.drawCircle(x+2,y+4,40f,p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        board(c,p)
        // Three smooth dark bricks between two rows of chequered plates.
        fun plate(x: Float, y: Float, width: Float, h: Float, light: Long, face: Long, edge: Long) {
            p.color = edge.toInt()
            c.drawRoundRect(x,y,width+x,y+h,7f,7f,p)
            p.color = light.toInt()
            c.drawRoundRect(x+2,y+2,x+width-2,y+h-12,6f,6f,p)
            p.color = face.toInt()
            c.drawRoundRect(x+3,y+9,x+width-3,y+h-13,5f,5f,p)
        }
        for (i in 0..2) plate(62+i*372f,354f,372f,372f,0xff38446a,0xff0b1020,0xff050811)
        for (j in 0..1) for (i in 0..8) {
            val x = 62+i*124f
            val y = 230+j*496f
            val white = (i+j)%2==0
            val edge = if (white) 0xff76849a else 0xff050811
            val face = if (white) 0xffe3eaf1 else 0xff1a2030
            val light = if (white) 0xffffffff else 0xff424b60
            plate(x,y,124f,124f,light,face,edge)
            p.color = edge.toInt()
            c.drawCircle(x+62,y+63,33f,p)
            p.color = light.toInt()
            c.drawCircle(x+62,y+55,32f,p)
            p.color = face.toInt()
            c.drawCircle(x+62,y+58,30f,p)
        }
        val h = 506f*1.6f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(114f,538-h,1126f,538+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        board(c,p)
        val track = Integer.numberOfTrailingZeros(values.getValue("track"))
        val map = art.getValue("map$track")
        val h = 422f*map.height/map.width
        c.drawBitmap(map,null,RectF(198f,402-h,1042f,402+h),p)
        fun label(row: PageStrip, text: String, x: Float, y: Float, scale: Float) {
            val width = text.sumOf { art.getValue(it.toString()).width+1 }-1
            var left = x-width*scale/2
            for (ch in text) {
                val im = art.getValue(ch.toString())
                val w = im.width*scale
                row.tile(im,left,y-8*scale,w,16*scale)
                left += w+scale
            }
        }
        fun brick(x: Float, w: Float, color: Long, top: Long, shadow: Long) {
            p.color = shadow.toInt()
            c.drawRect(x,817f,x+w,1012f,p)
            p.color = top.toInt()
            c.drawRect(x,804f,x+w,984f,p)
            p.color = color.toInt()
            c.drawRect(x,814f,x+w,994f,p)
        }
        brick(66f,390f,0xffbe1228,0xfffa5141,0xff690a1a)
        brick(469f,705f,0xff14212e,0xff596477,0xff030611)
        val lap=PageStrip(c,p)
        label(lap,"LAP",216f,903f,6.75f)
        label(lap,values.getValue("lap").toChar().toString(),391f,903f,8f)
        lap.draw(261f)
        val clock = values.getValue("millis")/10
        val digits = clock.toString().padStart(2,'0').takeLast(2)
        val seconds = (clock/100%60).toString().padStart(2,'0')
        val time=PageStrip(c,p)
        label(time,(clock/6000).toString()+":"+seconds+":"+digits,0f,903f,7.75f)
        time.draw(821.5f)
    }
}
