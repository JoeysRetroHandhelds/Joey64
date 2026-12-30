package com.joeysretro.joey64.companion

import android.graphics.*

internal object HallClock {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun time(hour:Int,minute:Int)=hour.toString()+minute.toString().padStart(2,'0')

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun piece(name:String,src:Rect,x:Int,y:Int,w:Int,h:Int) {
            c.drawBitmap(art.getValue(name),src,RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        piece("menu",Rect(0,0,96,10),0,0,1240,140)
        piece("menu",Rect(0,10,96,14),0,140,1240,800)
        piece("menu",Rect(0,62,96,72),0,940,1240,140)
        fun strip(start:Int,end:Int,y:Int,scale:Int,digits:String,positions:List<Int>) {
            val x=(1240-(end-start)*scale)/2
            piece("display",Rect(start,0,end,22),x,y,(end-start)*scale,22*scale)
            digits.forEachIndexed { i,d ->
                piece("digit$d",Rect(0,0,7,12),x+(positions[i]-start)*scale,y+5*scale,7*scale,12*scale)
            }
            if (start==0) piece("weekday",Rect(0,0,14,14),x+76*scale,y+5*scale,14*scale,14*scale)
        }
        strip(0,114,112,9,""+v.getValue("month")+v.getValue("day"),listOf(15,52))
        strip(115,172,364,15,time(v.getValue("hour"),v.getValue("minute")),listOf(119,130,150,161))
        strip(183,275,768,10,v.getValue("cash").toString(),List(6){197+11*it})
    }
}
