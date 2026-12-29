package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object SilkCourt {
    private class Court(val c:Canvas) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,ink:Long) {
            p.color=ink.toInt()
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun disk(x:Int,y:Int,r:Int,ink:Long) {
            p.color=ink.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        init {
            c.drawColor(0xff100c15.toInt())
            val edge=c.clipBounds
            for(x in -1900..2800 step 144) {
                box(x,0,8,1080,0xff24182a)
                for(y in 0..1080 step 144) {
                    box(x+8,y,136,7,0xff24182a)
                    box(x+22,y+19,108,108,0xff19101c)
                }
            }
            for(x in listOf(13,1145)) {
                box(x,0,82,1080,0xff300f18)
                box(x+9,0,54,1080,0xff5c1820)
                box(x+17,0,10,1080,0xff80292a)
                for(y in listOf(120,901)) box(x-5,y,92,33,0xffb0743c)
            }
            box(edge.left,50,edge.width(),47,0xff5f201c)
            box(edge.left,50,edge.width(),8,0xffc99554)
            box(edge.left,90,edge.width(),7,0xff371519)
        }
        fun banner(x:Int,n:Int) {
            p.color=0xff7e1824.toInt()
            c.drawPath(Path().apply {
                moveTo(x-110f,80f)
                rLineTo(220f,0f)
                lineTo(x+110f,965f)
                lineTo(x.toFloat(),1031f)
                lineTo(x-110f,965f)
                close()
            },p)
            for(u in listOf(x-101,x+95)) box(u,80,6,884,0xffc99353)
            box(x-67,279,134,638,0xffd9a956)
            box(x-61,285,122,626,0xff25161e)
            val h=610*n/166
            box(x-52,903-h,104,h,0xff304ae6)
            box(x-52,903-h,19,h,0xff627ffb)
            for(i in 1..3) box(x-52,902-i*610/4,104,3,0xff17132a)
        }
    }
    fun title(c:Canvas,mark:Bitmap) = with(Court(c)) {
        disk(620,568,504,0xff281a21)
        disk(620,568,493,0xffb67d42)
        disk(620,568,485,0xffead4a7)
        val half=401f*mark.width/mark.height
        c.drawBitmap(mark,null,RectF(620f-half,167f,620f+half,969f),p)
    }

    fun draw(c:Canvas,values:Map<String,Int>) = with(Court(c)) {
        banner(223,values.getValue("left"))
        banner(1017,values.getValue("right"))
        for(x in listOf(527,713)) box(x,91,12,261,0xffac713b)
        for(x in listOf(310,930)) {
            box(x-272,126,544,114,0xffbe884a)
            box(x-265,133,530,100,0xff361823)
        }
        disk(620,556,252,0xff321917)
        disk(620,556,246,0xffd89b50)
        disk(620,556,234,0xff754424)
        disk(620,556,219,0xffc18235)
        disk(620,556,201,0xffefba64)
        disk(620,556,187,0xff6f391c)
        disk(620,556,177,0xff291b1c)
    }
}
