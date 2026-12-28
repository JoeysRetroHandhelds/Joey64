package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

internal object PitchSpeed {
    private fun ballpark(c:Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0..17) {
            p.color = if (i%2==0) 0xff095447.toInt() else 0xff106050.toInt()
            c.drawRect(-360f,i*60f,1600f,i*60f+60,p)
        }
        if (c.clipBounds.left <= -318) for (side in 0..1) {
            c.save()
            c.translate(if (side==0) -160f else 1400f,540f)
            c.rotate(45f)
            p.color = 0xffb47748.toInt()
            c.drawRoundRect(-96f,-96f,96f,96f,8f,8f,p)
            p.color = 0xff075245.toInt()
            c.drawRect(-67f,-67f,67f,67f,p)
            p.color = 0xfff6eee3.toInt()
            for (x in listOf(-80f,80f)) for (y in listOf(-80f,80f)) {
                c.drawRect(x-11,y-11,x+11,y+11,p)
            }
            c.restore()
        }
        p.color = 0xff031431.toInt()
        c.drawRoundRect(24f,56f,1216f,1024f,55f,55f,p)
        p.color = 0xff36b7be.toInt()
        c.drawRoundRect(36f,68f,1204f,1012f,45f,45f,p)
        p.shader = LinearGradient(0f,80f,0f,1000f,0xff104877.toInt(),0xff000928.toInt(),Shader.TileMode.CLAMP)
        c.drawRoundRect(48f,80f,1192f,1000f,36f,36f,p)
        p.shader = null
        for (y in listOf(121f,959f)) for (x in 0..28) {
            p.color = 0xff9adbd9.toInt()
            c.drawCircle(116f+x*36,y,7f,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        ballpark(c)
        c.drawBitmap(mark,null,RectF(80f,180f,1160f,900f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        // The HUD buffer is reused for the batter and inning between at-bats.
        val line = listOf("first","second","third","spaceM","mp","ph","endH","tail")
            .map { values.getValue(it).toChar() }.joinToString("").substringBefore('\u0000')
        val speed = line.removeSuffix(" MPH")
        if (line == speed || speed.length !in 2..3 || speed.any { it !in '0'..'9' } ||
            speed.toInt() > 120) return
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
        row("LAST PITCH",265f,7f)
        row(speed,540f,22f)
        row("MPH",813f,12f)
    }
}
