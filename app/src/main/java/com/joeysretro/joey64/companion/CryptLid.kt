package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

internal object CryptLid {
    /** Files in the US cartridge table start with their inclusive packed length. */
    fun unpack(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(start>=0 && length in 4..rom.limit()-start && size in 1..1048576)
        val src=rom.duplicate()
        src.limit(start+length)
        src.position(start)
        require(src.int==length)
        val out=ByteArray(size)
        var pos=0
        fun next()=src.get().toInt() and 255
        while(src.hasRemaining()) {
            val tag=next()
            when {
                tag<128 -> {
                    val distance=(tag and 3)*256+next()
                    require(distance in 1..pos)
                    repeat(2+(tag ushr 2)) {
                        out[pos]=out[pos-distance]
                        pos++
                    }
                }
                tag<160 -> {
                    val count=tag and 31
                    src.get(out,pos,count)
                    pos+=count
                }
                else -> {
                    val count=2+if(tag==255) next() else tag and 31
                    val color=if(tag<224) src.get() else 0.toByte()
                    out.fill(color,pos,pos+count)
                    pos+=count
                }
            }
        }
        require(pos==size)
        return ByteBuffer.wrap(out)
    }

    /** Clock glyphs use bit offsets. Each starts with height then width.
     * Keep the one-pixel dark surround when expanding to IA8. */
    fun font(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        val src=unpack(rom,start,length,size)
        val out=ByteArray(11*256)
        val ink=intArrayOf(0,15,79,143,207,255,255,255)
        repeat(11) { digit ->
            val entry=0xd760+(digit+16)*4
            var bit=(0xa660+src.getShort(entry).toInt())*8+src.getShort(entry+2)
            fun take(n:Int):Int {
                val value=(src.getShort(bit/8).toInt() ushr (16-n-bit%8)) and ((1 shl n)-1)
                bit+=n
                return value
            }
            val h=take(8)
            val w=take(8)
            require(w in 1..16 && h in 1..16)
            repeat(w*h) { out[256*digit+it]=ink[take(3)].toByte() }
        }
        return ByteBuffer.wrap(out)
    }

