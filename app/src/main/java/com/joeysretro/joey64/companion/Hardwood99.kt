package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
        panel(250f,26f,740f,288f)
        digit(values.getValue("minute")-48,390f,170f,11f)
        digit(values.getValue("tens")-48,668f,170f,11f)
        digit(values.getValue("ones")-48,860f,170f,11f)
        val shift=strip.shift(620f)
        strip.draw(620f)
        for(y in listOf(116f,224f)) {
            p.color=digits[8].getPixel(6,1)
            c.drawRect(511f+shift,y-16,543f+shift,y+16,p)
        }
        for(i in 0..1) {
            val x=328f+i*584
            panel(x-262,361f,524f,676f)
            // The scoreboard uses the same I4 glyphs as the roster strips.
            // Their positions stay fixed when replay moves the team captions.
            p.color=if(i==0) 0xff40237b.toInt() else 0xff9f102c.toInt()
            c.drawRect(x-262,361f,x+262,583f,p)
            fun letter(key:String,left:Int,width:Int,offset:Int) {
                val l=x+offset*13f
                strip.tile(art.getValue(key),l,400f,width*13f,144f,android.graphics.Rect(left,4,left+width,13))
            }
            if(i==0) {
                letter("russell",11,10,-17)
                letter("stockton",10,10,-6)
                letter("hornacek",45,12,5)
            } else {
                letter("hornacek",58,10,-13)
                letter("hornacek",0,10,-2)
                letter("pippen",10,3,9)
            }
            strip.draw(x)
            val n=values.getValue(if(i==0) "away" else "home")
            if(n>=10) digit(n/10,x-119,810f,17f)
            digit(n%10,if(n<10) x else x+119,810f,17f)
            strip.draw(x)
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
