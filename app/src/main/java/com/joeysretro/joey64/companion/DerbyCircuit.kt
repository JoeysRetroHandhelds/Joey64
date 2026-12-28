package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object DerbyCircuit {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        circuit(c,art,values,null)

    fun title(c: Canvas, mark: Bitmap) =
        circuit(c,emptyMap(),emptyMap(),mark)

    private val edges = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun pad(src: Bitmap) = synchronized(edges) {
        edges.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    private fun circuit(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pixel = Paint()
        fun box(x: Int, y: Int, w: Int, h: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x: Int, y: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        fun pic(b: Bitmap, x: Int, y: Int, scale: Float) {
            val im = pad(b)
            val w = im.width*scale/2
            val h = im.height*scale/2
            p.color = -1
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),if (b.height<=24) pixel else p)
        }
        val rubber = 0xff0e1115
        val cream = 0xfff1e4c6
        val red = 0xffbb301f
        c.drawColor(0xff25272a.toInt())
        fun flag(y: Int) {
            for (i in -12..35) for (j in 0..1) {
                box(20+i*50,y+j*50,50,50,0,if((i+j)%2==0) rubber else cream)
            }
        }
        if (mark!=null) {
            for (x in listOf(205,920)) {
                c.save()
                c.translate(x.toFloat(),540f)
                c.rotate(25f)
                for(i in 0..5) box(19*i,-730,14,1460,0,0xff151618)
                c.restore()
            }
            for (i in listOf(-2,-1,1,2)) {
                box(540+i*680,532,160,16,1,0xffa4966c)
            }
            for (y in listOf(60,920)) flag(y)
            for (y in listOf(0,1020)) box(-340,y,1920,60,0,red)
            for (y in listOf(186,884)) box(-340,y,1920,10,0,0xffffb522)
            pic(mark,620,540,1100f/mark.width)
            return
        }
        box(112,21,1016,1038,35,rubber)
        box(121,30,998,1020,31,0xff8b8f8c)
        box(130,39,980,1002,27,0xff383e42)
        for (i in 0..15) {
            for (y in listOf(50,1008)) box(140+60*i,y,60,22,2,if(i%2==0) cream else red)
        }
        for (x in listOf(79,1161)) {
            for (i in 0..10) {
                val y = 540+(i-5)*92
                dot(x,y+4,46,rubber)
                dot(x,y,44,0xff575758)
                dot(x,y+2,42,0xff191a1c)
                dot(x,y,26,0xff37393a)
                dot(x,y,22,rubber)
            }
        }
        pic(art.getValue("track"),620,540,16f)
        // The HUD uses quarter pixels and a 48 x 48 map. Keep packed cars at
        // their actual positions, drawing the player's red pip last.
        for (i in 0..11) {
            val x = 620+((values.getValue("x$i")-188)*4f).toInt()
            val y = 540+((values.getValue("y$i")-776)*4f).toInt()
            val player = i==11
            if (player) {
                dot(x,y,11,rubber)
                dot(x,y,9,cream)
            } else dot(x,y,6,rubber)
            pic(art.getValue(if(player) "player" else "rival"),x,y,if(player) 4f else 3f)
        }
    }
}
