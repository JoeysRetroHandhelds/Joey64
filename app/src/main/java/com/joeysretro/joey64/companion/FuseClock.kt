package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object FuseClock {
    // Hudson's 4 KiB dictionary. Each sheet has a 16-byte descriptor.
    fun unpack(rom:ByteBuffer,start:Int):ByteBuffer {
        val src=rom.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        src.position(start)
        val size=src.int
        require(size==528 || size==16400 || size==32784)
        val ring=ByteArray(4096)
        val data=ByteArray(size)
        var n=0
        fun put(b:Byte) {
            ring[(4078+n) and 4095]=b
            data[n++]=b
        }
        while(n<size) {
            val flags=src.get().toInt()
            for(i in 0..7) {
                if(n==size) break
                if((flags shr i) and 1!=0) put(src.get())
                else {
                    val lo=src.get().toInt() and 255
                    val hi=src.get().toInt() and 255
                    val at=lo or ((hi and 240) shl 4)
                    repeat(minOf(3+(hi and 15),size-n)) { put(ring[(at+it) and 4095]) }
                }
            }
        }
        return ByteBuffer.wrap(data,16,size-16).slice()
    }

    fun pack(layers:Map<String,Bitmap>):Bitmap {
        val width=280
        val pixels=IntArray(width*98)
        fun tile(key:String,x:Int,y:Int) {
            val b=layers.getValue(key)
            val row=IntArray(b.width)
            for(j in 0 until b.height) {
                b.getPixels(row,0,b.width,0,j,b.width,1)
                for(i in row.indices) if(row[i] ushr 24!=0) pixels[(y+j)*width+x+i]=row[i]
            }
        }
        tile("a",2,16)
        tile("b",79,5)
        tile("c",191,5)
        tile("d",50,2)
        tile("e",230,24)
        tile("f",174,24)
        return Bitmap.createBitmap(pixels,width,98,Bitmap.Config.ARGB_8888)
    }

    private class Board(val c:Canvas,val art:Map<String,Bitmap>) {
        val brush=Paint(Paint.FILTER_BITMAP_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            brush.color=rgb or -0x1000000
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),brush)
        }
        fun field() {
            box(-342,0,1582,1080,0x477e19)
            for(i in -10..10) for(j in -5..5) {
                val x=620+i*108
                val y=540+j*108
                box(x-54,y-54,x+54,y+54,if((i+j)%2==0) 0x669d19 else 0x80ae1d)
                if(i%2!=0 && j%2!=0) {
                    box(x-54,y-54,x+54,y+54,0x191d27)
                    box(x-49,y-49,x+49,y+44,0xaebaca)
                    box(x-43,y-43,x+43,y+39,0x475268)
                    box(x-43,y-43,x+37,y+33,0x6f7f95)
                }
            }
        }
        fun panel(x:Int,y:Int,w:Int,h:Int) {
            fun plate(d:Int,rgb:Int) {
                box(x-w/2+d,y-h/2+d,x+w/2-d,y+h/2-d,rgb)
            }
            plate(0,0x161523)
            plate(6,0xc5ccdb)
            plate(13,0x555e79)
            plate(20,0x151e29)
            plate(28,0x214336)
            for(s in intArrayOf(-1,1)) for(t in intArrayOf(-1,1)) {
                val a=x+s*(w/2-14)
                val b=y+t*(h/2-14)
                box(a-5,b-5,a+5,b+5,0x252535)
            }
        }
        fun PageStrip.sprite(key:String,x:Int,y:Int,scale:Int) {
            val image=art["@padded/"+key] ?: art.getValue(key)
            val w=image.width*scale*.5f
            val h=image.height*scale*.5f
            tile(image,x-w,y-h,2*w,2*h)
        }
        fun counter(key:String,x:Int,y:Int,n:Int) = with(PageStrip(c,brush)) {
            panel(x,y,536,296)
            if(n<10) {
                sprite(key,x-104,y,12)
                sprite("by",x+46,y,9)
                sprite("d"+n,x+146,y,12)
            } else {
                sprite(key,x-132,y,10)
                sprite("by",x-10,y,8)
                sprite("d"+n/10,x+74,y,10)
                sprite("d"+n%10,x+165,y,10)
            }
            draw(x.toFloat())
        }
        fun play(v:Map<String,Int>) = with(PageStrip(c,brush)) {
            field()
            panel(620,204,752,328)
            val ticks=v.getValue("clock")
            val seconds=ticks/60
            val last=seconds<60
            val left=if(last) seconds else seconds/60
            val right=if(last) (ticks%60)*16667/10000 else seconds%60
            val shift=if(left>=10) 65 else 0
            if(left>=10) sprite("t"+left/10,365,204,15)
            sprite("t"+left%10,430+shift,204,15)
            sprite(if(last) "sec" else "sep",548+shift,248,11)
            sprite("t"+right/10,675+shift,204,15)
            sprite("t"+right%10,810+shift,204,15)
            draw(620f)
            counter("blast",330,560,v.getValue("blast"))
            counter("bomb",910,560,v.getValue("bomb"))
            counter("heart",330,900,v.getValue("heart"))
            counter("life",910,900,v.getValue("life"))
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        Board(c,art).play(values)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        with(Board(c,art)) {
            field()
            panel(620,540,1200,506)
            c.drawCenteredImage(mark,null,620f,351f,1080f,378f,brush)
        }
    }
}
