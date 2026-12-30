package com.joeysretro.joey64.companion

import android.graphics.*

internal object SolidFlight {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,76,32,108),RectF(-40f,-36f,1280f,1850f),p)
        c.drawColor(0x77001012)
        c.drawCenteredImage(image,Rect(0,0,240,76),620f,226f,1200f,380f,p)
        // View the D and 3 faces from the same side as the title screen.
        for (i in 0 until 32) {
            val x=810f+6*i
            val y=580f+2*i
            c.drawBitmap(image,Rect(64+i,76,65+i,108),RectF(x,y,x+6f,y+192f),p)
            val z=1002f+4*i
            val top=644f-2*i
            c.drawBitmap(image,Rect(32+i,76,33+i,108),RectF(z,top,z+4f,top+192f),p)
            val half=if(i<16) i else 32-i
            val center=938f+2*i
            c.drawBitmap(image,Rect(96,76+i,128,77+i),RectF(center-10*half,516f+4*i,center+10*half,520f+4*i),p)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in 0..3) for (j in 0..6) {
            val x=i*310f
            val y=j*155f
            c.drawBitmap(art.getValue(if (i==j%4) "21" else "17"),null,RectF(x,y,x+311f,y+156f),p)
        }
        for (i in 0..3) {
            val x=if(i%2==0) -188f else 1018f
            val y=if(i<2) -21f else 912f
            c.drawBitmap(art.getValue(if(i<2) "12" else "13"),null,RectF(x,y,x+410f,y+205f),p)
        }
        c.drawColor(0x660c0714)
        val mark=PageStrip(c,p)
        for (i in 0..3) {
            val x=(i%2)*340f
            val y=15f+(i/2)*170f
            mark.tile(art.getValue((45+i%2-2*(i/2)).toString()),x,y,340f,170f)
        }
        mark.draw(620f)
        val ships=v.getValue("ships")
        repeat(ships) { i ->
            val x=620f+(i-(ships-1)*0.5f)*396f
            c.drawCenteredImage(art.getValue("ships"),Rect(0,0,16,16),x,357f,290f,290f,p)
        }
        val score=v.getValue("score").toString()
        val w=minOf(280f,1184f/score.length)
        val y=if (ships==0) 635f else 846f
        val row=PageStrip(c,p)
        score.forEachIndexed { i,ch ->
            val sx=ch.digitToInt()*12
            row.tile(art.getValue("digits"),i*w,y-w/2,w,w,Rect(sx,0,sx+12,12))
        }
        row.draw(620f)
    }
}
