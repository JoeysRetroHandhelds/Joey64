package com.joeysretro.joey64.companion

import android.graphics.*

/** Airmail postcard. The course photographs and paper are the track selector's textures. */
internal object WorldCard {
    private const val PAPER = 0xffffefce.toInt()
    private const val BLUE = 0xff163655.toInt()
    private const val RED = 0xffa63524.toInt()

    private fun desk(c: Canvas, art: Map<String,Bitmap>, pen: Paint) {
        val edges = c.clipBounds
        val half = maxOf(720f,(edges.right-edges.left)*.5f)
        pen.color = -1
        c.drawBitmap(art.getValue("paper"),null,RectF(620-half,540-half*.75f,620+half,540+half*.75f),pen)
    }

    private fun stamp(c: Canvas, x: Float, y: Float, scale: Float, pen: Paint) {
        c.save()
        c.translate(x,y)
        c.scale(scale,scale)
        pen.color = PAPER
        c.drawRect(-411f,-347f,411f,347f,pen)
        for (side in listOf(-1,1)) {
            for (i in -10..10) c.drawCircle(i*39f,side*347f,16f,pen)
            for (i in -8..8) c.drawCircle(side*411f,i*41f,17f,pen)
        }
        pen.color = BLUE
        c.drawRect(-396f,-332f,396f,332f,pen)
        c.restore()
    }

    fun background(c: Canvas, art: Map<String,Bitmap>) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        desk(c,art,pen)
        stamp(c,620f,540f,1f,pen)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        desk(c,art,pen)
        pen.color = 0x770e0b08
        c.drawRect(62f,151f,1202f,973f,pen)
        pen.color = PAPER
        c.drawRect(50f,134f,1190f,956f,pen)
        for (i in 0..22) {
            pen.color = if (i%2==0) RED else BLUE
            val x = 68f+i*48
            c.drawRect(x,151f,x+48,169f,pen)
            c.drawRect(x,921f,x+48,939f,pen)
        }
        pen.color = BLUE
        c.drawRect(85f,196f,799f,894f,pen)
        pen.color = -1
        c.drawBitmap(art.getValue("view"+values.getValue("track")),null,RectF(94f,205f,790f,785f),pen)
        stamp(c,989f,360f,.4f,pen)
        c.drawBitmap(art.getValue("frank"),null,RectF(835.4f,232f,1142.6f,488f),pen)
        pen.color = RED
        c.drawCircle(989f,715f,166f,pen)
        pen.color = PAPER
        c.drawCircle(989f,715f,158f,pen)
        pen.color = RED
        c.drawCircle(989f,715f,151f,pen)
    }
}
