package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

internal object DiamondSpeed {
    private fun ballpark(c:Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f,0f,0f,430f,0xff35568d.toInt(),0xffb3d1ee.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-360f,0f,1600f,430f,p)
        p.shader = null
        for (i in 0..10) {
            val y = 379f+22*i
            p.color = 0xff551921.toInt()
            c.drawRect(-360f,y,1600f,y+22f,p)
            p.color = 0xffb4362f.toInt()
            for (x in -370..1600 step 35) c.drawRoundRect(x.toFloat(),y+1,x+31f,y+19,4f,4f,p)
        }
        p.color = 0xff0a4f56.toInt()
        c.drawRect(-360f,620f,1600f,885f,p)
        p.color = 0xff30858a.toInt()
        for (x in -350..1600 step 108) c.drawRect(x.toFloat(),622f,x+4f,883f,p)
        p.color = 0xffffc645.toInt()
        c.drawRect(-360f,615f,1600f,627f,p)
        p.color = 0xffb7774d.toInt()
        c.drawRect(-360f,885f,1600f,921f,p)
        for (i in 0..3) {
            p.color = if (i%2==0) 0xff19755b.toInt() else 0xff1e8465.toInt()
            c.drawRect(-360f,921f+i*40f,1600f,961f+i*40f,p)
        }
        p.color = 0xff031431.toInt()
        c.drawRoundRect(24f,56f,1216f,1024f,55f,55f,p)
        p.color = 0xffd89e39.toInt()
        c.drawRoundRect(36f,68f,1204f,1012f,45f,45f,p)
        p.shader = LinearGradient(0f,80f,0f,1000f,0xff453c37.toInt(),0xff191513.toInt(),Shader.TileMode.CLAMP)
        c.drawRoundRect(48f,80f,1192f,1000f,36f,36f,p)
        p.shader = null
        for (y in listOf(121f,959f)) for (x in 0..28) {
            p.color = 0xffffc356.toInt()
            c.drawCircle(116f+x*36,y,7f,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        ballpark(c)
        c.drawBitmap(mark,null,RectF(134f,162f,1106f,918f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        // The game formats the last pitch as "%3d MPH". The initial 999 fails the profile guard.
        val prefix = values.getValue("hundreds").toChar()
        if (prefix != ' ' && prefix != '1') return
        val speed = "$prefix${values.getValue("tens").toChar()}${values.getValue("ones").toChar()}".trimStart()
        if (speed.toInt() !in 10..120) return
        ballpark(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun row(text:String,cy:Float,scale:Float) {
            fun advance(ch:Char) = if (ch==' ') 6 else art.getValue(ch.toString()).width+2
            var x = 620f-(text.sumOf { advance(it) }-2)*scale/2
            for (ch in text) {
                if (ch!=' ') {
                    val im = art.getValue("@padded/"+ch)
                    c.drawBitmap(im,null,RectF(x-scale,cy-6*scale,x+(im.width-1)*scale,cy+6*scale),p)
                }
                x += advance(ch)*scale
            }
        }
        row("LAST PITCH",265f,9f)
        row(speed,540f,24f)
        row("MPH",824f,12f)
    }
}
