package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object HomePlate {

    // A clear one-texel gutter lets bilinear filtering taper off at the edges.
    private val sprites=java.util.WeakHashMap<Bitmap,MutableMap<Int,Bitmap>>()
    private fun padded(src: Bitmap, y: Int=0, w: Int=src.width, h: Int=src.height): Bitmap =
        synchronized(sprites) {
            sprites.getOrPut(src) { mutableMapOf() }.getOrPut(y) {
                val pixels=IntArray((w+2)*(h+2))
                src.getPixels(pixels,w+3,w+2,0,y,w,h)
                Bitmap.createBitmap(pixels,w+2,h+2,Bitmap.Config.ARGB_8888)
            }
        }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(3)
        val wall=android.graphics.Rect(147,257,273,301)
        for(i in -1..1) for(j in 0..5) {
            c.save()
            if(j%2==1) c.scale(1f,-1f,0f,180f*j+90)
            c.drawBitmap(mark,wall,RectF(410f+i*840,180f*j,1250f+i*840,180f*j+180),p)
            c.restore()
        }
        c.drawBitmap(mark,null,RectF(-8f,0f,1248f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(3)
        if (values.getValue("half") to values.getValue("last") !in listOf(84 to 80,66 to 84)) return
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        val strip=PageStrip(c,p)
        fun glyph(key:String,x:Float,y:Float,s:Float) {
            val a=padded(art.getValue("glyph"+values.getValue(key)))
            val w=a.width*s/2
            val h=a.height*s/2
            strip.tile(a,x-w,y-h,2*w,2*h)
        }
        for(i in -2..2) {
            tile("crowd",410f+i*420,0f,420f,515f)
            c.save()
            if(i%2!=0) c.scale(-1f,1f,620f+i*420,0f)
            c.drawBitmap(art.getValue("field"),android.graphics.Rect(0,9,64,64),RectF(410f+i*420,515f,830f+i*420,1080f),p)
            c.restore()
        }
        fun panel(x:Float,y:Float,w:Float,h:Float) {
            p.color=0xffa7aca9.toInt()
            c.drawRect(x-6,y-6,x+w+6,y+h+6,p)
            p.color=0xff051a1b.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        panel(347f,32f,546f,178f)
        for((i,key) in listOf("half","middle","last","inning").withIndex())
            glyph(key,435f+i*110+(if(i==3) 60 else 0),121f,7f)
        strip.draw(620f)
        for((i,key) in listOf("away","home").withIndex()) {
            val x=75f+i*565
            panel(x,244f,525f,531f)
            c.drawBitmap(art.getValue(key+"Shirt"),android.graphics.Rect(0,0,64,46),RectF(x,244f,x+525,557f),p)
            glyph(key,x+262f,665f,10f)
            strip.draw(x+262.5f)
        }
        for((i,key) in listOf("balls","strikes","outs").withIndex()) {
            val x=75f+i*370
            panel(x,820f,350f,210f)
            glyph(key+"Label",x+88,925f,8f)
            glyph(key,x+260,925f,8f)
            strip.draw(x+175f)
        }
    }
}
