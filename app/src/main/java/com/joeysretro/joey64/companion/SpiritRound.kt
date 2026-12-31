package com.joeysretro.joey64.companion

import android.graphics.*

internal object SpiritRound {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Texture rectangles use quarter pixels. The two bars drain in opposite directions.
    fun fraction(word:Int,first:Boolean):Float {
        val edge=(word ushr 12) and 4095
        return ((if (first) 576-edge else edge-712)/404f).coerceIn(0f,1f)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        for (i in 0 until 12) {
            val x=414f*(i/4)
            val y=330f*(i%4)
            val tile=art.getValue("land$i")
            c.drawBitmap(tile,null,RectF(x,y,x+415f,y+if (i%4==3) 90f else 331f),p)
        }
        c.drawColor(0x44041237)
        // Each of the three strips contains both fighter frames and the clock.
        fun frame(start:Int,width:Int,x:Float,y:Float,scale:Float) {
            for (i in 0..2) {
                val top=y+i*10*scale
                c.drawBitmap(art.getValue("rim$i"),Rect(start,0,start+width,10),
                    RectF(x,top,x+width*scale,top+10*scale),p)
            }
        }
        frame(124,32,460f,390f,10f)
        val clock=PageStrip(c,p)
        for (i in 0..1) {
            val ptr=v.getValue(if(i==0) "tens" else "ones")
            val digit=(ptr-0x801e6220.toInt())/144
            clock.tile(art.getValue("digit$digit"),i*120f,479f,112f,132f,Rect(0,0,10,12))
        }
        clock.draw(620f)
        val src=Rect(0,0,101,8)
        fun bar(label:String,key:String,y:Float,first:Boolean) {
            val x=62f
            frame(if(first) 0 else 156,124,x,y,9f)
            val name=if(first) 146f else 458f
            c.drawBitmap(art.getValue(label),null,RectF(name,y+5f,name+576f,y+86f),p)
            val left=if(first) 251f else 116f
            val dst=RectF(left,y+99f,left+909f,y+171f)
            c.drawBitmap(art.getValue("red"),src,dst,p)
            val w=909f*fraction(v.getValue(key),first)
            c.save()
            c.clipRect(if(first) dst.right-w else left,dst.top,if(first) dst.right else left+w,dst.bottom)
            c.drawBitmap(art.getValue("green"),src,dst,p)
            c.restore()
        }
        bar("one","left",70f,true)
        bar("two","right",740f,false)
    }
}
