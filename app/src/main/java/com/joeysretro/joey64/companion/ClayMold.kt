package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object ClayMold {
    /** Clay Fighter's type 0x10 packets include the header and a final 0xff. */
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..1048576 && length in 14..1048576 && start in 0..rom.limit()-length)
        val src = rom.duplicate().apply { position(start); limit(start+length) }
        require(src.int==0x1000000c && src.int==length && src.int==size)
        val dst = ByteArray(size)
        var n = 0
        while (src.hasRemaining()) {
            val k = src.get().toInt() and 255
            if (k==255) {
                require(n==size && !src.hasRemaining())
                return ByteBuffer.wrap(dst)
            }
            val count = (k and 127)+1
            require(count<=size-n)
            if (k<128) {
                require(src.remaining()>=count)
                src.get(dst,n,count)
            } else {
                require(src.hasRemaining())
                dst.fill(src.get(),n,n+count)
            }
            n += count
        }
        error("Unterminated clay texture")
    }

    /** Type 0x60 packets: LZW with its codes low bit first, from 9 bits up. 256 ends, 257 makes the codes a bit longer, 258 starts the table over. */
    fun lzw(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..1048576 && length in 14..1048576 && start in 0..rom.limit()-length)
        require(rom.getInt(start)==0x6000000c && rom.getInt(start+4)==length && rom.getInt(start+8)==size)
        val dst = ByteArray(size)
        val from = IntArray(1 shl 15)
        val long = IntArray(1 shl 15)
        var n = 0
        var bit = 0L
        val bits = (length-12)*8L
        fun code(width: Int): Int {
            require(bit+width<=bits)
            var v = 0
            for (i in 0 until width) {
                v = v or ((rom.get(start+12+(bit shr 3).toInt()).toInt() shr (bit and 7).toInt() and 1) shl i)
                bit++
            }
            return v
        }
        while (true) {
            var width = 9
            var next = 259
            var last = -1
            while (true) {
                val k = code(width)
                if (k==256) {
                    require(n==size && bits-bit<32)
                    return ByteBuffer.wrap(dst)
                }
                if (k==258) break
                if (k==257) {
                    require(++width<=15)
                    continue
                }
                val at = n
                if (k<256) {
                    require(n<size)
                    dst[n++] = k.toByte()
                } else {
                    // Each entry is the string before it and one byte more, so it lies whole in what is unpacked already.
                    require(last>=0 && k<=next && k<from.size)
                    val src = if (k==next) last else from[k]
                    val count = if (k==next) at-last+1 else long[k]
                    require(count<=size-n)
                    for (i in 0 until count) dst[n++] = dst[src+i]
                }
                if (last>=0) {
                    require(next<from.size)
                    from[next] = last
                    long[next++] = at-last+1
                }
                last = at
            }
        }
    }

    private fun table(c: Canvas, p: Paint) {
        val edges = c.clipBounds
        p.color = 0xff153445.toInt()
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,p)
        for (i in -8..8) {
            val x = 620f+142*i
            for (j in 0..8) {
                val y = 127f*j+36
                p.color = 0xff1c4254.toInt()
                c.drawCircle(x+62*(j%2),y,48f,p)
                p.color = 0xff224e60.toInt()
                c.drawCircle(x+62*(j%2)-12,y-16,18f,p)
            }
        }
    }

    fun slate(c: Canvas, image: Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        table(c,p)
        c.drawCenteredImage(image,null,620f,52f,1280f,976f,p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        table(c,p)
        for (i in -5..5) {
            val y = if (i%2==0) 158f else 182f
            for (center in floatArrayOf(y,1080-y)) {
                val x = 620+i*114f
                p.color = 0xff0a202b.toInt()
                c.drawCircle(x,center+9,46f,p)
                p.color = when ((i+6)%3) {
                    0 -> 0xffc23a80.toInt()
                    1 -> 0xffeebb32.toInt()
                    else -> 0xff5eb634.toInt()
                }
                c.drawCircle(x,center,43f,p)
                p.color = 0x55ffffff
                c.drawCircle(x-13,center-16,14f,p)
            }
        }
        p.alpha = 255
        val h = 572f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(48f,540-h,1192f,540+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        table(c,p)
        fun roll(x: Float,y: Float,w: Float,h: Float,color: Int) {
            p.color = color
            val radius = minOf(w,h)*.5f
            c.drawRoundRect(x,y,x+w,y+h,radius,radius,p)
        }
        val shadow = 0xff091d2d.toInt()
        for (j in 0..1) {
            val key = if (j==0) "sideA" else "sideB"
            val y = 282f+501*j
            val base = if (j==0) 0xff7655a7.toInt() else 0xffa95c32.toInt()
            val light = if (j==0) 0xffb496e0.toInt() else 0xffedaa65.toInt()
            roll(42f,y-207,1156f,442f,shadow)
            roll(42f,y-221,1156f,437f,base)
            roll(52f,y-212,1136f,403f,light)
            roll(70f,y-185,1100f,366f,base)
            fun portraitFrame(half: Float, color: Int) {
                p.color = color
                c.drawRoundRect(278-half,y-half,278+half,y+half,24f,24f,p)
            }
            portraitFrame(140f,shadow)
            portraitFrame(130f,light)
            portraitFrame(119f,0xff000000.toInt())
            val face="face"+values.getValue(key+"ID")
            val padded=art["@padded/"+face]
            // A picture wider than it is high fills the frame sideways.
            val longest=if (padded==null) 1 else maxOf(padded.width,padded.height)
            val halfWidth=if (padded==null) 108f else 108f*padded.width/longest
            val halfHeight=if (padded==null) 108f else 108f*padded.height/longest
            c.drawBitmap(padded ?: art.getValue(face),null,RectF(278-halfWidth,y-halfHeight,278+halfWidth,y+halfHeight),p)
            fun meter(x: Float, top: Float, w: Float, h: Float, field: String, max: Int, color: Int) {
                roll(x-7,top-7,w+14,h+14,light)
                roll(x-7,top-10,w+14,h+14,shadow)
                val amount = w*values.getValue(key+field)/max
                if (amount<=0) return
                val height = minOf(h,amount)
                roll(x,top-3+(h-height)/2,amount,height,color)
                if (amount>h) roll(x+h*.35f,top+6,amount-h*.7f,h*.17f,0x68ffffff)
            }
            val life = if (values.getValue(key+"Life")==0) 0xff51cd36.toInt() else 0xffffd42f.toInt()
            meter(462f,y-135,633f,77f,"HP",170,life)
            meter(462f,y-26,633f,60f,"Red",200,0xfffb493c.toInt())
            for (i in 0..2) meter(462+i*222f,y+71,189f,58f,i.toString(),100,0xff4488ff.toInt())
        }
    }
}
