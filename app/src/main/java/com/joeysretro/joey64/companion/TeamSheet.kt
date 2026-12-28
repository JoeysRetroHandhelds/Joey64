package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONObject

/** Place the party in selection order along the curve of the match screen. */
internal object TeamSheet {
    fun draw(
        c:Canvas, art:Map<String,Bitmap>, values:Map<String,Int>, spec:JSONObject,
        image:(String,Float,Float,Float)->Unit, text:(String,Float,Float,Float,Int)->Unit
    ) {
        val brush=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val ball=art.getValue("ball")
        val count=values.getValue("size")
        val compact=count>3
        // Keep the equator behind the leading portrait's shadow, above its text.
        val scale=maxOf(c.clipBounds.width().toFloat()/ball.width,if (compact) 1080f/ball.height else 5.3f)
        val w=ball.width*scale/2
        val top=if (compact) (1080-ball.height*scale)/2 else 437f-116*scale
        c.drawBitmap(ball,null,RectF(620-w,top,620+w,top+ball.height*scale),brush)
        c.drawColor(0x54000019)
        val captions=spec.getJSONArray("captions")
        fun label(table:Int,id:Int)=captions.getJSONObject(table).getJSONObject("decoded")
            .getString(id.toString()).replace('\u00be','F').replace('\u00a9','M')
        val columns=if (count==4) 2 else 3
        for (i in 0 until count) {
            val row=i/columns
            val n=minOf(columns,count-row*columns)
            val x=620f+(i%columns-(n-1)*.5f)*400f
            val outer=n==3 && i%columns!=1
            val y=if (compact) 105f+row*530f else if (outer) 380f else 297f
            val hp=values.getValue("hp$i")
            val cap=values.getValue("cap$i")
            val ratio=hp.toFloat()/cap
            val height=if (compact) 167f else 305f
            val base=y+height/2
            brush.color=0x72000000
            c.drawOval(x-height*.45f,base-26,x+height*.45f,base+6,brush)
            image("face"+values.getValue("index$i"),x,y,height)
            val line=base+if (compact) 32f else 46f
            text(label(0,values.getValue("species$i")),x,line,if (compact) 42f else 54f,-1)
            val bar=line+if (compact) 37f else 52f
            brush.color=0xff081235.toInt()
            c.drawRoundRect(x-155,bar-13,x+155,bar+13,12f,12f,brush)
            brush.color=when {
                ratio>.5f -> 0xff65ff89.toInt()
                ratio>.2f -> 0xffffd335.toInt()
                else -> 0xffff5340.toInt()
            }
            c.drawRoundRect(x-150,bar-8,x-150+300*ratio,bar+8,8f,8f,brush)
            val stats="L"+values.getValue("level$i")+"  $hp/$cap"
            text(stats,x,bar+if (compact) 34f else 45f,if (compact) 32f else 41f,-1)
            for (j in 0..3) {
                val move=values.getValue("move$i$j")
                if (move==0) continue
                val at=bar+if (compact) 87f+j*42f else 131f+j*63f
                text(label(1,move),x,at,if (compact) 36f else 46f,-1)
            }
        }
    }
}
