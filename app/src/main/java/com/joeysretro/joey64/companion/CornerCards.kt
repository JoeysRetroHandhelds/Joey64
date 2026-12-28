package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object CornerCards {
    private class Arena(val c:Canvas,title:Boolean=false) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,color:Long) {
            p.color=color.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        init {
            c.drawColor(0xff100f1e.toInt())
            for (x in listOf(86,1154)) {
                p.color=0xff222545.toInt()
                c.drawPath(Path().apply {
                    moveTo(x-100f,0f)
                    lineTo(x+100f,0f)
                    lineTo(1170f,1080f)
                    lineTo(70f,1080f)
                    close()
                },p)
            }
            val edge=c.clipBounds
            for(y in if(title) listOf(866,946,1026) else listOf(405,620,835)) {
                box(edge.left,y,edge.width(),30,0xff450d19)
                box(edge.left,y,edge.width(),19,0xffac242b)
                box(edge.left,y,edge.width(),5,0xffff8466)
            }
            for(x in -1410..2650 step 140) {
                box(x,0,120,53,0xff594028)
                for(i in 0..2) {
                    p.color=0xffffe398.toInt()
                    c.drawCircle(x+24f+36*i,26f,13f,p)
                }
            }
        }
    }

    fun title(c:Canvas,mark:Bitmap) = with(Arena(c,true)) {
        val half=505f*mark.height/mark.width
        p.alpha=255
        c.drawBitmap(mark,null,RectF(115f,463f-half,1125f,463f+half),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) = with(Arena(c)) {
        for(x in listOf(148,1070)) {
            box(x,53,22,572,0xff565268)
            box(x+4,53,5,572,0xffc3b391)
        }
        val star=art.getValue("star")
        val padded=art.getValue("@padded/star")
        for(side in 0..1) {
            val y=106+476*side
            box(60,y+10,1120,399,0xff07060e)
            box(60,y,1120,399,0xff916538)
            box(60,y,1120,6,0xffffdfa1)
            box(69,y+9,1102,381,0xff100e19)
            box(84,y+24,767,194,if(side==0) 0xff81212b else 0xff204387)
            box(865,y+24,291,194,0xff211e2a)
            box(84,y+226,1072,3,0xff916538)
            val score=values.getValue("score$side")
            for(i in 0..6) {
                val x=164f+i*152f
                val cy=y+306f
                val s=10f
                val w=(star.width+2)*s/2
                val h=(star.height+2)*s/2
                p.alpha=if(i<score) 255 else 54
                c.drawBitmap(padded,null,RectF(x-w,cy-h,x+w,cy+h),p)
            }
        }
    }
}
