package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

internal object DeskRace {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) =
        desk(c,art,values,null)

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) =
        desk(c,art,emptyMap(),mark)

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

    private fun desk(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>, mark: Bitmap?) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pixel = Paint()
        val ink = 0xff132038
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
            c.drawCenteredImage(im,null,x.toFloat(),y-h,2*w,2*h,if (b.height==8) pixel else p)
        }
        fun car(x: Int,y: Int,id: Int) {
            val paint = when(id) {
                0 -> 0xff9931d4
                1 -> 0xff2457db
                2 -> 0xff739b9f
                3 -> 0xff55a811
                else -> 0xffe53787
            }
            box(x-126,y+3,252,51,14,ink)
            box(x-119,y+10,238,36,12,paint)
            box(x-125,y-26,86,56,14,paint)
            box(x+60,y-37,61,65,8,paint)
            box(x-115,y+12,216,7,3,0xffffe974)
            box(x-129,y+6,20,13,4,0xffffe974)
            box(x+63,y-47,70,12,4,ink)
            for (axle in listOf(-74,76)) {
                dot(x+axle,y+44,35,ink)
                dot(x+axle,y+44,20,0xffd8e6eb)
                dot(x+axle,y+44,10,0xff5e6876)
            }
            pic(art.getValue("dot$id"),x+10,y-31,7f)
        }
        box(-360,0,1960,1080,0,0xffb66932)
        for (i in 0..8) {
            box(-360,i*135,1960,4,0,0xff87401f)
            box(-360,i*135+5,1960,3,0,0xffdf9350)
            box(-360,i*135+48,1960,3,0,0xffad5925)
        }
        box(58,48,1148,1004,12,0xff713b20)
        box(46,36,1148,1004,12,0xfffdf4dc)
        for (i in 1..19) box(46,41+i*50,1148,2,0,0xffb4d7dc)
        box(146,36,3,1004,0,0xffed8883)
        for (i in 0..9) {
            dot(97,88+100*i,20,0xffb08457)
            box(16,78+100*i,88,20,9,ink)
            box(19,81+100*i,82,7,3,0xffb9ccd9)
        }

        if (mark!=null) {
            box(270,135,865,72,19,0xfff2a01b)
            box(270,148,865,26,6,0xffffd843)
            box(1023,135,50,72,0,0xffa5b4ba)
            box(1073,135,74,72,14,0xffec695d)
            p.color = 0xffdfac6b.toInt()
            c.drawPath(Path().apply {
                moveTo(272f,135f); lineTo(272f,207f); lineTo(175f,171f); close()
            },p)
            // Writing area between the ruled margin and the right edge of the paper.
            pic(mark,672,465,10.4f)
            car(363,825,0)
            car(670,825,3)
            car(977,825,4)
            return
        }
        for (i in 0..4) {
            val id = values.getValue("car$i")
            val y = 152+194*i
            pic(art.getValue("rank$i"),235,y,3.6f)
            car(463,y,id)
            box(627,y-62,530,133,10,0xffb3aaa1)
            box(621,y-68,530,133,10,ink)
            box(655,y-76,67,19,3,0xffeab54d)
            box(1050,y-76,67,19,3,0xffeab54d)
            pic(art.getValue("name$id"),886,y,10f)
        }
    }
}
