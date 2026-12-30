package com.joeysretro.joey64.companion

import android.graphics.*

internal object ScenarioPair {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(Color.BLACK)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawCenteredImage(image,Rect(124,0,388,88),620f,192f,1188f,396f,p)
        c.drawBitmap(image,Rect(96,88,416,216),RectF(0f,584f,1240f,1080f),p)
    }

    // The first bay view starts half a tile into the left column. All three
    // sprites and the movement fills use the same quarter-pixel coordinates.
    fun column(word:Int)=((word ushr 12 and 4095)-224)/64f
    fun row(word:Int)=((word and 4095)-128)/64f

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val src=Rect()
        val dst=RectF()
        val w=1240f/13
        val h=1080f/11
        fun target(x:Float,y:Float) {
            dst.set(x*w,y*h,(x+1)*w,(y+1)*h)
        }
        for (i in 0 until 143) {
            val load=v.getValue("land$i")
            val strip=load ushr 6 and 31
            val left=load ushr 14 and 496
            src.set(left,0,left+16,16)
            target((i%13).toFloat(),(i/13).toFloat())
            c.drawBitmap(art.getValue("strip$strip"),src,dst,p)
        }
        p.color=0x8000bd49.toInt()
        for (i in 0 until 59) {
            val word=v.getValue("move$i")
            target(column(word),row(word))
            c.drawRect(dst.left,dst.top,dst.right,dst.bottom,p)
        }
        p.color=Color.WHITE
        fun sprite(key:String) {
            val word=v.getValue(key)
            target(column(word),row(word))
            c.drawBitmap(art.getValue(key),null,dst,p)
        }
        sprite("unit0")
        sprite("unit1")
        sprite("cursor")
    }
}
