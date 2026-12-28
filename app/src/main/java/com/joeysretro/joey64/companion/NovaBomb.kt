package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object NovaBomb {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        space(c,art,values,null)

    fun title(c: Canvas, mark: Bitmap) =
        space(c,emptyMap(),emptyMap(),mark)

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

    private fun space(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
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
        c.drawColor(0xff030924.toInt())
        fun star(x: Int,y: Int,r: Int, color: Long) {
            box(x-r,y-r/6,2*r,r/3,2,color)
            box(x-r/6,y-r,r/3,2*r,2,color)
            dot(x,y,r/3,color)
        }
        for (i in 0 until 184) {
            val x = (i*739+23)%1920-340
            val y = (i*317+i*i*7)%1080
            if (x !in -336..1576 || y !in 5..1075) continue
            dot(x,y,i%3+1,if(i%4==0) 0xffffd88e else 0xff6d93d5)
        }
        if (mark!=null) {
            for (i in 0..24) {
                dot(380,570,583-i*14,0x071343db)
            }
            dot(1280,1130,420,0xff85bdf3)
            dot(1280,1140,420,0xff2b61bc)
            dot(1290,1168,421,0xff11256d)
            dot(112,183,80,0xffd67760)
            dot(106,176,77,0xff924150)
            dot(98,170,72,0xff452243)
            pic(mark,620,528,1110f/mark.width)
            return
        }
        val dark = 0xff090c1f
        // Lit fuse and collar.
        for (i in 0..34) {
            val x = 620+i*i/9
            val y = 278-i*5
            dot(x,y,13,0xff9e4931)
            dot(x-3,y,8,if(i%4<2) 0xffffd36a else 0xffdf7c32)
        }
        for (i in 0..5) {
            c.save()
            c.translate(748f,108f)
            c.rotate(i*15f)
            star(0,0,if(i%2==0) 90 else 65,if(i%2==0) 0xfff55131 else 0xffffaa22)
            c.restore()
        }
        dot(748,108,40,0xffffe337)
        star(748,108,55,0xfffffff3)
        box(550,235,140,106,16,0xff5469ae)
        box(560,241,120,95,12,dark)
        box(577,241,30,75,7,0xff9bb9ee)
        dot(620,663,377,0xff7793df)
        dot(620,668,374,0xff1d2965)
        dot(620,656,360,dark)
        dot(594,610,300,0xff111937)
        dot(565,576,247,0xff182451)
        fun number(value: Int,x: Int,y: Int,scale: Int) {
            val s=value.toString()
            fun width(ch: Char) = if(ch=='1') 9 else 15
            var at=x-(s.sumOf { width(it) }+2*(s.length-1))*scale/2
            for (ch in s) {
                pic(art.getValue(ch.toString()),at+scale*(if(ch=='1') 6 else 8),y+scale/2,scale.toFloat())
                at+=(width(ch)+2)*scale
            }
        }
        for(i in 0..4) {
            val x = 620+(i-2)*108
            val y = 415+17*(i-2)*(i-2)
            dot(x,y,50,0xff5868a9)
            dot(x,y,46,dark)
            if (i<values.getValue("hp")) pic(art.getValue("hp"),x+2,y,5f)
        }
        pic(art.getValue("coin"),625,630,10f)
        number(values.getValue("coins"),620,846,7)
        for (i in 0..1) {
            val x = if(i==0) 176 else 1064
            val key = if(i==0) "red" else "blue"
            dot(x,342,153,if(i==0) 0xfffa754e else 0xff4bdeff)
            dot(x,342,145,if(i==0) 0xff882546 else 0xff194eb2)
            dot(x,342,132,dark)
            pic(art.getValue(key),x,290,7f)
            number(values.getValue(key),x,404,6)
        }
    }
}
