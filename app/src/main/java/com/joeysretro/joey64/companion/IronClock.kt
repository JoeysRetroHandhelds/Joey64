package com.joeysretro.joey64.companion

import android.graphics.*

internal object IronClock {
    fun title(c:Canvas,image:Bitmap) = WidePlate.draw(c,image)

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val w=maxOf(c.clipBounds.width().toFloat(),1080f*239/158)
        val h=w*158/239
        c.drawBitmap(art.getValue("factory"),null,RectF(620-w/2,540-h/2,620+w/2,540+h/2),p)
        val steel=0xff66544a.toInt()
        val edge=0xffad8d66.toInt()
        fun box(x:Float,y:Float,width:Float,height:Float,color:Int) {
            p.color=color
            c.drawRect(x,y,x+width,y+height,p)
        }
        fun plate(y:Float,width:Float,height:Float) {
            val x=620-width/2
            box(x-12,y-12,width+24,height+24,Color.BLACK)
            box(x-6,y-6,width+12,height+12,edge)
            box(x,y,width,height,steel)
            box(x+18,y+14,width-36,height-28,Color.BLACK)
            for (dx in listOf(x+9,x+width-9)) for (dy in listOf(y+10,y+height-10)) {
                p.color=Color.BLACK
                c.drawCircle(dx,dy,7f,p)
                p.color=edge
                c.drawCircle(dx,dy-1,4f,p)
            }
        }
        plate(28f,430f,212f)
        repeat(2) { i ->
            val y=351f+401*i
            plate(y-68,990f,136f)
            fun bar(top:Float,height:Float,field:String,color:Int) {
                val width=1040f*values.getValue("fighter"+i+field)/25600
                box(90f,top-10,1060f,height+20,steel)
                box(94f,top-6,1052f,height+12,Color.BLACK)
                box(100f,top,width,height,color)
                box(100f,top,width,6f,0x59ffffff)
            }
            bar(y+96,77f,"HP",0xff55dc35.toInt())
            bar(y+202,42f,"Shield",0xff65cfe5.toInt())
        }
    }
}
