package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Two boards planted in the snow. Each carries the matching equipment slot. */
internal object SnowBoards {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    private fun landscape(c: Canvas, image: Bitmap, p: Paint) {
        val scale = maxOf((c.clipBounds.width()+2f)/image.width,1080f/image.height)
        val x = image.width*scale/2
        val y = image.height*scale/2
        c.drawBitmap(image,null,RectF(620-x,540-y,620+x,540+y),p)
    }

    // Clear sampling border around the cartridge's tightly packed glyphs.
    private fun stamp(c: Canvas, p: Paint, src: Bitmap, x: Float, y: Float, scale: Float,
                      row: PageStrip? = null) {
        val b = padded.getOrPut(src) {
            val w = src.width+2
            val h = src.height+2
            val pixels = IntArray(w*h)
            src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
            Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val w = b.width*scale/2
        val h = b.height*scale/2
        if (row != null) row.tile(b,x-w,y-h,2*w,2*h)
        else {
            val start = PageInk.start(b,x,2*w)
            c.drawBitmap(b,null,RectF(start,y-h,start+2*w,y+h),p)
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        landscape(c,art.getValue("town"),p)
        stamp(c,p,mark,620f,344f,1140f/mark.width)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun color(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun icon(key: String, x: Float, y: Float, scale: Float) =
            stamp(c,p,art.getValue(key),x,y,scale)
        landscape(c,art.getValue("snow"),p)
        fun board(x: Float, rail: Int, face: Int, slot: Int) {
            fun layer(r: Float, tint: Int) {
                c.drawOval(x-r,260-r,x+r,260+r,color(tint))
                c.drawRect(x-r,260f,x+r,900f,p)
            }
            layer(211f,0x142350)
            layer(201f,rail)
            layer(183f,0xffffff)
            layer(175f,face)
            for (i in 0..2) {
                val y = 405f+i*28
                val stripe = Path().apply {
                    moveTo(x-176,y-38)
                    lineTo(x,y)
                    lineTo(x+176,y-38)
                    lineTo(x+176,y-23)
                    lineTo(x,y+15)
                    lineTo(x-176,y-23)
                    close()
                }
                c.drawPath(stripe,color(if (i==1) 0xffffff else rail))
            }
            c.drawRect(x-104,507f,x+104,715f,color(0xffffff))
            icon("slot$slot",x,611f,7f)
        }
        board(366f,0xe73726,0xffbc20,values.getValue("attack"))
        board(874f,0x1645c9,0x50d7ff,7+values.getValue("item"))
        icon("rank"+values.getValue("order"),366f,246f,7f)
        icon("lap",874f,182f,5f)
        val row = PageStrip(c,p)
        stamp(c,p,art.getValue(values.getValue("lap").toString()),800f,298f,7f,row)
        stamp(c,p,art.getValue("slash"),874f,298f,7f,row)
        stamp(c,p,art.getValue("3"),948f,298f,7f,row)
        row.draw(874f)
        val shots = values.getValue("shots")
        if (shots>0) icon(shots.toString(),366f,770f,5f)
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        fun drift(y: Float, tint: Int) {
            val bank = Path().apply {
                moveTo(left,y+38)
                quadTo(140f,y-56,366f,y)
                quadTo(620f,y+62,874f,y)
                quadTo(1100f,y-56,right,y+38)
                lineTo(right,1080f)
                lineTo(left,1080f)
                close()
            }
            c.drawPath(bank,color(tint))
        }
        drift(832f,0x9ac6ff)
        drift(847f,0xfaffff)
        val gold = values.getValue("gold").toString()
        stamp(c,p,art.getValue("cash"),56f,964f,7f,row)
        gold.forEachIndexed { i, digit -> stamp(c,p,art.getValue(digit.toString()),187f+i*78,964f,8f,row) }
        row.draw(620f)
    }
}

