package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object StarFlight {
    fun title(c: Canvas, mark: Bitmap) {
        val half = maxOf(720f,620f-c.clipBounds.left)
        c.drawBitmap(mark,null,RectF(620-half,0f,620+half,half*1.5f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val pixel = Paint()
        fun plate(x:Int,y:Int,w:Int,h:Int,d:Int,tint:Long) {
            val path=Path()
            fun point(dx:Int,dy:Int)=path.lineTo((x+dx).toFloat(),(y+dy).toFloat())
            path.moveTo((x-w+d).toFloat(),(y-h).toFloat())
            point(w-d,-h)
            point(w,-h+d)
            point(w,h-d)
            point(w-d,h)
            point(d-w,h)
            point(-w,h-d)
            point(-w,d-h)
            path.close()
            p.color=tint.toInt()
            c.drawPath(path,p)
        }
        fun pic(key:String,x:Int,y:Int,s:Int) {
            val b=art.getValue(key)
            val w=b.width*s/2f
            val h=b.height*s/2f
            c.drawBitmap(b,null,RectF(x-w,y-h,x+w,y+h),pixel)
        }
        val ink=0xff04081b
        val steel=0xff465c86
        val blue=0xff111e58
        val light=0xffb3e6ff
        c.drawColor(ink.toInt())
        // Coupled launch rails continue past the sides on wide displays.
        for(sign in intArrayOf(-1,1)) {
            for(i in 0..7) {
                val x=620+sign*(74+138*i)
                plate(x,534,65,625,46,blue)
                plate(x,532,56,614,46,0xff081038)
                for(y in -96..1190 step 154) {
                    plate(x,y,44,57,18,0xff1a3180)
                    plate(x,y,43,50,16,0xff090e2c)
                    for(j in -2..2) plate(x,y+j*15,32,4,3,blue)
                }
            }
        }
        fun housing(x:Int,y:Int,w:Int,h:Int) {
            plate(x,y+13,w+9,h+9,75,ink)
            plate(x,y,w,h,72,steel)
            plate(x,y-6,w-3,h-9,69,light)
            plate(x,y,w-6,h-8,67,0xff233260)
            plate(x,y,w-15,h-17,61,0xff5e78aa)
            plate(x,y,w-21,h-23,57,ink)
        }
        housing(620,277,589,213)
        for(sign in intArrayOf(-1,1)) {
            for(i in 0..5) plate(620+sign*(163+i*46),181,18,7,4,if(i<3) light else steel)
            val x=620+sign*285
            housing(x,785,265,227)
            val ship=sign<0
            val color=if(ship) 0xff4ec3ff else 0xff8fd740
            for(i in -3..3) plate(x+i*40,619,16,6,3,color)
            val icon=if(ship) "jet"+values.getValue("craft") else "special"
            val number=values.getValue(if(ship) "stock" else "ex").toString()
            pic(icon,x-14-art.getValue(number).width*7,789,13)
            pic(number,x+14+art.getValue(icon).width*13/2,789,14)
            plate(x,952,135,5,4,steel)
        }
        pic("S",578,181,6)
        pic("C",662,181,6)
        val score=values.getValue("score").toString()
        val s=if(score.length<=7) 10 else 8
        val widths=score.map { art.getValue(it.toString()).width }
        var left=620-(widths.sum()+2*(score.length-1))*s/2
        score.forEachIndexed { i,ch ->
            pic(ch.toString(),left+widths[i]*s/2,346,s)
            left+=(widths[i]+2)*s
        }
    }
}
