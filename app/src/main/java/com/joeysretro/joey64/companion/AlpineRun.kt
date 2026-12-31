package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.LinearGradient
import android.graphics.Shader

internal object AlpineRun {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        mountain(c,art,values,null)

    fun title(c: Canvas, mark: Bitmap) =
        mountain(c,emptyMap(),emptyMap(),mark)

    private val edges = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun pad(src: Bitmap) = synchronized(edges) {
        edges.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    private fun mountain(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x: Int, y: Int, w: Int, h: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x: Int, y: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        fun pic(b: Bitmap, x: Int, y: Int, scale: Float) {
            val im = pad(b)
            val w = im.width*scale/2
            val h = im.height*scale/2
            p.color = -1
            c.drawCenteredImage(im,null,x.toFloat(),y-h,2*w,2*h,p)
        }
        fun triangle(x: Int,y: Int,u: Int,v: Int,a: Int,b: Int,color: Long) {
            val path = Path()
            path.moveTo(x.toFloat(),y.toFloat())
            path.lineTo(u.toFloat(),v.toFloat())
            path.lineTo(a.toFloat(),b.toFloat())
            path.close()
            p.color=color.toInt()
            c.drawPath(path,p)
        }
        val snow = 0xfff3faff
        fun pine(x: Int,y: Int,h: Int) {
            val w=h/4
            box(x-h/32,y-h/2,h/16,h/2,1,0xff284169)
            for (j in 0..2) {
                val top=y-h+j*h/5
                val side=w*(3+j)/5
                triangle(x,top,x-side,top+h/2,x+side,top+h/2,0xff173c5a)
                triangle(x,top,x-side*3/4,top+h/3,x+side*3/4,top+h/3,0xffaacdea)
                triangle(x,top,x-side*3/4,top+h/3,x,top+h/4,snow)
            }
        }
        p.shader=LinearGradient(0f,0f,0f,770f,0xff577acc.toInt(),0xffe0f6ff.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader=null
        if (mark!=null) {
            dot(96,119,64,0xfffff5d4)
            for (i in -2..6) {
                val x=i*270+47
                val y=730+if(i%2==0) 65 else 0
                triangle(x,y,x-395,1060,x+395,1060,0xff779cc8)
                triangle(x,y,x-395,1060,x-64,903,snow)
                triangle(x,y,x-64,903,x+47,y+40,0xffcde4fa)
            }
            triangle(-340,824,-340,1100,1630,1100,0xffb9d8f2)
            triangle(1580,844,1580,1110,-450,1110,snow)
            for (i in -4..17) {
                val x=i*96
                pine(x,1062-(i*i%5)*14,100+kotlin.math.abs(x-620)/5)
            }
            pic(mark,620,373,980f/mark.width)
            return
        }
        box(-340,0,1920,1080,0,0xffcee3f6)
        fun track(x: Int,percent: Int,color: Long) {
            fun bend(i: Int) = x+(kotlin.math.sin(i*.09)*58).toInt()
            fun trail(offset: Int,end: Int,width: Float,tint: Long) {
                val path = Path()
                path.moveTo((x+offset).toFloat(),802f)
                for (i in 1..end) path.lineTo((bend(i)+offset).toFloat(),802f-5*i)
                p.style=Paint.Style.STROKE
                p.strokeJoin=Paint.Join.ROUND
                p.strokeCap=Paint.Cap.ROUND
                p.strokeWidth=width
                p.color=tint.toInt()
                c.drawPath(path,p)
                p.style=Paint.Style.FILL
            }
            trail(0,100,216f,0xff93b4d8)
            trail(0,100,198f,snow)
            for (offset in listOf(-28,28)) {
                trail(offset,100,14f,0xffccdfef)
                trail(offset,percent,14f,color)
            }
            val bx=bend(percent)
            val by=802-5*percent
            c.save()
            c.translate(bx.toFloat(),by.toFloat())
            c.rotate(-12f)
            box(-87,-25,174,54,27,0xff122944)
            box(-82,-20,164,40,20,color)
            for(i in listOf(-45,21)) {
                box(i,-19,24,38,6,0xff15283e)
                box(i+2,-9,20,8,3,snow)
            }
            c.restore()
        }
        for (x in listOf(78,620,1162)) {
            for (i in 0..4) pine(x+(i%2*2-1)*18,300+i*148,130+i*2)
        }
        for (i in listOf(-288,-180,-50)) for (j in 0..5) {
            pine(i,180+j*170,150)
            pine(1240-i,180+j*170,150)
        }
        track(325,values.getValue("first"),0xffe53b28)
        track(915,values.getValue("second"),0xff1764cc)
        fun plank(x: Int,y: Int,s: String,scale: Float) {
            pic(art.getValue("board"),x,y+7,scale)
            fun width(ch: Char)=if(ch==' ') 10 else art.getValue(ch.toString()).width
            val strip = PageStrip(c,p)
            var start=0f
            for (ch in s) {
                if (ch!=' ') {
                    val tile = pad(art.getValue(ch.toString()))
                    strip.tile(tile,start,y.toFloat()-tile.height,2f*tile.width,2f*tile.height)
                }
                start+=2*(width(ch)+3)
            }
            strip.draw(x.toFloat())
        }
        plank(325,82,"YOU ${values.getValue("first")} OF 100",3f)
        plank(915,82,"CPU ${values.getValue("second")} OF 100",3f)
        plank(620,990,"HEALTH ${values.getValue("health")} OF 75",3.5f)
    }
}
