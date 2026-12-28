package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

internal object SkyTrial {
    // Titus flag words reload immediately on consuming bit 16, before the next payload byte.
    fun logo(data:ByteBuffer):Bitmap {
        var at=17
        fun byte()=data.get(at++).toInt() and 255
        fun word()=byte() or (byte() shl 8) or 65536
        var bits=word()
        fun bit():Int {
            val result=bits and 1
            bits=bits ushr 1
            if(bits==1) bits=word()
            return result
        }
        val image=ByteArray(320*256*4)
        var n=0
        while(n<image.size) {
            if(bit()!=0) {
                image[n++]=byte().toByte()
                continue
            }
            val longForm=bit()!=0
            val low=byte()
            var high=-1
            var length=2
            if(!longForm) {
                if(bit()!=0) {
                    repeat(3) { high=2*high+bit() }
                    high--
                } else require(low!=255)
            } else {
                high=2*high+bit()
                if(bit()==0) {
                    var delta=2
                    while(delta<16 && bit()==0) {
                        high=2*high+bit()
                        delta*=2
                    }
                    high-=delta
                }
                length=3
                while(length<7 && bit()==0) length++
                if(length==7) length=when {
                    bit()!=0 -> 7+bit()
                    bit()!=0 -> 17+byte()
                    else -> 9+4*bit()+2*bit()+bit()
                }
            }
            var src=n+high*256+low
            require(src in 0 until n && length<=image.size-n)
            repeat(length) { image[n++]=image[src++] }
        }
        val sheet=ByteBuffer.wrap(image)
        val pixels=IntArray(320*240) { i ->
            val x=i%320
            val y=i/320
            val tile=(y/32)*10+x/32
            val offset=tile*1024+(y%32)*32+x%32
            (sheet.getInt(offset*4) ushr 8) or -0x1000000
        }
        return Bitmap.createBitmap(pixels,320,240,Bitmap.Config.ARGB_8888)
    }

    private class View(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun skyline() {
            p.shader=LinearGradient(0f,0f,0f,870f,0xff2360ac.toInt(),0xffd2edff.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-341f,0f,1581f,1080f,p)
            p.shader=null
            for(i in -10..10) {
                val x=620+i*114
                val y=905-min(610,abs(i)*74)+(i*i*17)%92
                box(x-47,y-20,x+47,1080,0x476688)
                box(x-31,y-44,x+31,y,0x305377)
                box(x-52,y,x+52,1080,0x7298bc)
                box(x+16,y,x+52,1080,0x305277)
                for(j in 0..22) {
                    val t=y+14+32*j
                    box(x-42,t,x+6,t+12,0xb8ddf6)
                    box(x+24,t,x+43,t+12,0x6389b5)
                }
            }
        }
        fun rim(x:Int,y:Int,r:Int,rgb:Int) {
            p.color=rgb or -0x1000000
            c.drawOval((x-r).toFloat(),(y-r).toFloat(),(x+r).toFloat(),(y+r).toFloat(),p)
        }
        fun play(art:Map<String,Bitmap>,v:Map<String,Int>) {
            skyline()
            rim(620,540,510,0x183158)
            rim(620,540,498,0xf2c34e)
            rim(620,540,485,0xffed98)
            rim(620,540,475,0x946526)
            rim(620,540,464,0x132447)
            fun icon(key:String,x:Int,y:Int,scale:Int) {
                val b=art["@padded/"+key] ?: art.getValue(key)
                val w=b.width*scale*.5f
                val h=b.height*scale*.5f
                c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),p)
            }
            icon("shield",620,325,18)
            box(291,512,949,700,0x486584)
            box(297,518,943,694,0x080b10)
            val a=v.getValue("minutes")
            val b=v.getValue("seconds")
            val digits=intArrayOf(a/10,a%10,10,b/10,b%10)
            for(i in digits.indices) icon(digits[i].toString(),368+i*126,606,7)
            box(346,750,894,836,0xaed9f2)
            box(352,756,888,830,0x080f23)
            val edge=362+(516*Float.fromBits(v.getValue("meter")).coerceIn(0f,100f)/100).roundToInt()
            if(edge>362) {
                box(362,766,edge,820,0xe22418)
                box(362,766,edge,782,0xffac29)
            }
        }
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        View(c).play(art,values)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        with(View(c)) {
            skyline()
            box(8,78,1232,1002,0x153457)
            box(14,84,1226,996,0xa9d8ff)
            c.drawBitmap(mark,null,RectF(20f,90f,1220f,990f),p)
        }
    }
}
