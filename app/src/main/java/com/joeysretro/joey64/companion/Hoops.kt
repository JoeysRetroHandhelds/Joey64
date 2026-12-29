package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object Hoops {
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
        fun image(w:Int,h:Int,pixel:(Int)->Int)=Bitmap.createBitmap(
            IntArray(w*h,pixel),w,h,Bitmap.Config.ARGB_8888)
        val europe=rom.get(0x3e).toInt()=='P'.code
        val shift=if(europe) 0xe4 else 0
        val palette=if(europe) 0xd15e0 else 0xd15c0
        val d=unpack(rom,0xb21068+shift)
        fun indexed(w:Int,h:Int,offset:Int,palette:Int):Bitmap {
            return image(w,h) { i ->
                val idx=d.get(offset+i).toInt() and 255
                val v=d.getShort(palette+idx*2).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                if(v and 1==0) 0 else -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
        }
        val result=mutableMapOf("logo" to indexed(348,275,156016,0x3d758),
            "sky" to indexed(362,312,2616,0x1c378))
        val sections=intArrayOf(0xe114ec,0xe12fa0,0xe14b48,0xe16388,
            0xe17dd8,0xe198b4,0xe1b094,0xe1cb24).map { unpack(rom,it+shift) }
        // The stands are separate 64x32 sections. Feather the shared edges.
        fun seat(cx:Int,cy:Int,u:Int,v:Int):Int {
            val block=(cy*3+cx)%8
            val pos=if(block==5 || block==6) 8192 else 6144
            val idx=sections[block].get(pos+v*64+u).toInt() and 255
            val rgb=rom.getShort(palette+idx*2).toInt()
            fun level(s:Int)=(rgb shr s and 31)*255/31
            return -0x1000000 or (level(11) shl 16) or (level(6) shl 8) or level(1)
        }
        fun mix(a:Int,b:Int,t:Int):Int {
            fun channel(s:Int)=((a shr s and 255)*(9-t)+(b shr s and 255)*t)/9
            return -0x1000000 or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
        }
        result["stands"]=image(232,104) { i ->
            val x=i%232
            val y=i/232
            val col=minOf(3,x/56)
            val row=minOf(3,y/24)
            val u=x-col*56
            val v=y-row*24
            fun strip(j:Int,b:Int):Int {
                val right=seat(col,j,u,b)
                return if(col==0 || u>=8) right else mix(seat(col-1,j,u+56,b),right,u+1)
            }
            val bottom=strip(row,v)
            if(row==0 || v>=8) bottom else mix(strip(row-1,v+24),bottom,v+1)
        }
        if(title) return result
        val font=unpack(rom,0xb0a474+shift)
        val base=font.getInt(28)+16
        for(i in 0 until font.getShort(10).toInt()) {
            val a=32+i*11
            val code=font.getShort(a).toInt()
            if(code !in 48..58) continue
            val w=font.get(a+2).toInt()
            val h=font.get(a+3).toInt()
            val x=font.getShort(a+4).toInt()
            val y=font.getShort(a+6).toInt()
            val top=font.get(a+10).toInt()
            result[code.toChar().toString()]=image((w+2)*3,42) { n ->
                val u=n/3%(w+2)-1
                val v=n/9/(w+2)+4-top
                if(u !in 0 until w || v !in 0 until h) 0 else {
                    val data=font.get(base+(y+v)*52+(x+u)/2).toInt()
                    val mask=if((x+u)%2==0) data shr 4 else data
                    ((mask and 15)*17 shl 24) or 0xffffff
                }
            }
        }
        return result
    }

    private fun backdrop(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        c.drawBitmap(art.getValue("sky"),null,RectF(-340f,-287f,1580f,1367f),p)
        p.alpha=173
        c.drawBitmap(art.getValue("stands"),null,RectF(-585f,0f,1825f,1080f),p)
        p.alpha=255
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        val half=560f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(60f,540-half,1180f,540+half),p)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(220f,38f,1020f,670f),p)
        val seconds=(values.getValue("time")+59)/60
        val clock=(seconds/60).toString()+":"+(seconds%60).toString().padStart(2,'0')
        val row=clock.map { art.getValue(it.toString()) }
        val units=row.sumOf { it.width }
        val scale=minOf(8f,1120f/units)
        p.color=0xbb000000.toInt()
        c.drawRect(-340f,697f,1580f,1023f,p)
        p.alpha=255
        var x=620f-units*scale/2
        for(tile in row) {
            val end=x+tile.width*scale
            val half=tile.height*scale/2
            c.drawBitmap(tile,null,RectF(x,860-half,end,860+half),p)
            x=end
        }
    }
}
