package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object SupplyCrate {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        crate(c,art,values,null)

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        crate(c,art,emptyMap(),mark)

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

    private fun crate(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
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
            c.drawCenteredImage(im,null,x.toFloat(),y-h,w*2,h*2,if (b.height<=24) pixel else p)
        }
        if (mark!=null) {
            c.drawColor(0xff000000.toInt())
            c.drawBitmap(art.getValue("factory"),null,RectF(-340f,-180f,1580f,1260f),p)
            c.drawColor(0x85000000.toInt())
            pic(art.getValue("crest"),620,540,1.28f)
            pic(mark,620,365,1010f/mark.width)
            return
        }
        c.drawColor(0xff15191a.toInt())
        for (x in -340..1580 step 40) box(x,0,6,1080,0,0xff232828)
        val black = 0xff090f11
        fun plate(x: Int,y: Int,w: Int,h: Int) {
            box(x,y+5,w,h,22,0xff999378)
            box(x,y,w,h,22,black)
            box(x+6,y+6,w-12,h-12,17,0xff3a403b)
            box(x+14,y+14,w-28,h-28,12,black)
        }
        box(18,25,1204,1030,40,black)
        box(24,31,1192,1018,36,0xffafa481)
        box(24,40,1192,1009,35,0xff47483b)
        box(34,40,1172,995,28,0xff666655)
        for (y in listOf(78,604,997)) {
            box(38,y-20,1164,42,2,0xff35382f)
            box(38,y-20,1164,37,2,0xff85816a)
            for (x in listOf(68,429,811,1172)) {
                dot(x,y,16,black)
                dot(x,y-2,12,0xffaba68b)
                box(x-10,y-5,20,5,1,0xff37382e)
            }
            for (x in listOf(248,620,992)) {
                box(x-106,y-21,212,40,4,black)
                for (i in -4..4) {
                    c.save()
                    c.translate((x+i*22).toFloat(),y-1f)
                    c.rotate(28f)
                    box(-6,-15,12,30,0,0xffddb04e)
                    c.restore()
                }
            }
        }
        fun line(s: String, x: Int, y: Int, scale: Int) {
            val glyphs = s.map { art.getValue(if(it=='/') "slash" else it.toString()) }
            fun size(b: Bitmap) = if (b===art["slash"]) 9 else scale
            val gap = scale+4
            val strip = PageStrip(c,pixel)
            var at = 0f
            for (b in glyphs) {
                val im = pad(b)
                val s = size(b).toFloat()
                strip.tile(im,at-s,y-im.height*s/2,im.width*s,im.height*s)
                at+=b.width*s+gap
            }
            strip.draw(x.toFloat())
        }
        for ((i,key) in listOf("hp","shells","armor").withIndex()) {
            val x = 242+i*378
            plate(x-176,120,352,439)
            pic(art.getValue(key),x,if(i==1) 259 else if(i==2) 269 else 264,10f)
            box(x-135,390,270,3,1,0xff444d48)
            line(values.getValue(key).toString(),x,467,5)
        }
        for ((i,key) in listOf("kills","secrets").withIndex()) {
            val x = 336+i*568
            plate(x-270,649,540,302)
            line(if(i==0) "FOES" else "SECRETS",x,731,7)
            val total = if(i==0) "enemies" else "hidden"
            line("${values.getValue(key)}/${values.getValue(total)}",x,845,4)
        }
    }
}
