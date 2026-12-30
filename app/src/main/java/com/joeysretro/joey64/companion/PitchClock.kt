package com.joeysretro.joey64.companion

import android.graphics.*

internal object PitchClock {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,0,256,256),RectF(0f,0f,1240f,1080f),p)
        c.drawCenteredImage(image,Rect(0,256,320,416),620f,-30f,1240f,620f,p)
    }

    fun digits(minutes:Int,seconds:Int)=intArrayOf(12,11,minutes,10,seconds/10,seconds%10,13)

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val src=Rect()
        val dst=RectF()
        val field=art.getValue("pitch")
        src.set(0,0,64,64)
        dst.set(0f,0f,1240f,785f)
        c.drawBitmap(field,src,dst,p)
        src.set(0,0,64,24)
        dst.set(0f,785f,1240f,1080f)
        c.drawBitmap(art.getValue("goal"),src,dst,p)
        p.alpha=100
        for (y in 0..3) for (x in 0..3) {
            dst.set(x*310f,y*270f,x*310f+310,y*270f+270)
            c.drawBitmap(art.getValue("grass"),null,dst,p)
        }
        p.alpha=255
        val board=art.getValue("board")
        val cells=digits(v.getValue("minutes"),v.getValue("seconds"))
        fun cell(d:Int,left:Float) {
            val x=(d%8)*8
            val y=(d/8)*16
            src.set(x,y,x+8,y+16)
            dst.set(left,360f,left+176f,720f)
            c.drawBitmap(board,src,dst,p)
        }
        // End caps occupy three and four columns respectively. Fill the
        // board with unlit cells before placing the four lit ones.
        for (i in cells.indices) cell(when (i) { 0,6 -> cells[i]; else -> 11 },620f+(i*8-28.5f)*22f)
        val lights=PageInk()
        for (i in 2..5) {
            val d=cells[i]
            val lit=PageInk.measure(8,16) { x,y ->
                val pixel=board.getPixel((d%8)*8+x,(d/8)*16+y)
                if ((pixel ushr 16 and 255)-(pixel and 255)>96) pixel else 0
            }
            if (lit!=null) lights.add((i-2)*176f,176f,lit)
        }
        val left=lights.shift(620f)
        for (i in 2..5) cell(cells[i],left+(i-2)*176f)
    }
}
