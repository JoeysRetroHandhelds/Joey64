package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object CampaignChart {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val edge = c.clipBounds
        val brown = 0xff47281b.toInt()
        val bronze = 0xff985628.toInt()
        val gold = 0xffedbc5b.toInt()
        val light = 0xffffeeac.toInt()
        fun box(l: Float, t: Float, r: Float, b: Float, color: Int) {
            ink.color = color
            c.drawRect(l,t,r,b,ink)
        }
        fun bead(x: Float, y: Float, radius: Float, color: Int) {
            ink.color = color
            c.drawCircle(x,y,radius,ink)
        }
        for (i in 0..7) {
            val y = 135f*i
            box(edge.left.toFloat(),y,edge.right.toFloat(),y+136,brown)
            box(edge.left.toFloat(),y+4,edge.right.toFloat(),y+131,if (i%2==0) 0xff63311e.toInt() else 0xff723c24.toInt())
            box(edge.left.toFloat(),y+6,edge.right.toFloat(),y+10,bronze)
        }
        box(74f,54f,1176f,1044f,brown)
        box(74f,42f,1166f,1038f,bronze)
        box(74f,49f,1166f,1031f,0xffe6bd78.toInt())
        box(121f,70f,1119f,1010f,brown)
        box(125f,74f,1115f,1006f,light)
        box(133f,82f,1107f,998f,brown)
        // Keep the original 256 by 240 terrain and fort coordinates in the same projection.
        c.drawBitmap(art.getValue("terrain"),null,RectF(140f,90f,1100f,990f),ink)
        for (i in 0 until 32) {
            val x = 140f+30*i
            val color = if (i%2==0) brown else gold
            box(x,75f,x+30,82f,color)
            box(x,998f,x+30,1005f,color)
            if (i<30) {
                val y = 90f+30*i
                box(126f,y,133f,y+30,color)
                box(1107f,y,1114f,y+30,color)
            }
        }
        for (x in floatArrayOf(74f,1166f)) {
            for (y in floatArrayOf(56f,1024f)) {
                bead(x,y,39f,brown)
                bead(x,y,33f,gold)
                bead(x,y,26f,bronze)
            }
            box(x-35,58f,x+35,1022f,brown)
            box(x-30,58f,x+30,1022f,bronze)
            box(x-25,58f,x+19,1022f,0xffcf9455.toInt())
            box(x-21,58f,x+8,1022f,0xffefc279.toInt())
            box(x-16,58f,x-5,1022f,light)
            for (y in floatArrayOf(73f,1007f)) {
                box(x-39,y-20,x+39,y+20,brown)
                box(x-35,y-15,x+35,y+15,bronze)
                box(x-29,y-15,x+16,y+15,gold)
                box(x-20,y-15,x-7,y+15,light)
            }
        }
        fun fort(x: Float, y: Float, key: String) {
            box(x-32,y-32,x+32,y+32,brown)
            box(x-29,y-29,x+29,y+29,light)
            c.drawBitmap(art.getValue(key),null,RectF(x-27,y-27,x+27,y+27),ink)
        }
        fort(965f,291f,"base2")
        fort(332f,872f,"base5")
        val x = 564.76f + Float.fromBits(values.getValue("px"))*43.1726f
        val y = 553.33f + Float.fromBits(values.getValue("pz"))*43.1703f
        // The camera rests directly over either fort. Leave its centre open.
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 14f
        bead(x,y,56f,brown)
        ink.strokeWidth = 7f
        bead(x,y,56f,light)
        ink.style = Paint.Style.FILL
        for (i in 0..3) {
            val dx = floatArrayOf(1f,0f,-1f,0f)[i]
            val dy = floatArrayOf(0f,1f,0f,-1f)[i]
            fun tip(a: Float, b: Float, w: Float, color: Int) {
                val path = Path().apply {
                    moveTo(x+dx*a,y+dy*a)
                    lineTo(x+dx*b-dy*w,y+dy*b+dx*w)
                    lineTo(x+dx*b+dy*w,y+dy*b-dx*w)
                    close()
                }
                ink.color = color
                c.drawPath(path,ink)
            }
            tip(47f,82f,20f,brown)
            tip(55f,77f,12f,gold)
        }
    }
}
