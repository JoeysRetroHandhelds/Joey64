package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object DungeonAltar {
    private fun wall(c:Canvas,art:Map<String,Bitmap>,alpha:Int) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val stone=art.getValue("stone")
        val half=540f*stone.width/stone.height
        c.drawBitmap(stone,null,RectF(620-half,0f,620+half,1080f),p)
        c.drawARGB(alpha,12,1,8)
    }

    // Feather only the edges of the still. Preserve both words and both torches.
    fun soften(mark:Bitmap):Bitmap {
        val w=mark.width
        val h=mark.height
        val pixels=IntArray(w*h)
        mark.getPixels(pixels,0,w,0,0,w,h)
        for (i in pixels.indices) {
            val x=i%w
            val y=i/w
            val t=minOf(minOf(x,w-1-x)/27f,minOf(y,h-1-y)/43f,1f)
            val a=(255*t*t*(3-2*t)).toInt()
            pixels[i]=(a shl 24) or (pixels[i] and 0xffffff)
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        wall(c,art,112)
        val h=620f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(0f,540-h,1240f,540+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,
             image:(String,Float,Float,Float)->Unit,text:(String,Float,Float,Float,Int)->Unit) {
        wall(c,art,151)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        fun meter(x:Float,y:Float,width:Float,n:Int,max:Int,color:Int) {
            val left=x-width/2
            p.color=0xffbf8942.toInt()
            c.drawRect(left-6,y-18,left+width+6,y+18,p)
            p.color=0xff220c0c.toInt()
            c.drawRect(left-3,y-15,left+width+3,y+15,p)
            p.color=color
            c.drawRect(left,y-12,left+width*n.coerceIn(0,max)/max,y+12,p)
        }
        val flask=(0..3).map { "flask"+v.getValue("color"+it) }.firstOrNull { it in art }
        image("heart",620f,152f,142f)
        image("key",210f,152f,142f)
        if (flask!=null && v.getValue("potions")>0) image(flask,1030f,152f,142f)
        else text("POTIONS",1030f,152f,40f,4)
        for ((i,key) in listOf("keys","health","potions").withIndex())
            text(v.getValue(key).toString(),210f+410*i,312f,88f,9)
        v["max"]?.let { meter(620f,405f,440f,v.getValue("health"),it,0xfffb4430.toInt()) }
        text("TURBO",245f,501f,45f,4)
        meter(765f,501f,650f,v.getValue("turbo"),100,0xff90db3e.toInt())
        for ((i,key) in listOf("strength","speed","magic","armour").withIndex()) {
            val x=338f+564*(i%2)
            val y=604f+183*(i/2)
            text(key.uppercase(),x,y,42f,5)
            text(v.getValue(key).toString(),x,y+84,66f,7)
        }
        val amount=v.getValue("exp").toString()
        fun width(s:String,h:Int,gap:Int)=s.sumOf {
            val glyph=art.getValue(it.toString())
            h.toDouble()*glyph.width/glyph.height
        }.toFloat()+gap*(s.length-1)
        text("EXP",590f-width(amount,62,7)/2,987f,45f,5)
        text(amount,650f+width("EXP",45,5)/2,987f,62f,7)
    }
}
