package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

import kotlin.math.cos
import kotlin.math.sin

internal object BreachMap {
    private fun tunnel(c: Canvas, p: Paint) {
        p.color = 0xff03070e.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        for (i in 0 until 52) {
            val angle = i*2*Math.PI/52
            val path = android.graphics.Path()
            fun point(r: Float, side: Float, start: Boolean = false) {
                val a = angle+.06*sin(r/90+i*.71)+side
                val x = 620f+r*cos(a).toFloat()
                val y = 540f+r*sin(a).toFloat()
                if (start) path.moveTo(x,y) else path.lineTo(x,y)
            }
            point(190f,0f,true)
            for (j in 5..32) point(j*40f,.035f)
            for (j in 32 downTo 5) point(j*40f,-.028f)
            p.color = if (i%3==0) 0xff0b253d.toInt() else 0xff081a2c.toInt()
            c.drawPath(path,p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        tunnel(c,p)
        val w = minOf(784f,570f-c.clipBounds.left*.64f)
        val h = w*mark.height/mark.width
        p.alpha = 255
        val start = PageInk.start(mark,620f,2*w)
        c.drawBitmap(mark,null,RectF(start,540f-h,start+2*w,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        tunnel(c,p)
        fun box(l: Float,t: Float,r: Float,b: Float,color: Long) {
            p.color = color.toInt()
            c.drawRect(l,t,r,b,p)
        }
        box(52f,45f,577f,1035f,0xff648da6)
        box(60f,53f,569f,1027f,0xff09182d)
        val plan = art.getValue("plan")
        p.isFilterBitmap = false
        val cell = 13f
        for (j in 0 until plan.height) for (i in 0 until plan.width) {
            val x = 315f+(i-plan.width/2f)*cell
            val y = 540f+(j-plan.height/2f)*cell
            val filled = plan.getPixel(i,j) ushr 24 > 0
            if (filled) box(x,y,x+cell,y+cell,0xff67e6ea)
            else box(x,y,x+cell-1,y+cell-1,0xff0f2642)
        }
        for (x in floatArrayOf(83f,546f)) for (y in floatArrayOf(76f,1004f)) {
            p.color = 0xff74b7cf.toInt()
            c.drawCircle(x,y,10f,p)
        }
        fun label(s: String,cx: Float,cy: Float,scale: Float) {
            val glyphs = s.map { art.getValue(it.toString()) }
            val strip = PageStrip(c,p)
            var x = 0f
            for (a in glyphs) {
                val w = a.width*scale
                strip.tile(a,x,cy-3.5f*scale,w,7f*scale)
                x += w+scale
            }
            strip.draw(cx)
        }
        box(628f,65f,1192f,229f,0xff102c45)
        box(628f,229f,1192f,236f,0xff65d1d9)
        for ((i,key) in listOf("tokens","hp","arrows").withIndex()) {
            val y = 390f+i*250
            box(628f,y-106,1192f,y+106,0xff060d18)
            box(628f,y-106,641f,y+106,0xffb66a33)
            box(1179f,y-106,1192f,y+106,0xffb66a33)
            if (i==0) {
                val gem = art.getValue("gem")
                val start = PageInk.start(gem,764f,160f)
                c.drawBitmap(gem,null,RectF(start,y-80,start+160f,y+80),p)
            } else label(if (i==1) "HP" else "BOW",764f,y,13f)
            label(values.getValue(key).toString(),1026f,y,18f)
        }
    }
}
