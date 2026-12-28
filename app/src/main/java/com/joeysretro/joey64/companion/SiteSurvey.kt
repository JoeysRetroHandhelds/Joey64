package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/** A worksite survey. Only the first mission's coordinate table has been checked. */
internal object SiteSurvey {
    private class Plate(val c:Canvas, title:Boolean=false) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,col:Long) {
            p.color=col.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun dot(x:Float,y:Float,r:Float,col:Long) {
            p.color=col.toInt()
            c.drawCircle(x,y,r,p)
        }
        init {
            c.drawColor(0xff303946.toInt())
            val limits=c.clipBounds
            for(x in -1400..2600 step 200) {
                box(x,0,4,1080,0xff141b25)
                box(x+4,0,2,1080,0xff596571)
                if (!title && x in 1..1199) continue
                for(y in 90..990 step 150) {
                    dot(x+22f,y+2f,8f,0xff101822)
                    dot(x+22f,y.toFloat(),6f,0xff83919b)
                }
            }
            for(y in listOf(0,1032)) {
                box(limits.left,y,limits.width(),48,0xff10141a)
                p.color=0xffffbd25.toInt()
                for(x in -1500..2700 step 96) {
                    c.drawPath(Path().apply {
                        moveTo(x.toFloat(),y+5f)
                        rLineTo(46f,0f)
                        rLineTo(-38f,38f)
                        rLineTo(-46f,0f)
                        close()
                    },p)
                }
            }
        }
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) = with(Plate(c,true)) {
        c.drawBitmap(art.getValue("drum"),null,RectF(222f,118f,1018f,914f),p)
        val half=570f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(50f,583f-half,1190f,583f+half),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Plate(c)) {
        fun panel(x:Int,y:Int,w:Int,h:Int) {
            box(x-7,y-7,w+14,h+14,0xff667788)
            box(x-5,y-5,w+12,h+12,0xff0b1118)
            box(x,y,w,h,0xff10232d)
        }
        panel(65,90,490,900)
        for(x in 70..550 step 40) box(x,90,1,900,0xff234450)
        for(y in 100..980 step 40) box(65,y,490,1,0xff234450)
        panel(625,90,550,322)
        panel(625,438,550,275)
        panel(625,739,550,251)
        val amber=0xffffdc54
        val blue=0xff51ecff
        val red=0xffff6059
        // Player and carrier use 5 fractional bits. Fit both and the full site.
        fun coord(k:String)=values.getValue(k)/32f
        val left=minOf(1500f,coord("px"),coord("cx"))
        val right=maxOf(2800f,coord("px"),coord("cx"))
        val top=minOf(2000f,coord("pz"),coord("cz"))
        val bottom=maxOf(4900f,coord("pz"),coord("cz"))
        val scale=minOf(426f/(right-left),836f/(bottom-top))
        fun xx(x:Float)=310f+(x-(left+right)/2)*scale
        fun yy(z:Float)=540f+(z-(top+bottom)/2)*scale
        fun ring(x:Float,y:Float,r:Float,color:Long) {
            p.style=Paint.Style.STROKE
            p.strokeWidth=5f
            dot(x,y,r,color)
            p.style=Paint.Style.FILL
        }
        ring(xx(coord("cx")),yy(coord("cz")),23f,red)
        ring(xx(coord("px")),yy(coord("pz")),14f,blue)
        // The closest pair is just over 51 units apart. Paint sites last so
        // even a vehicle directly over one cannot obscure its state.
        for(i in 0 until values.getValue("count")) {
            val x=xx(values.getValue("x$i").toFloat())
            val y=yy(values.getValue("z$i").toFloat())
            dot(x,y,23*scale,0xff030d16)
            dot(x,y,18*scale,if(values.getValue("lit$i")==0) amber else 0xff82929b)
        }
        ring(747f,816f,14f,blue)
        ring(747f,919f,23f,red)
        box(682,378,436,12,0xff334f59)
        box(682,378,436*values.getValue("remaining")/values.getValue("count"),12,amber)
        box(682,675,436,12,0xff334f59)
        box(682,675,436*values.getValue("people")/values.getValue("target"),12,blue)
    }
}
