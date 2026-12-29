package com.joeysretro.joey64.companion

import android.graphics.*

internal object PiecePreview {
    // The preview uses its own orientation, independent of the falling piece.
    // Each nibble describes one row, starting at its leftmost cell.
    private val cells=intArrayOf(0x33,0x0f,0x63,0x36,0x27,0x47,0x17)

    fun title(c:Canvas,mark:Bitmap) {
        c.drawBitmap(mark,null,RectF(-90f,0f,1330f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun image(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        image("photo",-160f,-45f,1560f,1170f)
        p.color=0x9400091b.toInt()
        c.drawRect(-360f,0f,1600f,1080f,p)
        val shape=v.getValue("shape")
        val color=v.getValue("color")
        val width=when(shape){0 -> 2; 1 -> 4; else -> 3}
        val top=if(shape==1) 153f else 45f
        for (i in 0..7) if(cells[shape] and (1 shl i)!=0) {
            val x=620f-108f*width+216f*(i%4)
            image("cell$color",x,top+216f*(i/4),216f,216f)
        }
        fun line(label:String,key:String,y:Float) {
            for ((i,letter) in label.withIndex()) image(letter.toString(),60f+i*83f,y,96f,124f)
            val value=v.getValue(key).toString()
            val step=minOf(106f,664f/value.length)
            for ((i,digit) in value.withIndex())
                image(digit.toString(),1180f-step*(value.length-i),y+16f,step,98f)
        }
        line("SCORE","score",550f)
        line("LEVEL","level",726f)
        line("LINES","lines",902f)
    }
}
