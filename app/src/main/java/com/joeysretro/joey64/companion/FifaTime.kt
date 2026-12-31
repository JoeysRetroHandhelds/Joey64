package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object FifaTime {
    // EA RefPack stores the uncompressed size in three bytes.
    private fun unpack(rom:ByteBuffer,start:Int):ByteBuffer {
        var pos=start
        fun byte()=rom.get(pos++).toInt() and 255
        require(byte()==16 && byte()==251)
        val size=byte()*65536+byte()*256+byte()
        require(size in 1..262144)
        val data=ByteArray(size)
        var n=0
        fun copy(literal:Int,count:Int,back:Int) {
            require(n+literal+count<=size)
            repeat(literal) { data[n++]=byte().toByte() }
            require(back<=n)
            repeat(count) { data[n]=data[n-back]; n++ }
        }
        while(n<size) {
            val v=byte()
            when {
                v<128 -> copy(v and 3,3+(v shr 2 and 7),1+(v and 96)*8+byte())
                v<192 -> {
                    val b=byte()
                    copy(b shr 6,4+(v and 63),1+(b and 63)*256+byte())
                }
                v<224 -> {
                    val back=1+(v and 16)*4096+byte()*256+byte()
                    copy(v and 3,5+(v and 12)*64+byte(),back)
                }
                v<252 -> copy((v-223)*4,0,0)
                else -> { copy(v and 3,0,0); break }
            }
        }
        require(n==size)
        return ByteBuffer.wrap(data)
    }

    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        val cup=rom.get(0x3c).toInt()==56
        // The three RefPack streams move together in each checked European copy.
        val shift=if(rom.get(0x3e).toInt()!=80) 0 else if(cup) -0x16138 else 0x5dc
        fun image(w:Int,h:Int,pixel:(Int)->Int)=Bitmap.createBitmap(
            IntArray(w*h,pixel),w,h,Bitmap.Config.ARGB_8888)
        fun indexed(start:Int,w:Int,h:Int,offset:Int,palette:Int):Bitmap {
            val d=unpack(rom,start+shift)
            return image(w,h) { i ->
                val idx=d.get(offset+i).toInt() and 255
                val v=d.getShort(palette+idx*2).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                if(v and 1==0) 0 else -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
        }
        val japan=cup && rom.get(0x3e).toInt()=='J'.code
        val result=if(cup) mutableMapOf("logo" to indexed(if(japan) 0xa20740 else 0x9f8704,306,74,0x1640,0x6ec8),
            "sky" to indexed(if(japan) 0x945450 else 0x91d468,256,78,0x68,0x4e78))
        else mutableMapOf("logo" to indexed(0xc637b8,310,185,48,0xe048),
            "sky" to indexed(0xb59958,256,192,40,0xc038))
        if(title) return result
        val font=unpack(rom,(if(japan) 0x910e48 else if(cup) 0x8f84fc else 0xaf226c)+shift)
        val base=font.getInt(28)+16
        val stride=font.getShort(base-12).toInt()/2
        for(i in 0 until font.getShort(10).toInt()) {
            val a=32+i*11
            val code=font.getShort(a).toInt()
            if(code !in 48..58) continue
            val w=font.get(a+2).toInt()
            val h=font.get(a+3).toInt()
            val x=font.getShort(a+4).toInt()
            val y=font.getShort(a+6).toInt()
            val top=font.get(a+10).toInt()
            result[code.toChar().toString()]=image(w+2,if(cup) 12 else 20) { n ->
                val u=n%(w+2)-1
                val v=n/(w+2)-top+(if(cup) 2 else -2)
                if(u !in 0 until w || v !in 0 until h) 0 else {
                    val data=font.get(base+(y+v)*stride+(x+u)/2).toInt()
                    val mask=if((x+u)%2==0) data shr 4 else data
                    ((mask and 15)*17 shl 24) or 0xffffff
                }
            }
        }
        return result
    }

    private fun backdrop(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        val sky=art.getValue("sky")
        // Road to World Cup uses a wide framebuffer displayed on a 4:3 TV.
        val rect=if(sky.height==78) RectF(-490f,0f,1730f,1080f)
            else RectF(-340f,-180f,1580f,1260f)
        c.drawBitmap(sky,null,rect,p)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        val half=if(art.getValue("sky").height==78) 217f else 560f*mark.height/mark.width
        c.drawCenteredImage(mark,null,620f,540-half,1120f,2*half,p)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        val cup=art.getValue("sky").height==78
        val logo=art.getValue("logo")
        if(cup) c.drawCenteredImage(logo,null,620f,130f,1120f,434f,p)
        else c.drawCenteredImage(logo,null,620f,58f,992f,592f,p)
        val time=values.getValue("time")
        val seconds=if(cup) {
            // The half clock stops in injury time. Subtracting the two running
            // counters gives the starting time of the current half.
            val start=values.getValue("total")-values.getValue("elapsed")
            ((start+time)*2700/values.getValue("length")).coerceIn(0,7200)
        } else time
        val clock=(seconds/60).toString().padStart(if(cup) 2 else 1,'0')+":"+(seconds%60).toString().padStart(2,'0')
        val row=clock.map { art.getValue(it.toString()) }
        val units=row.sumOf { it.width }
        val scale=minOf(if(cup) 16f else 13f,1120f/units)
        p.color=0xbc000000.toInt()
        c.drawRect(-340f,710f,1580f,1010f,p)
        p.alpha=255
        val strip=PageStrip(c,p)
        var x=0f
        for(tile in row) {
            val half=tile.height*scale*(if(cup) 0.8f else 0.5f)
            strip.tile(tile,x,860-half,tile.width*scale,2*half)
            x+=tile.width*scale
        }
        strip.draw(620f)
    }
}
