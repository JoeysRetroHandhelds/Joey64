package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object SnowGames {
    private fun unpack(rom:ByteBuffer,start:Int,size:Int):ByteBuffer {
        val output=ByteArray(size)
        var src=start+4
        val end=start+rom.getInt(start)
        var n=0
        fun byte():Int { require(src<end); return rom.get(src++).toInt() and 255 }
        while(src<end) {
            val v=byte()
            when {
                v<128 -> {
                    val back=(v and 3)*256+byte()
                    require(back in 1..n)
                    repeat(2+v/4) { output[n]=output[n-back]; n++ }
                }
                v<160 -> repeat(v-128) { output[n++]=byte().toByte() }
                v<192 -> error("Unexpected run")
                v<224 -> {
                    val b=byte().toByte()
                    repeat(v-190) { output[n++]=b }
                }
                v==255 -> n+=byte()+2
                else -> n+=v-222
            }
        }
        require(n==size)
        return ByteBuffer.wrap(output)
    }

    private fun pixel(d:ByteBuffer,a:Int,pal:Int=0):Int {
        val n=d.getShort(if(pal==0) a else pal+2*(d.get(a).toInt() and 255)).toInt()
        fun ch(s:Int)=(n shr s and 31)*255/31
        return if(n and 1==0) 0 else -0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
    }
    fun art(rom:ByteBuffer,title:Boolean,japan:Boolean=false):Map<String,Bitmap> {
        val scene=unpack(rom,if(japan) 0x43bd9a else 0x43bfd6,0x2ca20)
        fun image(w:Int,h:Int,f:(Int,Int)->Int)=Bitmap.createBitmap(
            IntArray(w*h) { f(it%w,it/w) },w,h,Bitmap.Config.ARGB_8888)
        fun snow(x:Int,y:Int)=pixel(scene,8+640*(239-y)+2*x)
        val mark=image(320,216) { x,y ->
            // Continue the snow below the title, blending back into the original rows.
            val source=when {
                japan && x in 91..183 && y in 150..179 -> 163+(y-150)*17/30
                !japan && x in 91..183 && y in 143..172 -> 156+(y-143)*17/30
                !japan && x in 114..208 && y>=198 -> 197
                else -> y
            }
            val color=snow(x,source)
            val edge=minOf(x,319-x,y)
            val bottom=if(x in 170..263) 215-y else {
                val distance=if(x<170) 170-x else x-263
                215-y-minOf(13,distance/3)
            }
            val fade=minOf(255,edge*18,maxOf(0,bottom)*12)
            (color and 0xffffff) or (fade shl 24)
        }
        val result=mutableMapOf("logo" to mark,"ice" to image(66,79){ x,y -> snow(254+x,y) })
        if(title) return result
        val d=if(japan) unpack(rom,0x480b4c,0x8b340) else unpack(rom,0x480564,0x87ff0)
        // Event cards use two independently paletted halves. Some are direct color.
        val cards=arrayOf(
            intArrayOf(0x25fd0,0x25dd0,0x267d0,0x25dd0),
            intArrayOf(0x26fd0,0x25dd0,0x311d8,0),
            intArrayOf(0x2bfd0,0x2bdd0,0x2c7d0,0x2bdd0),
            intArrayOf(0x2add0,0x2a3d0,0x2b5d0,0x2a3d0),
            intArrayOf(0x279d0,0x277d0,0x281d0,0x277d0),
            intArrayOf(0x2edd0,0x2ebd0,0x331e8,0),
            intArrayOf(0x2dbd0,0x2d9d0,0x2e3d0,0x2d9d0),
            intArrayOf(0x309d0,0x307d0,0x341f0,0),
            intArrayOf(0x2f7d0,0x2f5d0,0x2ffd0,0x2f5d0),
            intArrayOf(0x289d0,0x277d0,0x293d0,0x291d0),
            intArrayOf(0x2d1d0,0x2cfd0,0x321e0,0),
            intArrayOf(0x29bd0,0x291d0,0x2a5d0,0x2a3d0))
        val names=arrayOf(
            intArrayOf(0x69ae0,76,0x6a3d0,76,0),intArrayOf(0x6acc0,100,0x6b880,100,0),
            intArrayOf(0x6eda0,100,0x6f960,100,0),intArrayOf(0x6d620,100,0x6e1e0,100,0),
            intArrayOf(0x691f0,76,0x66900,80,0x66700),intArrayOf(0x722c0,76,0x68d38,80,0x67bc0),
            intArrayOf(0x71700,100,0x68720,104,0x67bc0),intArrayOf(0x70e10,76,0x68270,80,0x67bc0),
            intArrayOf(0x70e10,76,0x67dc0,80,0x67bc0),intArrayOf(0x6c440,76,0x66db0,80,0x66700),
            intArrayOf(0x70520,76,0,0,0),intArrayOf(0,0,0x67710,80,0x66700))
        for(i in cards.indices) {
            val card=cards[i]
            result["c$i"]=image(64,64) { x,y ->
                val k=if(y<32) 0 else 2
                val p=card[k+1]
                pixel(d,card[k]+((31-y%32)*64+x)*(if(p==0) 2 else 1),p)
            }
            // The Japanese bank keeps the cards in place but moves the entire label block.
            val label=names[i]
            if(japan) for(k in 0..4 step 2) if(label[k]!=0) label[k]+=0x3350
            val (a,w,b,h,p)=label
            fun text(x:Int,y:Int)=if(x<w) pixel(d,a+2*((14-y)*w+x))
                else pixel(d,b+((14-y)*h+x-w)*(if(p==0) 2 else 1),p)
            // Two speed skating cards share the discipline. The unused distance
            // in the second texture conflicts with the US menu.
            val limit=if(i in 7..8) w+14 else w+h
            val cols=(0 until limit).filter { x -> (0..14).any { y -> text(x,y)!=0 } }
            result["n$i"]=image(cols.last()-cols.first()+3,17){ x,y ->
                val src=x+cols.first()-1
                if(src !in cols.first()..cols.last() || y !in 1..15) 0 else text(src,y-1)
            }
        }
        return result
    }

    private fun sky(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        c.drawBitmap(art.getValue("ice"),null,RectF(-350f,0f,1590f,2322f),p)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        sky(c,art,p)
        val event=values.getValue("event")
        c.drawBitmap(art.getValue("logo"),null,RectF(220f,0f,1020f,540f),p)
        c.drawBitmap(art.getValue("c$event"),null,RectF(440f,560f,800f,920f),p)
        val name=art.getValue("n$event")
        val scale=minOf(6f,1140f/name.width)
        val half=scale*name.width/2
        c.drawBitmap(name,null,RectF(620-half,995f-scale*8.5f,620+half,995f+scale*8.5f),p)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        sky(c,art,p)
        c.drawBitmap(mark,null,RectF(-100f,54f,1340f,1026f),p)
    }
}
