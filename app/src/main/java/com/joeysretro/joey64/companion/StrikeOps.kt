package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

internal object StrikeOps {
    private fun console(c:Canvas, title:Boolean = false) {
        c.drawColor(0xff0a100d.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (x in -370..1580 step 180) {
            p.shader = LinearGradient(0f,0f,0f,1080f,0xff39473c.toInt(),0xff17241c.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(x.toFloat(),0f,x+176f,1080f,p)
            p.shader = null
            if (title && x+88 in 0..1240) continue
            for (y in listOf(85f,500f,580f,995f)) {
                p.color = 0xff131713.toInt()
                c.drawCircle(x+88f,y,13f,p)
                p.color = 0xff788272.toInt()
                c.drawCircle(x+88f,y-2,9f,p)
                p.color = 0xff222c24.toInt()
                c.drawRect(x+81f,y-4,x+95f,y,p)
            }
        }
        for (y in listOf(20f,1032f)) {
            p.color = 0xff080c09.toInt()
            c.drawRect(-360f,y-6,1600f,y+34,p)
            p.color = 0xffe5ab3e.toInt()
            for (x in -380..1600 step 68) {
                c.save()
                c.clipRect(-360f,y,1600f,y+28)
                c.translate(x.toFloat(),y)
                c.rotate(35f)
                c.drawRect(0f,-40f,28f,65f,p)
                c.restore()
            }
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        console(c, title = true)
        c.drawBitmap(mark,null,RectF(0f,75f,1240f,1005f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        console(c)
        val p = Paint()
        for ((i,key) in listOf("guns","rockets").withIndex()) {
            val y = 310f+i*460f
            p.color = 0xff08120e.toInt()
            c.drawRoundRect(26f,y-209,1214f,y+209,24f,24f,p)
            p.color = 0xff98aa87.toInt()
            c.drawRoundRect(36f,y-199,1204f,y+199,16f,16f,p)
            p.color = 0xff07130f.toInt()
            c.drawRoundRect(41f,y-194,1199f,y+194,14f,14f,p)
            p.color = 0xffb19448.toInt()
            c.drawRect(502f,y-154,508f,y+154,p)
            c.drawBitmap(art.getValue(key),null,RectF(84f,y-57,464f,y+57),p)
            val text = values.getValue(key).toString()
            val scale = 35f
            var x = 854f-(text.sumOf { art.getValue(it.toString()).width+1 }-1)*scale/2
            for (digit in text) {
                val im = art.getValue(digit.toString())
                c.drawBitmap(im,null,RectF(x,y-105,x+im.width*scale,y+105),p)
                x += (im.width+1)*scale
            }
        }
    }
}
