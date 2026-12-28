package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object Anthill {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        p.isFilterBitmap = true
        val l = c.clipBounds.left.toFloat()
        val r = c.clipBounds.right.toFloat()
        val s=minOf(4.5f,(r-l)/320f)
        val left=620-160*s
        val right=620+160*s
        val box=RectF(left,540-120*s,right,540+120*s)
        c.drawBitmap(mark,null,box,p)
        for(edge in listOf(box.top,box.bottom)) {
            c.save()
            c.scale(1f,-1.5f,0f,edge)
            c.drawBitmap(mark,null,box,p)
            c.restore()
        }
        // The tip of the leaf is 22 pixels from the right edge.
        for(side in listOf(-1,1)) {
            val edge=if(side<0) left else right
            for(i in 0..2) {
                val width=20*s
                val x=if(side<0) edge-width*(i+1) else edge+width*i
                val sky=if(side<0) android.graphics.Rect(0,0,20,240)
                    else android.graphics.Rect(300,0,320,240)
                c.save()
                if(i%2==0) c.scale(-1f,1f,x+width/2,0f)
                c.drawBitmap(mark,sky,RectF(x,box.top,x+width,box.bottom),p)
                c.restore()
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(1)
        val l = c.clipBounds.left.toFloat()
        val r = c.clipBounds.right.toFloat()
        p.color = 0xff97d9ee.toInt()
        c.drawRect(l,0f,r,1080f,p)
        fun dot(x: Float, y: Float, radius: Float, rgb: Long) {
            p.color = rgb.toInt()
            c.drawCircle(x,y,radius,p)
        }
        for (i in -4..4) {
            val x = 620f+i*250
            dot(x,505f+(i and 1)*112,384f,0xff82af36)
            dot(x+100,710f-(i and 1)*94,390f,0xff427620)
        }
        for (i in -5..5) dot(620f+210*i,1050f+(i and 1)*60,430f,0xff1c481e)
        for (i in 0..1) {
            val x = 335f+570*i
            dot(x,433f,276f,0xff102813)
            dot(x,416f,276f,0xffd2eb70)
            dot(x,416f,264f,0xff163517)
            val tile = if (i==0) art.getValue("face") else
                art.getValue("@padded/leaf"+values.getValue("health"))
            p.isFilterBitmap = true
            c.drawBitmap(tile,null,RectF(x-197,219f,x+197,613f),p)
            dot(x,813f,154f,0xff102813)
            dot(x,804f,154f,0xffd2eb70)
            dot(x,804f,143f,0xff0a1d0d)
        }
    }
}
