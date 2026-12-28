package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

internal object BarrelStack {
    // Palette followed by groups of sixteen literal or back-referenced words.
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size == 512 + 320 * 240 && length >= 516 && start in 0..rom.limit()-length)
        val src = rom.duplicate()
        src.position(start)
        src.limit(start+length)
        val dst = ByteArray(size)
        src.get(dst,0,512)
        var pos = 512
        fun word() = src.short.toInt() and 65535
        while (pos < size) {
            val flags = word()
            for (bit in 15 downTo 0) {
                if (pos == size) break
                val token = word()
                if (flags and (1 shl bit) == 0) {
                    dst[pos++] = (token shr 8).toByte()
                    dst[pos++] = token.toByte()
                } else {
                    val distance = 2 * (token and 2047)
                    val count = if (token < 2048) word() else token shr 11
                    require(distance in 2..pos-512 && count in 1..(size-pos)/2)
                    repeat(count*2) {
                        dst[pos] = dst[pos-distance]
                        pos++
                    }
                }
            }
        }
        return ByteBuffer.wrap(dst)
    }

    fun title(c: Canvas, mark: Bitmap) = scene(c,mark,emptyMap(),emptyMap())

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) =
        scene(c,null,art,values)

    private fun scene(c: Canvas, mark: Bitmap?, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val pixel = Paint()
        fun box(x:Int,y:Int,w:Int,h:Int,r:Int,color:Long) {
            p.color=color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x:Int,y:Int,r:Int,color:Long) {
            p.color=color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        c.drawColor(0xff1744a6.toInt())
        for (i in 0..23) {
            val color = 0xff1744a6L+i*0x030603
            box(-500,90+i*36,2240,400,0,color)
        }
        for (side in listOf(-1,1)) {
            val x=620+side*532
            for (h in listOf(0,26)) {
                val y=if(side<0) (if(mark==null)360 else 470)-h else 500-h
                val tint=if(h==0) 0xff87d6ff else 0xffebfbff
                box(x-258,y,516,100,50,tint)
                dot(x-103,y,75,tint)
                dot(x+14,y-38,98,tint)
                dot(x+120,y,60,tint)
            }
            for (i in 0..5) {
                val a=x+side*(i*96-130)
                val y=(if(mark==null)900 else 1026)+(i*59%121)
                dot(a,y,200,0xff176e64)
                dot(a,y-19,184,0xff359344)
                dot(a-36,y-105,75,0xff73ba36)
            }
        }
        box(-500,953,2240,127,0,0xff298440)
        box(-500,953,2240,22,0,0xff9bd445)
        if (mark!=null) {
            c.drawBitmap(mark,null,RectF(76f,132f,1164f,948f),pixel)
            return
        }
        fun tile(id:Int,x:Int,y:Int,s:Int) {
            val b=art[id.toString()] ?: return
            c.drawBitmap(b,null,RectF(x.toFloat(),y.toFloat(),(x+s).toFloat(),(y+s).toFloat()),pixel)
        }
        val ink=0xff28182a
        box(250,985,740,74,37,0xff135135)
        box(314,37,612,1002,80,ink)
        box(326,48,588,980,72,0xff9e471f)
        for (i in 0..8) {
            val x=350+i*60
            box(x,52,57,960,25,if(i%2==0) 0xffe58a33 else 0xffffb13b)
            box(x+8,72,6,908,3,0xffffce5e)
            box(x+37,290+i*23,7,190,3,0xffbb5823)
        }
        box(396,191,448,833,18,ink)
        for (i in 0..9) box(420+i*40,202,40,800,0,if(i%2==0) 0xff14101e else 0xff231a26)
        for (i in 0 until 200) {
            val id=values.getValue("b$i")
            if(id!=0) tile(id,420+i%10*40,962-i/10*40,40)
        }
        for (y in listOf(157,1002)) {
            box(288,y,664,45,19,ink)
            box(296,y+5,648,30,14,0xff576270)
            box(306,y+6,628,7,3,0xff99a6af)
            for (x in 320..920 step 60) {
                dot(x,y+23,12,ink)
                dot(x,y+21,9,0xffedaf47)
                dot(x-2,y+18,5,0xffffecaa)
            }
        }
        for (x in listOf(455,785)) {
            dot(x,87,74,ink)
            dot(x,85,66,0xffded0b0)
            dot(x,79,59,0xfffff7d5)
            val a=if(x<620)x+13 else x-13
            dot(a,91,41,0xff923415)
            dot(a,94,34,ink)
            dot(a-9,78,13,0xffffffff)
        }
        box(533,55,174,96,28,ink)
        val next=values.getValue("next")
        val shape=when(next) {
            0 -> "048c"
            1 -> "0159"
            2 -> "0148"
            3 -> "1458"
            4 -> "0459"
            5 -> "0125"
            else -> "0145"
        }
        val size=if(next==0)20 else if(next>=5)32 else 28
        val left=620-size*(if(next==0)1 else if(next==5)3 else 2)/2
        val top=103-size*(if(next==0)4 else if(next>=5)2 else 3)/2
        for (ch in shape) {
            val i=ch.digitToInt(16)
            tile(next+1,left+i%4*size,top+i/4*size,size)
        }
    }
}
