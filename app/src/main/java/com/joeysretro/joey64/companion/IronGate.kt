package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

internal object IronGate {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val black = 0xff0c0b13.toInt()
        val steel = 0xff434e62.toInt()
        val edge = 0xff97a5b0.toInt()
        val fire = 0xffe56f19.toInt()
        fun slab(x: Int, y: Int, w: Int, h: Int, color: Int) {
            p.color = color
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),p)
        }
        fun plate(x: Int, y: Int, w: Int, h: Int, cut: Int, color: Int) {
            val l = x.toFloat()
            val t = y.toFloat()
            val r = l+w
            val b = t+h
            val shape = Path().apply {
                moveTo(l+cut,t)
                lineTo(r-cut,t)
                lineTo(r,t+cut)
                lineTo(r,b-cut)
                lineTo(r-cut,b)
                lineTo(l+cut,b)
                lineTo(l,b-cut)
                lineTo(l,t+cut)
                close()
            }
            p.color = color
            c.drawPath(shape,p)
        }
        val bounds = c.clipBounds
        for (i in 0..8) {
            slab(bounds.left,i*120,bounds.right-bounds.left,120,black)
            for (j in -5..5) {
                val x = 620+j*260-(i%2)*130
                slab(x,i*120+4,254,112,0xff42212a.toInt())
                slab(x,i*120+4,254,7,0xff603033.toInt())
            }
        }
        for (i in -8..8) {
            val x = 620+i*140
            slab(x-26,0,52,1080,black)
            slab(x-18,0,36,1080,steel)
            slab(x-15,0,6,1080,edge)
        }
        for (y in intArrayOf(148,932)) {
            plate(72,y-105,1096,210,55,black)
            plate(86,y-91,1068,182,46,steel)
            plate(94,y-83,1052,166,42,0xff171a27.toInt())
            for (x in intArrayOf(150,1090)) {
                p.color = black
                c.drawCircle(x.toFloat(),y.toFloat(),24f,p)
                p.color = edge
                c.drawCircle(x.toFloat(),y.toFloat(),15f,p)
            }
        }
        fun blade(y: Int, amount: Int, right: Boolean) {
            c.save()
            if (right) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            plate(58,y-64,1124,128,56,black)
            plate(69,y-56,1102,112,51,edge)
            plate(82,y-46,1076,92,42,steel)
            slab(125,y-32,990,64,black)
            // Opposing fills track the two rendered 175-unit HUD spans.
            val w = amount*990f/175f
            p.color = 0xff2057ef.toInt()
            c.drawRect(125f,y-32f,125+w,y+32f,p)
            p.color = 0xff61c8ff.toInt()
            c.drawRect(125f,y-32f,125+w,y-19f,p)
            c.restore()
        }
        blade(333,values.getValue("kaiBar"),false)
        blade(747,values.getValue("scorpionBar"),true)
        slab(bounds.left,499,bounds.right-bounds.left,82,black)
        slab(bounds.left,512,bounds.right-bounds.left,56,steel)
        slab(bounds.left,519,bounds.right-bounds.left,7,edge)
        for (i in -8..8) {
            p.color = black
            c.drawCircle(620f+i*140,540f,12f,p)
        }
        plate(382,411,476,258,63,black)
        plate(394,423,452,234,56,fire)
        plate(404,433,432,214,50,0xff2c1316.toInt())
    }
}
