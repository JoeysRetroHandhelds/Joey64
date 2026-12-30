package com.joeysretro.joey64.companion

import android.graphics.*

internal object ResortFace {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.save()
        c.translate(0f,1080f)
        c.scale(1f,-1f)
        c.drawBitmap(image,Rect(0,170,64,234),RectF(0f,0f,1240f,1080f),p)
        c.restore()
        c.drawBitmap(image,Rect(0,0,192,128),RectF(44f,57f,1196f,825f),p)
        c.drawBitmap(image,Rect(0,128,192,170),RectF(44f,786f,1196f,1038f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, v: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        for (y in 0..5) for (x in 0..3) {
            val k = 2*(y%2)+(x+y/2)%2
            c.drawBitmap(art.getValue("sea$k"), null, RectF(384f*x,192f*y,384f*x+384,192f*y+192), p)
        }
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        p.color = Color.WHITE
        p.textSize = 86f
        c.drawText("目標金額  ${v.getValue("goal")} G", 620f, 120f, p)
        val colours = intArrayOf(0xffeb3635.toInt(),0xff2774dd.toInt(),0xffcb9714.toInt(),0xff169548.toInt())
        for (i in 0..3) {
            val y = 172f + 216f*i
            val active = i == v.getValue("player")
            if (active) {
                p.color = 0xffffd632.toInt()
                c.drawRoundRect(32f,y-12f,1208f,y+182f,80f,80f,p)
            }
            p.color = colours[i]
            c.drawRoundRect(46f,y,298f,y+170f,68f,68f,p)
            p.color = Color.WHITE
            p.textSize = 96f
            c.drawText("${i+1}P",172f,y+117f,p)
            // Skip the mutable balance digits between the two ends of the money strip.
            c.drawBitmap(art.getValue("coin"),null,RectF(304f,y,544f,y+170f),p)
            c.drawBitmap(art.getValue("coin"),Rect(18,0,20,16),RectF(544f,y,954f,y+170f),p)
            c.drawBitmap(art.getValue("unit"),Rect(8,0,24,16),RectF(954f,y,1194f,y+170f),p)
            c.drawText(v.getValue("gold$i").toString(),740f,y+117f,p)
        }
    }
}
