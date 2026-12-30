package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object DirtSprint {
    private fun background(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        c.drawBitmap(art.getValue("@title/track"),null,RectF(-340f,0f,1580f,1080f),p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        background(c,art,p)
        c.drawBitmap(mark,null,RectF(159f,35f,1081f,459f),p)
        c.drawCenteredImage(art.getValue("@title/bike"),null,620f,478f,858f,584f,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        background(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(126f,92f,1114f,546f),p)
        p.color=0xff589fbf.toInt()
        c.drawRoundRect(40f,637f,1200f,989f,26f,26f,p)
        p.color=0xff081224.toInt()
        c.drawRoundRect(48f,645f,1192f,981f,20f,20f,p)
        // Keep the original clock face's fixed-width slots and centisecond precision.
        val sec=values.getValue("sec")
        val frac=values.getValue("frac")
        val digits=listOf(values.getValue("minute"),10,sec/10,sec%10,10,frac/10,frac%10)
        val slots=intArrayOf(182,318,454,620,756,892,1058)
        val row=PageStrip(c,p)
        for ((i,n) in digits.withIndex()) {
            val key=if (n==10) "t" else n.toString()
            val im=art.getValue("@padded/"+key)
            val half=im.width*8f
            row.tile(im,slots[i]-half,714f,half*2,220f)
        }
        row.draw(620f)
    }
}
