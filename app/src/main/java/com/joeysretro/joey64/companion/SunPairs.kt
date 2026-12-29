package com.joeysretro.joey64.companion

import android.graphics.*

internal object SunPairs {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(0xff091c80.toInt())
        c.drawBitmap(image,null,RectF(-76f,36f,1316f,1044f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun stamp(key:String,cx:Float,cy:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(cx-w/2,cy-h/2,cx+w/2,cy+h/2),p)
        }
        c.drawColor(0xff140f19.toInt())
        stamp("sun",620f,226f,456f,380f)
        // Take NEXT from the same alphabet strip as STAGE.
        for (i in 0..3) {
            val sx=if (i==1) 0 else 8
            val y=427f+90*i
            c.drawBitmap(art.getValue("letter$i"),Rect(sx,0,sx+8,16),RectF(590f,y,650f,y+90),p)
        }
        for (side in 0..1) {
            val sign=if (side==0) -1 else 1
            val center=620f+sign*310
            // The large pair drops first. The smaller preview sits towards the sun.
            for (part in 0..3) {
                val large=part<2
                val x=620f+sign*(if (large) 404 else 150)
                val size=if (large) 320f else 188f
                val y=(if (large) 245f else 525f)+part%2*size
                stamp(v.getValue("next$side$part").toString(),x,y,size,size)
            }
            val score=v.getValue("score$side").toString()
            val w=minOf(108f,528f/score.length)
            score.forEachIndexed { index,ch ->
                val digit=ch.digitToInt()
                val sx=(digit%2)*8
                val x=center+(index-score.length*.5f)*w
                c.drawBitmap(art.getValue("num$side${digit/2}"),Rect(sx,0,sx+8,16),
                    RectF(x,913f-w,x+w,913f+w),p)
            }
        }
    }
}
