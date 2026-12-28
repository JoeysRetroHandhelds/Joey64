package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object MetalRally {
    private fun surround(c:Canvas) {
        c.drawColor(0xff10131a.toInt())
        val p = Paint()
        p.color = 0xff434b55.toInt()
        for (i in -17..16) for (j in 0..17) if ((i+j)%2 == 0) {
            val l = 620f+60*i
            c.drawRect(l,j*60f,l+60,j*60f+60,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        surround(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color = 0xffbe1030.toInt()
        c.drawRect(10f,170f,1230f,910f,p)
        c.drawBitmap(mark,null,RectF(20f,180f,1220f,900f),p)
    }

    // The last nine seconds use the same texture with a red primitive colour.
    private val warning = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun red(src:Bitmap):Bitmap = synchronized(warning) {
        warning.getOrPut(src) {
            val px = IntArray(24*31)
            src.getPixels(px,0,24,0,0,24,31)
            for (i in px.indices) {
                val v = px[i]
                val g = (v ushr 8 and 255)*80/255
                val b = (v and 255)*80/255
                px[i] = (v and -65536) or (g shl 8) or b
            }
            Bitmap.createBitmap(px,24,31,Bitmap.Config.ARGB_8888)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        surround(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun panel(l:Int,t:Int,r:Int,b:Int,color:Long) {
            p.color=color.toInt()
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        panel(28,70,1212,1010,0xffa3b3c0)
        panel(38,80,1202,1000,0xff090e1b)
        val countdown = values.getValue("countdown")
        fun digit(value:Int,x:Int,y:Int,scale:Int) {
            val l = x-12f*scale
            val t = y-15.5f*scale
            val image = art.getValue("@padded/"+value)
            c.drawBitmap(if (scale>6 && countdown<10) red(image) else image,null,RectF(l,t,l+24*scale,t+31*scale),p)
        }
        // The total and lap clocks are indistinguishable until the first split.
        if (values["minute"]!=values["otherMinute"] || values["second"]!=values["otherSecond"] ||
            values["ms"]!=values["otherMs"]) {
            digit(countdown/10,360,540,22)
            digit(countdown%10,880,540,22)
            return
        }
        panel(38,555,1202,562,0xffb8102e)
        digit(countdown/10,449,318,14)
        digit(countdown%10,791,318,14)
        c.drawBitmap(art.getValue("@padded/total"),null,RectF(243f,577f,987f,709f),p)
        val s = values.getValue("second")
        val ms = values.getValue("ms")
        val digits = intArrayOf(values.getValue("minute"),s/10,s%10,ms/100,ms/10%10,ms%10)
        val centers = intArrayOf(180,386,542,748,904,1060)
        for (i in digits.indices) digit(digits[i],centers[i],843,6)
        panel(271,783,295,807,0xffb1dbe0)
        panel(271,879,295,903,0xffb1dbe0)
        panel(633,903,657,927,0xffb1dbe0)
    }
}
