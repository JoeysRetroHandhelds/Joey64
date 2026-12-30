package com.joeysretro.joey64.companion

import android.graphics.*

internal object FlowerHand {
    private fun wall(c:Canvas,image:Bitmap,src:Rect?,p:Paint) {
        val dst=RectF()
        for (row in 0..8) for (i in 0..9) {
            dst.set(i*128f,row*128f,i*128f+128,row*128f+128)
            c.drawBitmap(image,src,dst,p)
        }
    }

    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        wall(c,image,Rect(0,112,16,128),p)
        c.drawBitmap(image,Rect(0,0,240,112),RectF(20f,190f,1220f,890f),p)
    }

    fun hand(v:Map<String,Int>)=(0..7).map { v.getValue("c$it") }.filter { it!=0 }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        wall(c,art.getValue("brick"),null,p)
        val cards=hand(v)
        val columns=if (cards.size>4) (cards.size+1)/2 else cards.size
        val w=when (cards.size) {
            1,2 -> 480f
            3 -> 364f
            else -> 272f
        }
        val h=w*5/3
        cards.forEachIndexed { index,id ->
            val row=index/columns
            val n=minOf(columns,cards.size-row*columns)
            val x=(1240-w*n-24*(n-1))/2+index%columns*(w+24)
            val y=if (cards.size<=4) (1080-h)/2 else 540f+(row-1)*h+if (row==0) -16 else 16
            c.drawBitmap(art.getValue("card$id"),null,RectF(x,y,x+w,y+h),p)
        }
    }
}
