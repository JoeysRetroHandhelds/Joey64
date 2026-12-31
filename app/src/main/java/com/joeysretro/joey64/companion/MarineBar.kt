package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF

internal object MarineBar {
    private fun tint(r:Float,g:Float,b:Float)=ColorMatrixColorFilter(floatArrayOf(
        r,0f,0f,0f,0f, 0f,g,0f,0f,0f, 0f,0f,b,0f,0f, 0f,0f,0f,1f,0f
    ))
    private val steel=tint(1.75f,1.75f,1.75f)
    private val red=tint(2.6f,.69f,.36f)
    private val sky=tint(1.6f,1.4f,1.1f)
    private val ridge=tint(1.1f,1.04f,1f)
    private val gold=tint(2f,1.46f,.65f)
    private val suit=tint(2.45f,2.45f,2.45f)
    private val pools=listOf("bullets","shells","cells","rockets")

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        paint.colorFilter=sky
        val width=1080f*320/95
        c.drawBitmap(art.getValue("@title/sky"),null,RectF(620-width/2,0f,620+width/2,1080f),paint)
        paint.colorFilter=ridge
        c.drawBitmap(art.getValue("@title/ridge"),null,RectF(-340f,360f,1580f,1080f),paint)
        paint.colorFilter=null
        val half=545f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(75f,461-half,1165f,461+half),paint)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val paint=Paint(Paint.FILTER_BITMAP_FLAG)
        fun stamp(key:String,x:Float,y:Float,h:Float) {
            val image=art.getValue(key)
            val half=h*image.width/image.height/2
            c.drawBitmap(image,null,RectF(x-half,y-h/2,x+half,y+h/2),paint)
        }
        fun number(key:String,x:Float,y:Float,bound:Float,height:Float) {
            val digits=values.getValue(key).toString().map { it.toString() }
            val extent=digits.sumOf { art.getValue(it).width }+digits.size-1
            val unit=minOf(bound/extent,height/11)
            val strip=PageStrip(c,paint)
            var left=0f
            for (digit in digits) {
                val width=unit*art.getValue(digit).width
                strip.tile(art.getValue(digit),left,y-unit*5.5f,width,unit*11)
                left+=width+unit
            }
            strip.draw(x)
        }
        val metal=Paint()
        fun slab(x:Float,y:Int,w:Int,h:Int,color:Int) {
            metal.color=color or 0xff000000.toInt()
            c.drawRect(x,y.toFloat(),x+w,(y+h).toFloat(),metal)
        }
        fun repeatAcross(key:String,x:Float,y:Float,h:Float,flip:Boolean) {
            c.save()
            if(flip) c.scale(-1f,1f,x,y)
            stamp(key,x,y,h)
            c.restore()
        }
        paint.colorFilter=sky
        stamp("sky",620f,206f,570f)
        paint.colorFilter=ridge
        for(i in -1..1) repeatAcross("ridge",620f+i*1024,304f,384f,i!=0)
        paint.colorFilter=steel
        stamp("vital",223f,111f,48f)
        stamp("shield",1017f,111f,48f)
        paint.colorFilter=red
        number("hp",223f,327f,333f,85f)
        number("armor",1017f,327f,333f,85f)
        paint.colorFilter=suit
        stamp("marine",620f,303f,371f)
        slab(-340f,475,1920,605,0x29282e)
        paint.colorFilter=steel
        for(i in -2..3) repeatAcross("rail",331f+i*578,528.5f,107f,i%2!=0)
        pools.forEachIndexed { index,key ->
            val x=182f+292*index
            slab(x-140,598,280,438,0x08080d)
            slab(x-140,609,280,431,0x605e68)
            slab(x-133,610,266,421,0x13131b)
            slab(x-125,622,250,398,0x090a10)
            slab(x-125,846,250,12,0x35333e)
            slab(x-125,858,250,5,0x696672)
            slab(x-125,865,250,155,0x160d06)
            for(side in -1..1 step 2) {
                slab(x+side*107-5,637,10,10,0x55535d)
                slab(x+side*107-5,1000,10,10,0x55535d)
            }
            val icon=art.getValue(key)
            paint.colorFilter=suit
            stamp(key,x,735f,minOf(174f,205f*icon.height/icon.width))
            paint.colorFilter=gold
            number(key,x,938f,220f,60f)
        }
        for(side in -1..1 step 2) repeat(7) { slab(525f+side*734,656+it*48,190,25,0x101015) }
        slab(-340f,1054,1920,8,0x56545d)
        slab(-340f,1062,1920,18,0x0a0b10)
    }
}
