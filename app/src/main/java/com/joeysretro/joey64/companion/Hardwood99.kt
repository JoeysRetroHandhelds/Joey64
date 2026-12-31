package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object Hardwood99 {

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
        for(edge in listOf(-100f,1340f)) {
            c.save()
            c.scale(-2.25f,1f,edge,0f)
            c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
            c.restore()
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        p.color=0xff282633.toInt()
        c.drawRect(-340f,0f,1580f,384f,p)
        p.color=0xffc6a976.toInt()
        c.drawRect(-340f,384f,1580f,1080f,p)
        for(i in -2..1) {
            val x=620f+i*512
            c.save()
            if(i%2!=0) c.scale(-1f,1f,x+256,0f)
            for(j in 0..2) tile("crowd",x,j*128f,512f,128f)
            c.drawBitmap(art.getValue("wood"),android.graphics.Rect(0,1,64,63),RectF(x,384f,x+512,1080f),p)
            c.restore()
        }
        fun panel(x:Float,y:Float,w:Float,h:Float) {
            p.color=0xffc4c7cd.toInt()
            c.drawRect(x-7,y-7,x+w+7,y+h+7,p)
            p.color=0xff0b0b14.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        val digits=lamps(art.getValue("clock"))
        val strip=PageStrip(c,p)
        fun digit(d:Int,x:Float,y:Float,s:Float) {
            strip.tile(digits[d],x-7*s,y-11.5f*s,14*s,23*s)
        }
        // The game counts down in sixtieths and shows a second until it is over.
        val left=(values.getValue("ticks")+59)/60
        val minutes=(left/60).toString()
        panel(250f,26f,740f,288f)
        val size=if(minutes.length==1) 11f else 9.4f
        val end=if(minutes.length==1) 860f else 896f
        digit(left%10,end,170f,size)
        digit(left%60/10,end-192*size/11,170f,size)
        for((i,d) in minutes.reversed().withIndex()) digit(d-'0',end-(470+192*i)*size/11,170f,size)
        val shift=strip.shift(620f)
        strip.draw(620f)
        for(y in listOf(-54f,54f)) {
            p.color=digits[8].getPixel(6,1)
            val x=end-333*size/11+shift
            c.drawRect(x-16,154+y*size/11,x+16,186+y*size/11,p)
        }
        val lamp=if(values.getValue("home")<100 && values.getValue("away")<100) 17f else 11f
        for(i in 0..1) {
            val x=328f+i*584
            panel(x-262,361f,524f,676f)
            val mark=art.getValue("team"+values.getValue(if(i==0) "teamAway" else "teamHome"))
            val area=solid(mark)
            val scale=minOf(200f/area.height(),480f/area.width())
            val w=area.width()*scale/2
            val h=area.height()*scale/2
            c.drawBitmap(mark,area,RectF(x-w,472-h,x+w,472+h),p)
            p.color=0xffc4c7cd.toInt()
            c.drawRect(x-262,580f,x+262,587f,p)
            val score=values.getValue(if(i==0) "away" else "home").toString()
            for((k,d) in score.withIndex()) digit(d-'0',x+(k-(score.length-1)/2f)*14*lamp,812f,lamp)
            strip.draw(x)
        }
    }

    // The part of a mark that is drawn on, so its middle is the picture's.
    private val marks=java.util.WeakHashMap<Bitmap,Rect>()
    private fun solid(src:Bitmap):Rect = synchronized(marks) {
        marks.getOrPut(src) {
            val w=src.width
            val pixels=IntArray(w*src.height)
            src.getPixels(pixels,0,w,0,0,w,src.height)
            val drawn=pixels.indices.filter { pixels[it] ushr 24!=0 }
            require(drawn.isNotEmpty())
            val x0=drawn.minOf { it%w }
            val y0=drawn.first()/w
            Rect(x0,y0,drawn.maxOf { it%w }+1,drawn.last()/w+1)
        }
    }

    // Isolate the seven lamps of the left arena clock digit. Only lit lamps
    // contribute to the bitmap. Preserve the diagonals and brighten the red lens.
    private val cache=java.util.WeakHashMap<Bitmap,List<Bitmap>>()
    private fun lamps(src:Bitmap):List<Bitmap> = synchronized(cache) {
        cache.getOrPut(src) {
            val pixels=IntArray(12*21)
            src.getPixels(pixels,0,12,3,6,12,21)
            listOf(63,6,91,79,102,109,125,7,127,111).map { mask ->
                val out=IntArray(14*23)
                for(y in 0..20) for(x in 0..11) {
                    val side=minOf(x,11-x)
                    val cap=minOf(y,20-y)
                    val bit=when {
                        cap<side && cap<4 -> if(y<10) 0 else 3
                        kotlin.math.abs(10-y)<side -> 6
                        x<6 -> if(y<10) 5 else 4
                        else -> if(y<10) 1 else 2
                    }
                    val r=(pixels[y*12+x] ushr 16) and 255
                    if(mask and (1 shl bit)!=0 && r>36)
                        out[(y+1)*14+x+1]=-0x1000000 or (minOf(255,r*3) shl 16) or ((r/2) shl 8) or (r/3)
                }
                Bitmap.createBitmap(out,14,23,Bitmap.Config.ARGB_8888)
            }
        }
    }
}
