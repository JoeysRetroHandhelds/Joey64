package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object StockTrack {
    /**
     * The game's own packing, read from the low bit up: a 0 and a plain byte, or a 1, a length and how
     * far back to copy from. The header has the size and how many bits the distance and length take.
     */
    fun unpack(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(size in 1..65536 && length in 9..size+size/8+64 && start in 0..rom.limit()-length)
        val r=rom.duplicate().apply { order(java.nio.ByteOrder.BIG_ENDIAN) }
        val far=r.getShort(start+4).toInt()
        val long=r.getShort(start+6).toInt()
        require(r.getInt(start)==size && far in 1..12 && long in 1..8)
        val out=ByteArray(size)
        var n=(1 shl far)+1
        require(n<=size && 8+n<=length)
        for(i in 0 until n) out[i]=r.get(start+8+i)
        var bit=(8L+n)*8
        fun bits(count:Int):Int {
            require(bit+count<=length*8L)
            var v=0
            for(i in 0 until count) {
                v=v or ((r.get(start+(bit shr 3).toInt()).toInt() shr (bit and 7).toInt() and 1) shl i)
                bit++
            }
            return v
        }
        while(n<size) {
            if(bits(1)==0) out[n++]=bits(8).toByte()
            else {
                val count=bits(long)+1
                val back=bits(far)+1
                require(back<=n)
                for(i in 0 until minOf(count,size-n)) { out[n]=out[n-back]; n++ }
            }
        }
        return ByteBuffer.wrap(out)
    }

    private class Panel(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,rgb:Int) {
            p.color=Color.BLACK or rgb
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        init {
            box(-400,0,2040,1080,0x121936)
            c.save()
            c.translate(620f,540f)
            c.rotate(-13f)
            for(i in -15..14)for(j in -10..9) {
                box(i*80,j*80,81,81,if((i+j)%2==0)0x202a46 else 0x141c31)
            }
            for(y in listOf(-486,428)) {
                box(-1200,y,2400,58,0x0d1020)
                box(-1200,y+4,2400,50,0xc59224)
                box(-1200,y+10,2400,6,0xffed92)
                box(-1200,y+42,2400,12,0x735017)
            }
            c.restore()
        }
        fun board(top:Int,height:Int) {
            box(30,top-14,1180,height+28,0x080b16)
            box(34,top-10,1172,height+20,0x9ca5bd)
            box(38,top-6,1164,height+12,0x384367)
            box(42,top-2,1156,height+4,0x080d20)
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Panel(c)) {
        board(202,676)
        c.drawBitmap(image,null,RectF(44f,201.6f,1196f,878.4f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Panel(c)) {
        board(76,928)
        val track=art.getValue("@padded/track"+values.getValue("track"))
        // The road courses and the triangle cross the middle: the word goes under those.
        val under=values.getValue("track") in setOf(12,14,17)
        val across=minOf(820f/track.width,(if(under) 316f else 462f)/track.height)*track.width
        val middle=if(under) 243f else 316f
        val high=across*track.height/track.width
        val left=PageInk.start(track,620f,across)
        c.drawBitmap(track,null,RectF(left,middle-high/2,left+across,middle+high/2),p)
        box(44,563,1152,6,0xb28423)
        box(44,569,1152,3,0xffe49b)
        val font=art.getValue("@padded/font")
        // The race HUD stores three rows of italic type. Each source
        // rectangle includes the transparent gutter around that glyph.
        fun digit(n:Int)=when(n) {
            0 -> Rect(156,2,166,14)
            1 -> Rect(171,2,177,14)
            2 -> Rect(180,2,191,14)
            else -> Rect((n-3)*12,18,(n-3)*12+10,30)
        }
        val label=PageStrip(c,p)
        fun letter(x:Float,u:Int,v:Int,w:Int) {
            val src=Rect(u,v,u+w,v+12)
            val s=if(under) 10f else 16f
            repeat(2){label.tile(font,x*s/16,if(under) 420f else 228f,s*w,12*s,src)}
        }
        letter(0f,108,34,9)
        letter(139f,164,18,13)
        letter(342f,164,34,10)
        label.draw(620f)
        // Both numbers take the size the race's length needs, so nothing moves from lap to lap.
        val scale=when(values.getValue("total")) { in 0..9 -> 30f; in 10..99 -> 24f; else -> 17f }
        val apart=when(scale) { 30f -> 240f; 24f -> 290f; else -> 300f }
        fun number(x:Float,n:Int) {
            val row=PageStrip(c,p)
            var at=0f
            for(d in n.toString()) {
                val src=digit(d-'0')
                repeat(2){row.tile(font,at,780f-6*scale,src.width()*scale,12*scale,src)}
                at+=(src.width()-1)*scale
            }
            row.draw(x)
        }
        number(620f-apart,values.getValue("lap"))
        c.save()
        c.translate(620f,780f)
        c.rotate(20f)
        box(-10,-132,20,264,0xf5bf46)
        c.restore()
        number(620f+apart,values.getValue("total"))
    }
}
