package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object CourtClock {
    // Left Field blocks are 8 KiB, with control bits consumed low first.
    fun decode(rom:ByteBuffer,start:Int,length:Int,size:Int,firstBlock:Int=0):ByteBuffer {
        val out=ByteArray(size)
        var n=0
        val base=start-4
        for(block in 0 until (size+8191)/8192) {
            val header=start+8+4*(firstBlock+block)
            val entry=rom.getInt(header)
            var pos=base+(entry ushr 4)
            val end=base+(rom.getInt(header+4) ushr 4)
            require(pos>=start && end<=start+length && entry and 15==1)
            var flags=1
            fun byte():Int { require(pos<end); return rom.get(pos++).toInt() and 255 }
            fun bits(count:Int):Int {
                var result=0
                repeat(count) {
                    if(flags==1) flags=byte() or 256
                    result=result*2+(flags and 1)
                    flags=flags shr 1
                }
                return result
            }
            val stop=minOf(size,n+8192)
            while(n<stop) {
                if(bits(1)==0) { out[n++]=byte().toByte(); continue }
                var count=2
                if(bits(1)!=0) {
                    var code=bits(2)
                    if(code==0) {
                        code=bits(4)
                        if(code==0) code=15+byte().also { require(it!=0) }
                        code+=3
                    }
                    count+=code
                }
                val distance=when(bits(2)) {
                    0 -> 1+bits(5)
                    1 -> 33+bits(7)
                    2 -> 161+byte()*2+bits(1)
                    else -> 673+byte()*4+bits(2)
                }
                require(n>=distance && n+count<=stop)
                repeat(count) { out[n]=out[n-distance]; n++ }
            }
        }
        return ByteBuffer.wrap(out)
    }

    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        fun color(data:ByteBuffer,index:Int):Int {
            val v=data.getShort(2*index).toInt()
            fun channel(s:Int)=(v shr s and 31)*255/31
            return -0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        fun image(px:IntArray,w:Int)=Bitmap.createBitmap(px,w,px.size/w,Bitmap.Config.ARGB_8888)
        val screen=decode(rom,0x48f258,0x13dec,0x40d00)
        val px=IntArray(576*460) { color(screen,screen.get(512+it).toInt() and 255) }
        // Fill the developer credit strip with the adjoining stands.
        for(y in 374..394) for(x in 169..499) px[y*576+x]=px[(y+22)*576+x]
        // Rotate the continuous apron up the sides, retaining the original scale.
        val crowd=IntArray(54*576) { i ->
            val alpha=minOf(255,minOf(i%54,53-i%54)*25)
            (px[(453-i%54)*576+i/54] and 0xffffff) or (alpha shl 24) }
        for(i in px.indices) {
            val edge=minOf(i%576,575-i%576,459-i/576)
            val alpha=minOf(255,edge*8)
            px[i]=(px[i] and 0xffffff) or (alpha shl 24)
        }
        val result=mutableMapOf("logo" to image(px,576),"crowd" to image(crowd,54))
        if(title) return result
        val hud=decode(rom,0x3c43f8,0xc94,0x5d88)
        // The game animates the palette, keeping all segment shapes fixed.
        val layers=Array(24) { IntArray(86*30) }
        for(i in layers[0].indices) {
            // Reflect the open end of the HUD frame when detached from the screen edge.
            val x=i%86
            val idx=hud.get(0x698+i/86*96+(if(x>71) 85-x else x)).toInt() and 255
            if(idx in 1..23) {
                layers[0][i]=-0x1000000
                layers[idx][i]=color(hud,214)
            } else if(idx!=0) layers[0][i]=color(hud,idx)
        }
        layers.forEachIndexed { i,pixels -> result["s$i"]=image(pixels,86) }
        return result
    }

    private fun arena(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        p.alpha=72
        val crowd=art.getValue("crowd")
        c.drawBitmap(crowd,null,RectF(-350f,-2160f,100f,2640f),p)
        c.drawBitmap(crowd,null,RectF(1140f,-2520f,1590f,2280f),p)
        p.alpha=255
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        arena(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(102f,0f,1138f,827.36f),p)
        val panel=RectF(190f,750f,1050f,1050f)
        for(i in 0..23) if(i==0 || values.getValue("s$i")==0xff85)
            c.drawBitmap(art.getValue("s$i"),null,panel,p)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        arena(c,art,p)
        c.drawBitmap(mark,null,RectF(0f,0f,1240f,990.28f),p)
    }
}