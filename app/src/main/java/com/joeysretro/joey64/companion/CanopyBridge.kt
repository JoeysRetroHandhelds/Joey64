package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object CanopyBridge {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val dark = 0xff132314.toInt()
        val moss = 0xff416421.toInt()
        val bark = 0xff512c15.toInt()
        val cane = 0xffb6732f.toInt()
        val sun = 0xffffc954.toInt()
        fun box(x: Int, y: Int, w: Int, h: Int, r: Int, color: Int) {
            p.color = color
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        fun line(x: Int, y: Int, a: Int, b: Int, width: Int, color: Int) {
            p.color = color
            p.strokeWidth = width.toFloat()
            c.drawLine(x.toFloat(),y.toFloat(),a.toFloat(),b.toFloat(),p)
        }
        fun leaf(x: Float, y: Float, dx: Float, dy: Float, color: Int) {
            val shape = Path().apply {
                moveTo(x,y)
                cubicTo(x+dx*.45f,y-dy*.4f,x+dx*.98f,y+dy*.25f,x+dx,y+dy)
                cubicTo(x+dx*.74f,y+dy*.62f,x+dx*.12f,y+dy*1.12f,x,y)
                close()
            }
            p.color = color
            c.drawPath(shape,p)
        }
        val b = c.clipBounds
        box(b.left,0,b.right-b.left,1080,0,0xffb9c34d.toInt())
        for (i in -6..6) {
            val x = 620+i*210
            val y = 190+(i*i*53)%320
            line(x,y,x+130,1080,88,0xff859b39.toInt())
            for (j in 0..4) {
                val side = if ((j+i)%2==0) 1f else -1f
                leaf(x+18f*j,y+140f*j,side*320,220f,if (j<2) 0xff728e31.toInt() else moss)
            }
        }
        for (i in -8..8) {
            leaf(620+i*159f,-65f,if (i<0) 184f else -184f,154f+(i*i*19)%58,0xff264521.toInt())
            leaf(620+i*159f,1120f,if (i<0) 206f else -206f,-226f,dark)
        }
        for (x in intArrayOf(340,900)) {
            for (side in intArrayOf(-1,1)) {
                val anchor = x+side*224
                line(anchor,-12,anchor,696,34,bark)
                line(anchor,-12,anchor,696,20,cane)
                line(anchor-4,-12,anchor-4,696,5,sun)
                for (j in 0..8) line(anchor-12,28+j*76,anchor+12,16+j*76,6,bark)
            }
            for (side in intArrayOf(-1,1)) {
                leaf(x.toFloat(),433f,side*193f,-277f,dark)
                leaf(x.toFloat(),433f,side*188f,-254f,moss)
                leaf(x.toFloat(),427f,side*198f,-122f,dark)
            }
            box(x-253,645,506,85,27,bark)
            box(x-246,655,492,43,18,cane)
            box(x-231,660,462,9,4,sun)
            for (side in intArrayOf(-1,1)) {
                for (j in -1..1) line(x+side*220+j*13-8,640,x+side*220+j*13+8,733,10,0xffdcb45a.toInt())
            }
        }
        box(68,806,1104,162,80,bark)
        box(81,818,1078,138,69,cane)
        box(94,831,1052,112,56,dark)
        // The animated HUD catches up after damage. Clip the vine to the actual health.
        val end = 140f + 960f*values.getValue("health")/288f
        val clip = Path().apply {
            moveTo(140f,842f)
            lineTo(end,842f)
            lineTo(end,932f)
            lineTo(140f,932f)
            close()
        }
        c.save()
        c.clipPath(clip)
        c.drawBitmap(art.getValue("rope"),null,RectF(140f,844f,1100f,998f),p)
        c.restore()
    }
}
