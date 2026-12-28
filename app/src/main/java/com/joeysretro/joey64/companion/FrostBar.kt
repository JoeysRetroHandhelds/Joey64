package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

internal object FrostBar {
    private fun ice(c:Canvas) {
        c.drawColor(0xff080000.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (side in 0..1) {
            c.save()
            if (side==1) {
                c.translate(1240f,1080f)
                c.rotate(180f)
            }
            p.shader = LinearGradient(0f,0f,0f,300f,0xff0f4169.toInt(),0xff080000.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(-360f,0f,1600f,300f,p)
            for (i in -5..19) {
                val x = i*84f
                val tip = 112f+(i+5)*61%147
                for (face in 0..1) {
                    p.shader = LinearGradient(x,0f,x+30f,tip,
                        if (face==0) 0xff0e375a.toInt() else 0xff3081a9.toInt(),
                        if (face==0) 0xff336189.toInt() else 0xffb5e4ef.toInt(),Shader.TileMode.CLAMP)
                    c.drawPath(Path().apply {
                        moveTo(x+42f,0f)
                        lineTo(x+84f*face,0f)
                        lineTo(x+48f,tip)
                        close()
                    },p)
                }
            }
            c.restore()
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        ice(c)
        c.save()
        c.clipRect(0f,310f,1240f,770f)
        c.drawBitmap(mark,null,RectF(0f,122f,1240f,1052f),Paint(Paint.FILTER_BITMAP_FLAG))
        c.restore()
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        ice(c)
        val p = Paint()
        // The HUD layers its lives digit over the empty left half of the medal.
        fun tile(key:String,x:Int,y:Int) {
            val im = art.getValue(key)
            val l = 80f+x*8
            val t = 414f+y*18
            c.drawBitmap(im,null,RectF(l,t,l+im.width*8,t+im.height*18),p)
        }
        tile("medal",0,0)
        val count = art.getValue(values.getValue("counter").toString())
        val width = count.width*4.8f
        c.drawBitmap(count,null,RectF(163f-width,470f,163f+width,626f),p)
        tile("cap",31,3)
        for (i in 0..7) tile("rail",43+i*10,3)
        tile("end",123,3)
        val health = values.getValue("hp")
        val red = (255-256*health/200).coerceAtLeast(0)
        val tint = 0xff000000.toInt() or (red shl 16) or (health shl 8) or health
        val end = 344f + (health/2)*8
        p.color = tint
        c.drawRect(344f,542f,end,562f,p)
        p.shader = LinearGradient(0f,504f,0f,552f,0xff061620.toInt(),
            tint,Shader.TileMode.CLAMP)
        c.drawRect(344f,504f,end,552f,p)
        p.shader = LinearGradient(0f,552f,0f,576f,
            tint,0xff061620.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(344f,552f,end,576f,p)
    }
}
