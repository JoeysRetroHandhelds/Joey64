package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** The vertical vehicle meter is a clipped 42-row strip inside a 16x49 housing. */
internal object SalvageGauge {
    private fun panel(c:Canvas,title:Boolean) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun plate(x:Int,y:Int,r:Int,b:Int,corner:Int,a:Long,z:Long) {
            p.shader = LinearGradient(0f,y.toFloat(),0f,b.toFloat(),a.toInt(),z.toInt(),Shader.TileMode.CLAMP)
            c.drawRoundRect(x.toFloat(),y.toFloat(),r.toFloat(),b.toFloat(),corner.toFloat(),corner.toFloat(),p)
        }
        c.drawColor(0xff120f14.toInt())
        for (i in 0..23) {
            val y = i*46
            plate(-360,y,1600,y+40,8,0xff4c3936,0xff201a22)
        }
        if (!title) for (side in 0..1) {
            c.save()
            if (side==1) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            plate(48,76,322,1004,50,0xff161519,0xff08080a)
            plate(55,83,315,997,44,0xffdbb489,0xff563936)
            plate(63,91,307,989,38,0xffa24b23,0xff522539)
            for (i in 0..10) {
                val y = 184+66*i
                plate(87,y,283,y+51,13,0xff2b1111,0xffdc6833)
                plate(91,y+4,279,y+45,10,0xff100e10,0xff342124)
                plate(96,y+26,274,y+44,8,0xffde793a,0xff783324)
            }
            for (x in listOf(114,256)) for (y in listOf(137,943)) {
                plate(x-23,y-23,x+23,y+23,23,0xff402425,0xffba7950)
                plate(x-17,y-17,x+17,y+17,17,0xffeee0c9,0xff584c50)
                plate(x-12,y-3,x+12,y+3,3,0xff262124,0xff403231)
            }
            c.restore()
        }
        val left = if (title) 46 else 369
        plate(left,24,1240-left,1056,76,0xff09080c,0xff080609)
        plate(left+6,30,1234-left,1050,69,0xfff69748,0xff903218)
        plate(left+15,39,1225-left,1041,60,0xff604748,0xff322636)
        val backing = if (title) 0xff010101 else 0xff000000
        plate(left+25,49,1215-left,1031,52,backing,backing)
    }

    fun title(c:Canvas,mark:Bitmap) {
        panel(c,true)
        c.drawBitmap(mark,null,RectF(100f,140f,1140f,940f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        panel(c,false)
        val p = Paint()
        c.drawBitmap(art.getValue("case"),null,RectF(476f,99f,764f,981f),p)
        // Texture T has five fractional bits. The HUD starts four rows below the housing.
        val top = 171f + 18f*(values.getValue("skip") shr 5)
        c.save()
        c.clipRect(548f,top,692f,927f)
        c.drawBitmap(art.getValue("bar"),null,RectF(548f,171f,692f,927f),p)
        c.restore()
    }
}
