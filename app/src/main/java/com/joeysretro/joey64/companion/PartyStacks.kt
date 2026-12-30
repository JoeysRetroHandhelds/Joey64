package com.joeysretro.joey64.companion

import android.graphics.*

internal object PartyStacks {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,0,320,240),RectF(0f,0f,1240f,1080f),p)
        fun layer(u:Int,y:Int,w:Int,h:Int,x:Float,top:Float,scale:Float) {
            c.drawBitmap(image,Rect(u,y,u+w,y+h),RectF(x,top,x+w*scale,top+h*scale),p)
        }
        layer(0,240,88,84,356f,134f,6f)
        layer(88,240,104,100,308f,86f,6f)
        layer(192,240,64,72,419f,166f,6f)
        layer(0,340,256,40,48f,412f,4.75f)
        layer(0,380,184,44,231f,681f,4.7f)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff110a22.toInt())
        fun image(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        fun number(key:String,digits:String,cx:Float,y:Float,w:Float,h:Float) {
            val tile=if (key=="time") 8 else 16
            for ((i,ch) in digits.withIndex()) {
                val x=cx+w*(i-digits.length*.5f)
                if (ch=='.') c.drawBitmap(art.getValue("point"),Rect(0,0,4,8),RectF(x,y,x+w,y+h),p)
                else {
                    val n=ch.digitToInt()
                    val margin=if (key=="time") 1 else 0
                    val sx=n%2*8
                    val sy=n/2*tile
                    c.drawBitmap(art.getValue(key),Rect(sx+margin,sy,sx+8-margin,sy+tile),RectF(x,y,x+w,y+h),p)
                }
            }
        }
        // The timer glyphs are submitted two ticks behind the simulation.
        val ticks=(v.getValue("seconds")*60+v.getValue("ticks")-2).coerceAtLeast(0)
        val clock=(ticks/60).toString()+"."+(ticks%60*100/60).toString().padStart(2,'0')
        number("time",clock,620f,37f,43f,74f)
        for (side in 0..1) {
            val key=if (side==0) "left" else "right"
            val x=86f+612f*side
            val score=v.getValue(key).toString()
            number(key,score,x+228f,13f,minOf(70f,324f/score.length),124f)
            c.save()
            if (side==1) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            image("rail",10f,146f,76f,912f)
            image("post",542f,146f,76f,912f)
            c.restore()
            image("well",x,146f,456f,912f)
            // Each board stores twelve settled rows, from the bottom upwards.
            for (i in 0 until 72) {
                val piece=v.getValue((side*72+i).toString())
                if (piece!=0 && "p$piece" in art) {
                    image("p$piece",x+76*(i%6),982f-76*(i/6),76f,76f)
                }
            }
        }
    }
}
