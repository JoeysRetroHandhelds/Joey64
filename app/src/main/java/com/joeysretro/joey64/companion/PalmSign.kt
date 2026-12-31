package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*

internal object PalmSign {
    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        // One continuous image keeps clouds and leaves intact across the whole display.
        val half = maxOf(686f, 621f-c.clipBounds.left, c.clipBounds.right-619f)
        c.drawBitmap(mark,null,RectF(620f-half,-1f,620f+half,1081f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        // Keep the sign and counters on the same plane, even on wider displays.
        val scale = maxOf(1f, (621f-c.clipBounds.left)/805f, (c.clipBounds.right-619f)/805f)
        c.save()
        c.translate(620f,0f)
        c.scale(scale,1f)
        c.translate(-620f,0f)
        c.drawBitmap(art.getValue("board"),null,RectF(-187f,-73f,1432f,1157f),Paint(Paint.FILTER_BITMAP_FLAG))
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun sprite(key: String, x: Float, y: Float, h: Float) {
            val im = art.getValue(key)
            val w = h*im.width/im.height
            c.drawCenteredImage(im,null,x,y-h/2,w,h,p)
        }
        // Each health orb occupies the upper-left 12 pixels of a 16-pixel tile.
        repeat(10) { i ->
            val angle = i*PI/5 - PI/2
            val x = 375f + 160f*cos(angle).toFloat()
            val y = 515f + 160f*sin(angle).toFloat()
            p.alpha = if (i < values.getValue("hp")) 255 else 65
            sprite("@padded/orb",x,y+13f,117f)
        }
        p.alpha = 255
        fun number(n: Int, x: Float, y: Float, h: Float) {
            val strip = PageStrip(c,p)
            for ((i,ch) in n.toString().withIndex()) {
                val tile = art.getValue("@padded/$ch")
                val w = h*tile.width/tile.height
                strip.tile(tile,i*h*.69f-w/2,y-h/2,w,h)
            }
            strip.draw(x)
        }
        number(values.getValue("hp"),375f,520f,131f)
        for ((i,key) in listOf("coin","carrot").withIndex()) {
            val y = 404f + 236f*i
            sprite("@padded/"+key,759f,y,174f)
            number(values.getValue(key+"s"),986f,y,162f)
        }
        c.restore()
    }
}
