package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object Wrestle {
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
        // The menu stores TIM palettes and image indices in little endian order.
        fun panel(start:Int,stride:Int,w:Int,h:Int):Bitmap {
            val data=unpack(rom,start).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            require(data.getShort(540).toInt()*2==stride && w<=stride)
            return image(w,h) { n ->
                val idx=data.get(544+n/w*stride+n%w).toInt() and 255
                val v=data.getShort(20+idx*2).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                -0x1000000 or (ch(0) shl 16) or (ch(5) shl 8) or ch(10)
            }
        }
        val backstage=rom.get(0x3d).toInt()=='V'.code
        fun indexed(data:ByteBuffer,start:Int,stride:Int,w:Int,h:Int,palette:Int)=image(w,h) { n ->
            val idx=data.get(start+n/w*stride+n%w).toInt() and 255
            val v=rom.getShort(palette+idx*2).toInt()
            fun ch(s:Int)=(v shr s and 31)*255/31
            if(v and 1==0) 0 else -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
        }
        val europeanMayhem=rom.get(0x3d).toInt()=='M'.code && rom.get(0x3e).toInt()=='P'.code
        val titleDelta=if (europeanMayhem) -0xfb0 else 0
        val hudDelta=if (europeanMayhem) -0xfa8 else 0
        val result=if(backstage) {
            val d=unpack(rom,0x42f214)
            mutableMapOf("logo" to indexed(d,142,512,338,180,0x442f54),
                "blue" to indexed(d,0,512,105,180,0x442f54))
        } else mutableMapOf("logo" to panel(0x544ba0 + titleDelta,512,512,155),
            "blue" to panel(0x535b80 + titleDelta,372,90,115))
        if(title) return result
        result["frame"]=if(backstage) indexed(rom,0x1d4d74,137,137,22,0x1d5954)
            else panel(0x378ab0 + hudDelta,80,80,16)
        val font=if(backstage) rom.duplicate().apply { position(0x1dd664) }.slice()
            else unpack(rom,0x36d7f0 + hudDelta)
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
            fun mask(u:Int,v:Int):Int {
                val data=font.get(base+(y+v)*stride+(x+u)/2).toInt()
                return (if((x+u)%2==0) data shr 4 else data) and 15
            }
            // Drop faint side bearings before adding the same filter gutter on each side.
            fun ink(u:Int)=(0 until h).any { mask(u,it)>=8 }
            val left=(0 until w).first(::ink)
            val right=(0 until w).last(::ink)
            val gutter=if(code==58) 2 else 1
            val width=right-left+1+2*gutter
            result[code.toChar().toString()]=image(width,16) { n ->
                val u=n%width-gutter+left
                val v=n/width-top+6
                if(u !in left..right || v !in 0 until h) 0
                else (mask(u,v)*17 shl 24) or 0xffffff
            }
        }
        return result
    }

    private fun backdrop(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        c.drawBitmap(art.getValue("blue"),null,RectF(-340f,-1400f,1580f,2526f),p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        val bounds=if(mark.height==180) RectF(0f,12f,1240f,1068f) else RectF(0f,240f,1240f,840f)
        c.drawBitmap(mark,null,bounds,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        val logo=art.getValue("logo")
        val backstage=logo.height==180
        val bounds=if(backstage) RectF(204f,18f,1036f,727f) else RectF(0f,44f,1240f,644f)
        c.drawBitmap(logo,null,bounds,p)
        val frame=if(backstage) RectF(15f,745f,1225f,1056f) else RectF(75f,688f,1165f,1037f)
        c.drawBitmap(art.getValue("frame"),null,frame,p)
        val seconds=values.getValue("ticks")/(if(backstage) 100 else 30)
        val clock=(seconds/60).toString().padStart(if(backstage) 1 else 2,'0')+":"+(seconds%60).toString().padStart(2,'0')
        val row=clock.map { art.getValue(it.toString()) }
        val units=row.sumOf { it.width }
        val scale=if(backstage) minOf(13f,625f/units) else minOf(11f,920f/units)
        var x=620f-units*scale/2
        for((index,tile) in row.withIndex()) {
            // The right dot edge falls at half opacity. Balance that optical gap.
            val shift=if(!backstage && clock[index]==':') scale*0.25f else 0f
            val end=x+tile.width*scale
            val cell=if(backstage) RectF(x,790f,end,1024f) else RectF(x+shift,756f,end+shift,970f)
            c.drawBitmap(tile,null,cell,p)
            x=end
        }
    }
}