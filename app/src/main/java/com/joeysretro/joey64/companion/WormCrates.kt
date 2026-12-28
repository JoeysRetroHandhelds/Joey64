package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object WormCrates {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(0).apply { isFilterBitmap = true }
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        if (left < -100f) c.drawBitmap(mark,Rect(0,0,1,240),RectF(left,0f,-100f,1080f),p)
        if (right > 1340f) c.drawBitmap(mark,Rect(319,0,320,240),RectF(1340f,0f,right,1080f),p)
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(0)
        fun box(x: Float, y: Float, w: Float, h: Float, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,0f,0f,p)
        }
        box(c.clipBounds.left.toFloat(),0f,(c.clipBounds.right-c.clipBounds.left).toFloat(),1080f,0xff370000)
        for (team in 0..1) {
            val x = 18f+620*team
            val tint = if (team==0) 0xffed4432 else 0xff527aef
            box(x,32f,584f,1016f,0xff000000)
            for (y in listOf(43f,1030f)) {
                for (i in 0..22) box(x+10+i*25,y,14f,7f,0xffefa625)
            }
            box(x+44,296f,496f,48f,0xff292328)
            val amount = values.getValue("bar$team")
            if (amount>0) box(x+44,296f,496f*amount/400,48f,tint)
            for (i in 1..4) {
                val y = 315f+153*i
                box(x+24,y-73,536f,4f,0xff392e29)
                box(x+25,y-29,10f,58f,tint)
            }
        }
    }
}

