package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** The lid carries the personal item. The tray reads the eight four-byte records in game order. */
internal object EvidenceCase {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x: Int, y: Int, w: Int, h: Int, color: Long, r: Int = 0) {
            p.color = color.toInt()
            c.drawRoundRect(x.toFloat(), y.toFloat(), (x+w).toFloat(), (y+h).toFloat(), r.toFloat(), r.toFloat(), p)
        }
        fun metal(x: Int, y: Int, w: Int, h: Int, r: Int) {
            p.shader = LinearGradient(0f,y.toFloat(),0f,(y+h).toFloat(),
                0xffb6c0c6.toInt(),0xff424a59.toInt(),Shader.TileMode.CLAMP)
            box(x,y,w,h,0xffffffff,r)
            p.shader = null
        }
        fun image(key: String, x: Float, y: Float, h: Float) {
            val b = art.getValue(key)
            val half = h * b.width / b.height / 2
            p.color = -1
            c.drawCenteredImage(b,null,x,y-h/2,2*half,h,p)
        }
        fun digits(value: Int, x: Float, y: Float, h: Float) {
            val text = value.toString()
            val step = h * .94f
            val digits = PageStrip(c,p)
            p.color = -1
            text.forEachIndexed { i, ch ->
                val b = art.getValue(ch.toString())
                val width = h * b.width / b.height
                digits.tile(b,i*step-width/2,y-h/2,width,h)
            }
            digits.draw(x)
        }
        fun shell(y: Int, h: Int) {
            box(16,y+8,1208,h,0xff03060a,45)
            metal(21,y,1198,h,42)
            box(29,y+7,1182,h-16,0xff1b2230,37)
            box(41,y+19,1158,h-40,0xff566072,31)
            box(46,y+24,1148,h-49,0xff202735,28)
            for (x in intArrayOf(57,1183)) for (cy in intArrayOf(y+34,y+h-36)) {
                p.color = 0xff080d14.toInt()
                c.drawCircle(x.toFloat(),cy.toFloat(),9f,p)
                box(x-5,cy-1,10,3,0xff889099)
            }
        }
        c.drawColor(0xff0c111b.toInt())
        for (j in 0..44) box(-350,j*25,1940,2,0xff141c28)
        shell(22,398)
        shell(433,545)
        for (x in intArrayOf(170,906)) {
            box(x-6,392,176,69,0xff101722,10)
            metal(x,398,164,55,7)
            box(x,414,164,7,0xff444b54)
            for (i in 1..3) box(x+41*i,398,3,54,0xff1b2130)
        }

        // The lines behind the reading come from the cartridge's condition display.
        box(81,69,227,304,0xff070a12,12)
        image("portrait"+values.getValue("hero"),194f,221f,280f)
        image("screen",620f,221f,252f)
        val hp = values.getValue("hp")
        digits(hp,620f,169f,88f)
        val color = when {
            hp <= 50 -> 0xffef4837
            hp <= 100 -> 0xfff5ac31
            else -> 0xff46e781
        }
        box(406,228,428,36,0xff020503,4)
        val amount = (420*hp/200).coerceIn(0,420)
        if (amount>0) box(410,232,amount,28,color)
        for (i in 1..19) box(409+i*21,232,2,28,0xff020503)
        box(922,110,244,222,0xff070a12,12)
        box(930,118,228,206,0xff08005a,8)
        image("case"+values.getValue("personal"),1044f,221f,168f)

        // Separate number wells leave the edges of the sprites unobstructed.
        repeat(8) { slot ->
            val x = 209 + (slot%4)*274
            val y = 485 + (slot/4)*230
            val id = values.getValue("slot$slot")
            box(x-126,y,252,211,0xff454f62,13)
            box(x-126,y,252,206,0xff070b16,13)
            box(x-118,y+9,236,190,if (id == 0) 0xff0f1524 else 0xff08005a,9)
            // Occupied wells stay blue even when the item art is unknown.
            if (id != 0 && "gear$id" in art) {
                val numbered = id != 1
                image("gear$id",x.toFloat(),y+if (numbered) 80f else 104f,if (numbered) 116f else 132f)
                if (numbered) digits(values.getValue("qty$slot"),x.toFloat(),y+167f,41f)
            }
        }
        for (x in intArrayOf(137,989)) {
            metal(x,945,114,66,10)
            box(x+12,952,90,39,0xff222a36,4)
            metal(x+19,956,76,30,3)
        }
        metal(416,958,408,102,25)
        box(452,953,336,71,0xff0c111b,12)
        box(469,1015,302,50,0xff2a323e,16)
        for (x in 488..752 step 12) box(x,1021,5,38,0xff121925,2)
    }
}
