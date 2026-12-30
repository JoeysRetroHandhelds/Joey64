package com.joeysretro.joey64.companion

import android.graphics.*

internal object CabinPulse {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(38,8,282,124),RectF(0f,0f,1240f,603f),p)
        c.drawBitmap(image,Rect(38,124,282,158),RectF(0f,603f,1240f,1080f),p)
        c.drawCenteredImage(image,Rect(0,160,192,224),620f,610f,1176f,392f,p)
    }

    fun color(word:Int):Int {
        fun channel(shift:Int)=(word ushr shift and 31)*255/31
        return (0xff shl 24) or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(Color.BLACK)
        val p=Paint()
        val dst=RectF()
        fun tile(i:Int,x:Int,y:Int) {
            val image=art.getValue("part$i")
            val left=(x-30)*5f
            val top=(y-8)*5f
            dst.set(left,top,left+image.width*5,top+image.height*5)
            c.drawBitmap(image,null,dst,p)
        }
        for (i in 0..7) tile(i,144+32*(i/2),12+64*(i%2))
        for (i in 0 until 30) tile(14+i,i/6*64,i%6*32)
        tile(44,192,0)
        p.color=Color.BLACK
        c.drawRect(0f,756f,1240f,1080f,p)
        // The two sweeps cycle their palettes independently. The intensity
        // tiles preserve the original palette indices in the alpha channel.
        val indices=IntArray(256)
        val colors=IntArray(32)
        fun trace(key:String,y:Float,src:Rect) {
            dst.set(32f,y,212f,y+96f)
            p.color=Color.WHITE
            c.drawBitmap(art.getValue(key),src,dst,p)
            for (i in 1..31) colors[i]=color(v.getValue("$key$i"))
            for (i in 0..4) {
                art.getValue("${key}Tile$i").getPixels(indices,0,16,0,0,16,16)
                for (j in indices.indices) {
                    val index=indices[j] ushr 24
                    if (index !in 1..31) continue
                    p.color=colors[index]
                    val left=244f+12*(i*16+j%16)
                    val top=y-16f+8*(j/16)
                    c.drawRect(left,top,left+12f,top+8f,p)
                }
            }
        }
        trace("hp",788f,Rect(29,6,60,22))
        trace("mp",948f,Rect(0,6,25,22))
    }
}
