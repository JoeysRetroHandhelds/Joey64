package com.joeysretro.joey64.companion

import android.graphics.*

internal object EggTurn {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xffd1ebff.toInt())
        fun piece(i:Int,x:Float,y:Float,size:Float) {
            val shell=art.getValue(i.toString())
            c.save()
            c.translate(x,y)
            c.scale(size/64f,size/64f)
            c.save()
            c.scale(1f,-1f)
            c.drawBitmap(shell,null,RectF(-32f,-32f,32f,32f),p)
            c.restore()
            // Reuse the case's clear strip behind the current board count.
            p.color=shell.getPixel(32,43)
            c.drawRect(-12.5f,-11.5f,12.5f,14.5f,p)
            val digits=v.getValue("piece$i").toString()
            digits.forEachIndexed { j,ch ->
                val cell=26+ch.digitToInt()
                val sx=cell%5*16
                val sy=cell/5*16
                val dx=11f*j-5.5f*digits.length
                c.drawBitmap(art.getValue("number"),Rect(sx,sy,sx+16,sy+16),RectF(dx,-8f,dx+11f,11f),p)
            }
            c.restore()
        }
        val turn=v.getValue("turn")
        piece(turn,620f,346f,672f)
        (0..3).filter { it!=turn }.forEachIndexed { j,i -> piece(i,230f+390f*j,862f,392f) }
    }
}
