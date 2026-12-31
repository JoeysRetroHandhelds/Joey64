package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

internal object TicketBooth {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        booth(c,art,values,null)

    fun title(c: Canvas, mark: Bitmap) =
        booth(c,emptyMap(),emptyMap(),mark)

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

    private fun booth(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val ink = 0xff080b25
        val gold = 0xffffb224
        val red = 0xffc31d30
        fun box(l: Int,t: Int,w: Int,h: Int,r: Int,color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(l.toFloat(),t.toFloat(),(l+w).toFloat(),(t+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x: Int,y: Int,r: Int,color: Long) {
            p.color = color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        fun pic(b: Bitmap,x: Float,y: Float,scale: Float) {
            val tile = pad(b)
            val u = tile.width*scale/2
            val v = tile.height*scale/2
            p.color = -1
            c.drawCenteredImage(tile,null,x,y-v,u*2,v*2,p)
        }
        box(-360,0,1960,1080,0,ink)
        for (i in -20..20) {
            val x = 620+i*92
            val color = if (i%2==0) red else 0xffffe4af
            box(x-46,0,92,60,0,color)
            dot(x,60,46,color)
            box(x-46,1000,92,80,0,color)
        }
        box(34,124,1172,894,58,0xff71152c)
        box(34,117,1172,888,58,gold)
        box(43,126,1154,870,50,red)
        fun bulb(x: Int,y: Int) {
            dot(x,y,16,0xff8f1e13)
            dot(x,y,13,0xffffcd3b)
            dot(x-2,y-2,9,0xfffff7cd)
        }
        for (j in 0..18) {
            bulb(116+56*j,153)
            bulb(116+56*j,969)
        }
        for (i in 0..14) {
            bulb(70,197+i*52)
            bulb(1170,197+i*52)
        }
        box(94,180,1052,762,28,ink)
        if (mark!=null) {
            // The title card includes its original black surround.
            box(94,180,1052,762,28,0xff000000)
            pic(mark,620f,561f,3.6f)
            return
        }
        val flags = values.getValue("flags")
        for (i in 0 until 12) {
            val x = 239+254*(i%4)
            val y = 270+154*(i/4)
            val collected = flags and (1 shl i) != 0
            val color = if (collected) gold else 0xff3d527c
            box(x-115,y-67,230,134,17,color)
            box(x-107,y-59,214,118,10,0xff12204a)
            for (side in listOf(-1,1)) {
                dot(x+side*111,y,21,ink)
                for (j in -2..2) dot(x+side*83,y+j*21,4,color)
            }
            pic(art.getValue("t$i"),x.toFloat(),y.toFloat(),5.2f)
            if (!collected) box(x-76,y-56,152,112,8,0xb612204a)
        }
        for (j in 0..2) {
            val x = 280+340*j
            val icon = art.getValue(listOf("count","colors","silver")[j])
            val digits = values.getValue(listOf("tickets","gear","total")[j]).toString()
            box(x-157,673,314,247,22,0xff294784)
            box(x-150,680,300,233,16,0xff0d1436)
            pic(icon,x.toFloat(),745f,102f/icon.height)
            val width = digits.sumOf { art.getValue(it.toString()).width }
            val gap = 9f
            val scale = minOf(3.5f,(272-gap*(digits.length-1))/width)
            val strip = PageStrip(c,p)
            var left = 0f
            for (ch in digits) {
                val b = art.getValue(ch.toString())
                val tile = pad(b)
                val height = tile.height*scale
                strip.tile(tile,left+(b.width-tile.width)*scale/2,854f-height/2,tile.width*scale,height)
                left += b.width*scale+gap
            }
            strip.draw(x.toFloat())
        }
    }
}
