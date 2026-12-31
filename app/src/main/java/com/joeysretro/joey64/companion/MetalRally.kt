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
        fun timer(y:Int,scale:Int,step:Int) {
            val strip = PageStrip(c,p)
            for ((i,value) in listOf(countdown/10,countdown%10).withIndex()) {
                val image = art.getValue("@padded/"+value)
                strip.tile(if (countdown<10) red(image) else image,i*step.toFloat(),
                    y-15.5f*scale,24f*scale,31f*scale)
            }
            strip.draw(620f)
        }
        // The total and lap clocks are indistinguishable until the first split.
        if (values["minute"]!=values["otherMinute"] || values["second"]!=values["otherSecond"] ||
            values["ms"]!=values["otherMs"]) {
            timer(540,22,520)
            return
        }
        panel(38,555,1202,562,0xffb8102e)
        timer(318,14,342)
        c.drawCenteredImage(art.getValue("@padded/total"),null,620f,577f,744f,132f,p)
        val s = values.getValue("second")
        val ms = values.getValue("ms")
        val digits = intArrayOf(values.getValue("minute"),s/10,s%10,ms/100,ms/10%10,ms%10)
        val centers = intArrayOf(180,386,542,748,904,1060)
        val images = digits.map { art.getValue("@padded/"+it) }
        val ink = PageInk()
        for (i in images.indices) ink.add(images[i],centers[i]-72f,144f)
        val dx = ink.shift(620f)
        for (i in images.indices) {
            val x = centers[i]+dx
            c.drawBitmap(images[i],null,RectF(x-72,750f,x+72,936f),p)
        }
        p.color = 0xffb1dbe0.toInt()
        c.drawRect(271+dx,783f,295+dx,807f,p)
        c.drawRect(271+dx,879f,295+dx,903f,p)
        c.drawRect(633+dx,903f,657+dx,927f,p)
    }
}
