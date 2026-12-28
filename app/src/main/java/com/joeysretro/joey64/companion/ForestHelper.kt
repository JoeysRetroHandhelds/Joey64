package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object ForestHelper {
    // Cartridge picture blocks use LH5 with two big-endian byte counts.
    fun unpack(rom:ByteBuffer,start:Int):ByteBuffer {
        val size=rom.getInt(start+4)
        val packed=rom.getInt(start)
        require(size in 1..1048576 && packed in 10..(rom.limit()-start))
        var bit=0
        fun bits(n:Int):Int {
            require(bit+n<=(packed-8)*8)
            var value=0
            repeat(n) {
                val u=rom.get(start+8+(bit ushr 3)).toInt()
                value=value*2+((u ushr (7-(bit and 7))) and 1)
                bit++
            }
            return value
        }
        // Canonical codes, in order of length then symbol.
        fun table(width:Int,meta:(()->Int)?=null):()->Int {
            val n=bits(width)
            if (n==0) {
                val symbol=bits(width)
                return { symbol }
            }
            val lens=IntArray(n)
            var i=0
            while (i<n) {
                if (meta!=null) {
                    when (val code=meta()) {
                        0 -> i++
                        1 -> i+=bits(4)+3
                        2 -> i+=bits(9)+20
                        else -> lens[i++]=code-2
                    }
                } else {
                    var len=bits(3)
                    if (len==7) while (bits(1)!=0) { len++; require(len<=16) }
                    lens[i++]=len
                    if (width==5 && i==3) i+=bits(2)
                }
            }
            require(i==n)
            val counts=IntArray(17)
            val symbols=IntArray(n)
            var j=0
            for (len in 1..16) for (s in lens.indices) if (lens[s]==len) {
                symbols[j++]=s
                counts[len]++
            }
            return fun():Int {
                var index=0
                var code=0
                for (len in 1..16) {
                    code=2*code+bits(1)
                    if (code<counts[len]) return symbols[index+code]
                    code-=counts[len]
                    index+=counts[len]
                }
                error("Invalid picture code")
            }
        }
        val out=ByteArray(size)
        var p=0
        while (p<size) {
            val block=bits(16)
            require(block>0)
            val token=table(9,table(5))
            val offset=table(4)
            repeat(block) {
                val value=token()
                if (value<256) out[p++]=value.toByte()
                else {
                    val n=offset()
                    val distance=if (n==0) 1 else 1+(1 shl (n-1))+bits(n-1)
                    val length=value-253
                    require(distance<=p && p+length<=size)
                    repeat(length) { out[p]=out[p-distance]; p++ }
                }
            }
        }
        return ByteBuffer.wrap(out)
    }

    private fun picture(c:Canvas,b:Bitmap,x:Float,y:Float,scale:Float) {
        val w=b.width*scale/2
        val h=b.height*scale/2
        c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun background(c:Canvas,art:Map<String,Bitmap>) {
        val bg=art.getValue("garden")
        picture(c,bg,620f,540f,maxOf(1080f/bg.height,c.clipBounds.width().toFloat()/bg.width))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        background(c,art)
        picture(c,art.getValue("device"),620f,540f,4.2f)
        // LCD coordinates are relative to the 280 x 200 shell.
        fun line(s:String,x:Float,y:Float,scale:Float) {
            val chars=s.map { art.getValue(it.toString()) }
            val width=chars.sumOf { it.width }+2*(s.length-1)
            var left=x-width*scale/2
            for (b in chars) {
                picture(c,b,left+b.width*scale/2,y,scale)
                left+=(b.width+2)*scale
            }
        }
        val left=328f
        val right=928f
        picture(c,art.getValue("p97"),left-36,252f,6f)
        picture(c,art.getValue("p98"),left+36,252f,6f)
        line(values.getValue("points").toString(),left,350f,7f)
        line("VOICE",left,458f,5f)
        line(values.getValue("voice").toString(),left,546f,7f)
        line("DAYS",right,250f,5f)
        line("WITH",right,340f,5f)
        line("PIKACHU",right,426f,5f)
        line(values.getValue("days").toString(),right,546f,7f)
    }
}
