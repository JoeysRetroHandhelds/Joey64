package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object PoolRoom {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val ink = Paint(0)
        ink.color = 0xff020809.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,ink)
        ink.isFilterBitmap = true
        // Each resident strip contains fifteen consecutive 64 by 32 textures.
        val scale = minOf(2.25f, (c.clipBounds.right-c.clipBounds.left)/640f)
        fun strips(range:IntProgression) {
            for (i in range) {
                val srcX = i/15*64
                val srcY = i%15*32
                val x = 620f+(i%10*64-320)*scale
                val y = 540f+(i/10*32-240)*scale
                c.drawBitmap(mark,Rect(srcX,srcY,srcX+64,srcY+32),
                    RectF(x,y,x+64*scale,y+32*scale),ink)
            }
        }
        strips(0..149)
        val top=540-240*scale
        if(top>0) {
            for(edge in listOf(top,1080-top)) {
                c.save()
                c.scale(1f,-1f,0f,edge)
                strips(if(edge==top) 0..9 else 140..149)
                c.restore()
            }
        } else {
            // Frame the full table with the dark wood and green baize
            // from the room. Keep the foreground balls inside the picture.
            for(x in listOf(-340f,1340f)) {
                ink.color=0xff134034.toInt()
                c.drawRect(x,0f,x+240f,1080f,ink)
                for(i in 0..8) {
                    val y=i*120f
                    c.drawBitmap(mark,Rect(576,32,640,64),RectF(x,y,x+240,y+120),ink)
                }
                for(offset in listOf(8f,220f)) {
                    ink.color=0xffb79455.toInt()
                    c.drawRect(x+offset,0f,x+offset+4,1080f,ink)
                }
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(1)
        ink.isFilterBitmap = true
        val l = c.clipBounds.left.toFloat()
        val r = c.clipBounds.right.toFloat()
        ink.color = 0xff130b08.toInt()
        c.drawRect(l,0f,r,1080f,ink)
        if (l < 26f) {
            c.drawBitmap(art.getValue("rail"),null,RectF(l,226f,r,854f),ink)
        }
        for (y in listOf(120f,960f)) {
            c.drawBitmap(art.getValue("rail"),null,RectF(l,y-92,r,y+92),ink)
            ink.color = 0xff25130e.toInt()
            c.drawRoundRect(38f,y-76,1202f,y+76,64f,64f,ink)
            ink.color = 0xff100e0e.toInt()
            c.drawRoundRect(43f,y-70,1197f,y+70,60f,60f,ink)
        }
    }
}
