package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader

/** Front and back nine. A blank cell means the hole has not yet been scored. */
internal object GreenBoard {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val pixel = Paint()
        fun rect(x: Int, y: Int, w: Int, h: Int, color: Long, r: Int = 0) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun dot(x: Int, y: Int, r: Int, color: Long) {
            p.color = color.toInt()
            c.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),p)
        }
        fun image(key: String, x: Int, y: Int, h: Float) {
            val b = art.getValue(key)
            val half = h*b.width/b.height/2
            p.color = -1
            c.drawCenteredImage(b,null,x.toFloat(),y-h/2,half*2,h,p)
        }
        val strip = PageStrip(c,pixel)
        fun write(text: String, x: Int, y: Int, h: Int) {
            val gap = if (text.first().isDigit()) h/6 else 6
            var left = 0f
            for (ch in text) {
                val b = art.getValue(ch.toString())
                val w = b.width*h.toFloat()/b.height
                strip.tile(b,left,y-h/2f,w,h.toFloat())
                left += w+gap
            }
            strip.draw(x.toFloat())
        }
        val hole = values.getValue("hole")
        val hits = values.getValue("strokes")
        val showPars = values["course"] == values["activeCourse"] &&
            values.getValue("par") == values["par$hole"]
        p.shader = LinearGradient(0f,0f,0f,320f,0xff259ce5.toInt(),0xffd4f8ff.toInt(),Shader.TileMode.CLAMP)
        rect(-360,0,1960,1080,0xffffffff)
        p.shader = null
        for (x in -340..1650 step 156) {
            val y = 294 + (x*x/800 % 55)
            dot(x,y,127,0xff277b44)
            dot(x-14,y-14,105,0xff60b82e)
            dot(x-41,y-49,48,0xff92d73d)
        }
        rect(-360,380,1960,700,0xff68b735)
        for (i in 0..5) rect(-360,394+i*124,1960,62,0xff7dc63a)
        for (x in intArrayOf(108,1068)) {
            rect(x,334,64,746,0xff65321a)
            rect(x+9,335,43,745,0xffad7036)
        }

        // Flag and current golfer sit above the cartridge chalkboard.
        rect(91,42,20,323,0xff583521,6)
        rect(95,42,8,322,0xfffff6cc,4)
        dot(101,40,21,0xffa6651a)
        dot(99,36,16,0xffffdd48)
        val cloth = Path().apply {
            moveTo(110f,62f)
            cubicTo(220f,28f,270f,91f,408f,51f)
            lineTo(408f,221f)
            cubicTo(283f,260f,230f,198f,110f,232f)
            close()
        }
        p.color = 0xffc71928.toInt()
        c.drawPath(cloth,p)
        write((hole+1).toString(),259,144,110)
        // The first four letters of the name the game holds pick the golfer's own picture.
        val golfer = "player" + (values["golfer"]?.toUInt() ?: 0u)
        if (golfer in art) {
            rect(451,39,296,237,0xff552c10,27)
            rect(458,46,282,221,0xffffd54b,22)
            rect(468,56,262,201,0xff225e50,18)
            image(golfer,599,156,172f)
        }
        rect(786,61,393,200,0xff553519,24)
        rect(794,68,377,181,0xff12493b,18)
        rect(982,87,3,141,0xff668d62)
        write("PAR",888,111,36)
        write("HITS",1078,111,36)
        write(values.getValue("par").toString(),888,188,79)
        write(hits.toString(),1078,188,79)

        image("slate",620,673,688f)
        for (half in 0..1) {
            val top = 409 + half*262
            rect(57,top-10,1126,254,0xd006382d,13)
            for (i in 0..2) {
                val cy = top+33+84*i
                write(listOf("HOLE","PAR","HITS")[i],156,cy,36)
                if (i<2) rect(72,cy+41,1096,2,0xff69926b)
            }
            for (col in 0..8) {
                val index = half*9 + col
                val cx = 311 + col*101
                rect(cx-51,top,2,235,0xff69926b)
                if (index==hole) rect(cx-45,top-3,90,240,0xffa82120,9)
                write((index+1).toString(),cx,top+33,48)
                if (showPars)
                    write(values.getValue("par$index").toString(),cx,top+117,48)
                if (index<=hole) {
                    val count = if (index==hole) hits else values.getValue("score$index")
                    write(count.toString(),cx,top+201,48)
                }
            }
        }
    }
}
