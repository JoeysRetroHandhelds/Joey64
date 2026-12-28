package com.joeysretro.joey64.companion

import android.graphics.*

internal object BlitzField {
    private const val red = 0xffce283b.toInt()
    private const val blue = 0xff0078ab.toInt()
    private const val dark = 0xff050917.toInt()
    private const val silver = 0xffabc0da.toInt()

    private fun stadium(c: Canvas,p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff283752.toInt(),dark,Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (s in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,540f)
            c.scale(s,1f)
            for (i in 0..13) {
                val u = 435f+i*40
                p.color = if (s<0) 0xff67132d.toInt() else 0xff044172.toInt()
                c.drawRect(u,-540f,u+31f,540f,p)
                for (j in -13..13) {
                    p.color = if ((i+j)%2==0) silver else 0xff48546d.toInt()
                    c.drawCircle(u+15f,j*40f,6f,p)
                }
            }
            c.restore()
        }
    }

    private fun casing(c: Canvas,p: Paint,y: Float,width: Float,height: Float) {
        for ((inset,colour) in listOf(0f to dark,7f to silver,13f to 0xff52647d.toInt(),22f to dark)) {
            val a = 620f-width/2+inset
            val b = y-height/2+inset
            val d = 2*y-b
            p.color = colour
            c.drawPath(Path().apply {
                moveTo(a+28f,b)
                lineTo(1240f-a-28f,b)
                lineTo(1240f-a,b+28f)
                lineTo(1240f-a,d-28f)
                lineTo(1240f-a-28f,d)
                lineTo(a+28f,d)
                lineTo(a,d-28f)
                lineTo(a,b+28f)
                close()
            },p)
        }
    }

    fun title(c: Canvas,mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        stadium(c,p)
        casing(c,p,540f,1240f,950f)
        p.color = Color.WHITE
        // The 512 by 256 image fills a 4:3 television in the game.
        c.drawBitmap(mark,null,RectF(40f,105f,1200f,975f),p)
        for (y in listOf(31f,1049f)) for (i in -14..14) {
            val x = 620f+40*i
            p.color = 0xff6c99ca.toInt()
            c.drawCircle(x,y,14f,p)
            p.color = Color.WHITE
            c.drawCircle(x,y,9f,p)
        }
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        stadium(c,p)
        casing(c,p,147f,1228f,246f)
        casing(c,p,953f,1228f,212f)
        for (s in listOf(-1,1)) {
            p.color = if (s<0) red else blue
            val x = 620f+340f*s
            for (y in listOf(63f,231f)) c.drawRect(x-212f,y-5f,x+212f,y+5f,p)
            p.color = silver
            val rule = 620f+s*216f
            c.drawRect(rule-2f,899f,rule+2f,1007f,p)
        }

        // 936 by 416 game units between the boundaries. Keep space for a player out of bounds.
        p.color = 0xff072c2c.toInt()
        c.drawRect(-340f,289f,1580f,829f,p)
        p.color = silver
        for (y in listOf(289f,825f)) c.drawRect(-340f,y,1580f,y+4f,p)
        val scale = 1.08f
        val strip = 78f*scale
        val top = 559f-208f*scale
        val bottom = 559f+208f*scale
        for (i in 0..11) {
            val x = 620f+(i-6)*strip
            p.color = when(i) {
                0 -> 0xff8c172e.toInt()
                11 -> 0xff0b548b.toInt()
                else -> if (i%2==0) 0xff126442.toInt() else 0xff165639.toInt()
            }
            c.drawRect(x,top,x+strip+1f,bottom,p)
        }
        p.color = 0xffc7e8d9.toInt()
        for (i in -6..6) {
            val x = 620f+i*strip
            c.drawRect(x-1.5f,top,x+1.5f,bottom,p)
        }
        for (s in listOf(-1,1)) {
            val edge = 559f+s*208f*scale
            c.drawRect(620f-6*strip,edge-3f,620f+6*strip,edge+3f,p)
            for (i in -49..49) {
                val x = 620f+i*strip/10
                val y = 559f+s*69f
                c.drawRect(x-1f,y-5f,x+1f,y+5f,p)
                c.drawRect(x-1f,edge-s*14f-5f,x+1f,edge-s*14f+5f,p)
            }
        }
        val carrier = values.getValue("carrier")
        // Place the carrier first. Fan out crowded markers and point back to each player.
        val xs = FloatArray(14) { 620f+Float.fromBits(values.getValue("x$it"))*scale }
        val ys = FloatArray(14) { (559f+Float.fromBits(values.getValue("z$it"))*scale).coerceIn(299f,819f) }
        val left = xs.copyOf()
        val topY = ys.copyOf()
        val placed = mutableListOf<Int>()
        fun place(i: Int) {
            val radius = if (i==carrier) 25f else 16f
            var best = Float.MAX_VALUE
            for (ring in 0..14) {
                val steps = if (ring==0) 1 else ring*12
                for (j in 0 until steps) {
                    val angle = j*2*Math.PI/steps
                    val x = (xs[i]+ring*17*kotlin.math.cos(angle).toFloat()).coerceIn(40f,1200f)
                    val y = (ys[i]+ring*17*kotlin.math.sin(angle).toFloat()).coerceIn(295f+radius,823f-radius)
                    val dx = x-xs[i]
                    val dy = y-ys[i]
                    if (dx*dx+dy*dy>=best) continue
                    if (placed.any { k ->
                        val d = radius + (if (k==carrier) 25f else 16f) + 2f
                        val u = left[k]-x
                        val v = topY[k]-y
                        u*u+v*v<d*d
                    }) continue
                    best = dx*dx+dy*dy
                    left[i] = x
                    topY[i] = y
                }
                if (best<Float.MAX_VALUE) break
            }
            placed.add(i)
            if (best>0f) {
                p.color = Color.WHITE
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f
                c.drawPath(Path().apply { moveTo(xs[i],ys[i]); lineTo(left[i],topY[i]) },p)
                p.style = Paint.Style.FILL
                c.drawCircle(xs[i],ys[i],3f,p)
            }
        }
        if (carrier in 0..13) place(carrier)
        for (i in 0..13) if (i!=carrier) place(i)
        fun player(i: Int) {
            val x = left[i]
            val y = topY[i]
            if (i==carrier) {
                p.color = dark
                c.drawCircle(x,y,25f,p)
                p.color = 0xffffce25.toInt()
                c.drawCircle(x,y,22f,p)
            }
            p.color = dark
            c.drawCircle(x,y,16f,p)
            p.color = Color.WHITE
            c.drawCircle(x,y,13.5f,p)
            p.color = if (i<7) red else blue
            c.drawCircle(x,y,11f,p)
        }
        for (i in 0..13) if (i!=carrier) player(i)
        if (carrier in 0..13) player(carrier)
    }
}

