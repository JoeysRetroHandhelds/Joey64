package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

internal object AttitudeClock {
    /** Restore the odd TMEM rows and remove the overlap with the adjacent menu strips. */
    fun compose(mark:Bitmap):Bitmap {
        require(mark.width==280 && mark.height==196)
        val src = IntArray(280*196)
        mark.getPixels(src,0,280,0,0,280,196)
        val pixels = IntArray(260*196) { i ->
            val y = i/260
            val x = 15+i%260
            src[y*280 + (x xor ((y and 1)*4))]
        }
        return Bitmap.createBitmap(pixels,260,196,Bitmap.Config.ARGB_8888)
    }

    private fun arena(c:Canvas,title:Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun band(x:Int,y:Int,r:Int,b:Int,radius:Int,top:Long,base:Long=top) {
            p.shader = LinearGradient(0f,y.toFloat(),0f,b.toFloat(),top.toInt(),base.toInt(),Shader.TileMode.CLAMP)
            c.drawRoundRect(x.toFloat(),y.toFloat(),r.toFloat(),b.toFloat(),radius.toFloat(),radius.toFloat(),p)
        }
        c.drawColor(0xff080708.toInt())
        for (i in 0..15) band(-360,i*70,1600,i*70+66,0,0xff39363a,0xff191619)
        for (y in listOf(113,263,413,648,798,948)) {
            band(-360,y,1600,y+26,0,0xff3b0408,0xff0a0608)
            band(-360,y+2,1600,y+19,0,0xffff3941,0xff820610)
        }
        val top = if (title) 46 else 98
        band(35,top,1205,1080-top,28,0xff090708)
        band(43,top+8,1197,1072-top,20,0xffa9a6a7,0xff454147)
        band(52,top+17,1188,1063-top,13,0xff302e32,0xff716f70)
        band(77,top+42,1163,1038-top,4,0xff101010)
        for (x in listOf(67,1173)) for (y in listOf(top+32,1048-top)) {
            band(x-11,y-11,x+11,y+11,11,0xfffbf5ee,0xff222023)
            band(x-7,y-2,x+7,y+2,2,0xff3e383b)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        arena(c,true)
        c.drawBitmap(mark,null,RectF(82f,134f,1158f,946f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        arena(c,false)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("stamp"),null,RectF(396f,166f,844f,502f),p)
        val time = values.getValue("timerLeft")
        val text = (time/60).toString()+":"+(time%60).toString().padStart(2,'0')
        val width = if (text.length==5) 936f else 720f
        var x = 620f-width/2
        for (digit in text) {
            val colon = digit==':'
            val w = if (colon) 72f else 168f
            val h = if (colon) 91f else 143f
            val image = art.getValue("@padded/"+(if (colon) "colon" else digit.toString()))
            c.drawBitmap(image,null,RectF(x-15f,671f-h,x+w+15f,723f+h),p)
            x += w+48f
        }
    }
}
