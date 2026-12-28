package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object CommandPost {

    private fun grid(c: Canvas,p: Paint) {
        val l=c.clipBounds.left.toFloat()
        val r=c.clipBounds.right.toFloat()
        p.color=0xff000000.toInt()
        c.drawRect(l,0f,r,1080f,p)
        p.color=0xff003700.toInt()
        for(i in -10..10) {
            val x=620f+i*144
            c.drawRect(x,0f,x+2,1080f,p)
        }
        for(y in 36..1044 step 144) c.drawRect(l,y.toFloat(),r,y+2f,p)
        p.color=0xff008500.toInt()
        for(y in listOf(18f,1060f)) c.drawRect(l,y,r,y+2,p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        grid(c,p)
        p.color=0xff008500.toInt()
        c.drawRect(13f,151f,1227f,523f,p)
        p.color=0xff000000.toInt()
        c.drawRect(17f,155f,1223f,519f,p)
        c.drawBitmap(mark,null,RectF(28f,163f,1212f,511f),p)
        c.drawBitmap(art.getValue("gdi"),null,RectF(410f,623f,830f,960f),p)
    }

    fun draw(c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>) {
        val p = Paint(1)
        p.isFilterBitmap=true
        fun plate(x:Float,y:Float,w:Float,h:Float) {
            fun box(d:Int,rgb:Long) {
                p.color=rgb.toInt()
                c.drawRect(x+d,y+d,x+w-d,y+h-d,p)
            }
            box(0,0xff706852)
            box(6,0xff272921)
            box(14,0xff080a06)
        }
        grid(c,p)
        plate(35f,39f,1170f,306f)
        c.drawBitmap(art.getValue("gdi"),null,RectF(63f,64f,382f,320f),p)
        for (i in 0..1) {
            val x=35f+598*i
            val key=if (i==0) "plant" else "barracks"
            plate(x,374f,572f,438f)
            if (values.getValue(key)==1)
                c.drawBitmap(art.getValue(key+"1"),null,RectF(x+30,393f,x+542,793f),p)
        }
        val kind=values.getValue("kind")
        if (kind==0) return
        plate(35f,841f,1170f,209f)
        c.drawBitmap(art.getValue("build$kind"),null,RectF(64f,865f,269f,1026f),p)
        p.color=0xff323d2d.toInt()
        c.drawRect(306f,902f,1164f,988f,p)
        p.color=0xffffba40.toInt()
        c.drawRect(306f,902f,306f+858f*values.getValue("progress")/108,988f,p)
    }
}