    private class Crypt(val c:Canvas,val art:Map<String,Bitmap>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(rgb:Int):Paint {
            p.color=rgb or -0x1000000
            return p
        }
        fun rect(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),ink(rgb))
        }
        fun poly(rgb:Int,vararg xy:Int) {
            val path=Path()
            path.moveTo(xy[0].toFloat(),xy[1].toFloat())
            for(i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(),xy[i+1].toFloat())
            path.close()
            c.drawPath(path,ink(rgb))
        }
        fun gradient(t:Int,b:Int,top:Int,bottom:Int) {
            p.shader=LinearGradient(0f,t.toFloat(),0f,b.toFloat(),top,bottom,Shader.TileMode.CLAMP)
            c.drawRect(-340f,t.toFloat(),1580f,b.toFloat(),p)
            p.shader=null
        }
        fun sprite(name:String,x:Int,y:Int,h:Int,alpha:Int=255) {
            val image=art[name] ?: return
            val scale=h.toFloat()/image.height
            val bitmap=art["@padded/"+name] ?: image
            val w=bitmap.width*scale/2
            val dy=bitmap.height*scale/2
            p.alpha=alpha
            c.drawBitmap(bitmap,null,RectF(x-w,y-dy,x+w,y+dy),p)
            p.alpha=255
        }
        val black=0x140f18
        val brass=0xae7035
        val gold=0xffda80
        fun circle(x:Int,y:Int,r:Int,color:Int) {
            c.drawOval((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat(),ink(color))
        }
        fun candle(x:Int,y:Int,h:Int) {
            for(i in 8 downTo 1) {
                val r=18+i*12
                ink(0xff840e).alpha=8+i
                c.drawOval(x-r.toFloat(),y-40f-r,x+r.toFloat(),y-40f+r,p)
            }
            poly(0xb86832,x-19,y,x+19,y,x+17,y+h,x-17,y+h)
            rect(x-16,y,x+9,y+h,0xe8b878)
            rect(x-12,y,x-7,y+h,0xffecac)
            poly(0xffefb0,x-21,y-4,x+19,y-4,x+16,y+24,x+9,y+7,x,y+39,x-7,y+6,x-20,y+17)
            rect(x-2,y-25,x+2,y+2,black)
            poly(0xf48a27,x-5,y-105,x+21,y-32,x+8,y-11,x-7,y-10,x-20,y-38)
            poly(0xfff4b0,x+2,y-75,x+11,y-29,x,y-16,x-13,y-35)
            rect(x-33,y+h,x+33,y+h+7,gold)
            poly(brass,x-33,y+h+7,x+33,y+h+7,x+10,y+h+30,x-10,y+h+30)
        }
        fun wall() {
            rect(-340,0,1580,1080,black)
            for(j in 0..8) for(i in -4..4) {
                val x=620+280*i-(j%2)*140
                val y=j*130
                val stone=0x302537+((i*i+j*13)%6)*0x020202
                poly(stone,x+3,y+16,x+18,y+3,x+256,y+3,x+276,y+19,x+276,y+109,
                    x+261,y+126,x+17,y+126,x+3,y+112)
                rect(x+18,y+4,x+256,y+9,0x514151)
                rect(x+16,y+115,x+262,y+125,0x241c2b)
            }
            gradient(0,540,0xc1000000.toInt(),0x18000000)
            gradient(540,1080,0x18000000,0xd2000000.toInt())
            for(s in intArrayOf(-1,1)) {
                val x=620+492*s
                poly(black,x-44,522,x,466,x+44,522,x+32,774,x,842,x-32,774)
                rect(x-10,530,x+10,775,brass)
                rect(x-5,530,x+2,775,gold)
                for(y in intArrayOf(617,749)) {
                    circle(x,y,24,brass)
                    circle(x,y,15,0x662038)
                    circle(x-4,y-5,6,0xff9973)
                }
                for(side in intArrayOf(-1,1)) {
                    val arm=x+side*75
                    poly(brass,x,670,arm-side*21,642,arm-side*8,572,arm+side*8,572,arm,650,x,695)
                    candle(arm,459,99)
                }
                candle(x,302,212)
            }
        }
        fun coffin() {
            fun rim(inset:Int,color:Int) {
                poly(color,382+inset,26+inset,858-inset,26+inset,1010-inset,300,
                    900-inset,1055-inset,340+inset,1055-inset,230+inset,300)
            }
            rim(0,black)
            rim(9,0x71626a)
            rim(15,0x30252c)
            rim(39,brass)
            rim(45,0x481020)
            rim(64,0x791932)
            rim(75,0x561127)
            for(x in 420..820 step 50) for(y in intArrayOf(52,1029)) {
                circle(x,y,10,black)
                circle(x,y,7,brass)
                circle(x-2,y-2,3,gold)
            }
            for(s in intArrayOf(-1,1)) for(j in 0..8) {
                val x=620+s*(364-12*j)
                val y=309+82*j
                circle(x,y,11,black)
                circle(x,y,7,brass)
                circle(x-2,y-2,3,gold)
            }
        }
        fun clock(hour:Int,minute:Int) {
            val time=hour.toString().padStart(2,'0')+":"+minute.toString().padStart(2,'0')
            val widths=time.map { (art[it.toString()]?.width ?: 0)*7 }
            var x=620-(widths.sum()+4*8)/2
            time.forEachIndexed { i,ch ->
                val name=ch.toString()
                val height=(art[name]?.height ?: 0)*7
                sprite(name,x+widths[i]/2,864,height)
                x+=widths[i]+8
            }
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val hero=values["hero"] ?: return
        val hp=values["hp"] ?: return
        val hour=values["hour"] ?: return
        val minute=values["minute"] ?: return
        if(hero !in 0..1 || hp !in 0..100 || hour !in 0..23 || minute !in 0..59) return
        with(Crypt(c,art)) {
            wall()
            coffin()
            for((r,color) in listOf(211 to black,203 to brass,197 to gold,191 to 0x39242b,166 to black)) {
                rect(620-r,367-r,620+r,367+r,color)
            }
            for(x in intArrayOf(441,799)) for(y in intArrayOf(188,546)) {
                circle(x,y,11,black)
                circle(x,y,8,gold)
                circle(x,y,5,0x93253c)
            }
            sprite("hero"+hero,620,367,320)
            rect(390,651,850,707,black)
            rect(396,657,844,701,brass)
            rect(401,662,839,696,black)
            if(hp>0) {
                val end=410+420*hp/100
                rect(410,668,end,690,0x95cf51)
                rect(410,668,end,675,0xe6fc91)
            }
            for(x in intArrayOf(390,850)) {
                poly(brass,x,644,x+17,679,x,714,x-17,679)
                poly(gold,x,658,x+8,679,x,700,x-8,679)
            }
            rect(420,778,820,950,brass)
            rect(426,784,814,944,black)
            clock(hour,minute)
        }
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        with(Crypt(c,art)) {
            wall()
            coffin()
            ink(black).alpha=95
            c.drawRect(-340f,0f,1580f,1080f,p)
            p.alpha=255
            val dy=376f*mark.height/mark.width
            c.drawBitmap(mark,null,RectF(244f,536-dy,996f,536+dy),p)
        }
    }
}
