package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object WreckDash {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        p.isFilterBitmap = true
        val l = c.clipBounds.left.toFloat()
        val r = c.clipBounds.right.toFloat()
        val detail=android.graphics.Rect(10,91,106,163)
        c.drawBitmap(mark,detail,RectF(-340f,-180f,1580f,1260f),p)
        p.color=0xa01f0301.toInt()
        c.drawRect(l,0f,r,1080f,p)
        p.color=0xffffffff.toInt()
        val s = minOf(4.5f,(c.clipBounds.right-c.clipBounds.left)/320f)
        c.drawBitmap(mark,null,RectF(620-160*s,540-120*s,620+160*s,540+120*s),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(1)
        p.color = 0xff1e0b0a.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        fun panel(x: Float, y: Float, w: Float, h: Float) {
            fun frame(d:Float, color:Long) {
                p.color = color.toInt()
                c.drawRoundRect(x+d,y+d,x+w-d,y+h-d,28f-d,28f-d,p)
            }
            frame(0f,0xff67181b)
            frame(5f,0xffbd3f21)
            frame(9f,0xff481316)
            frame(18f,0xff000000)
            for (cx in listOf(x+37,x+w-37)) for (cy in listOf(y+37,y+h-37)) {
                p.color = 0xff806457.toInt()
                c.drawCircle(cx,cy,10f,p)
                p.color = 0xff302321.toInt()
                c.drawRect(cx-7,cy-2,cx+7,cy+2,p)
            }
        }
        panel(24f,28f,1192f,380f)
        panel(24f,424f,1192f,198f)
        panel(24f,638f,690f,414f)
        panel(730f,638f,486f,414f)
    }
}
