package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object SunsetHighway {
    fun title(c: Canvas, mark: Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        val half = minOf(727f,620f-edges.left)
        c.drawBitmap(mark,null,RectF(620-half,0f,620+half,1080f),ink)
        // A two-row finish stripe fills the cartridge's empty prompt panel.
        val unit = half/148
        val stripe = Path().apply {
            moveTo(620-84*unit,522f)
            lineTo(620+98*unit,522f)
            lineTo(620+84*unit,655f)
            lineTo(620-98*unit,655f)
            close()
        }
        c.save()
        c.clipPath(stripe)
        ink.color = 0xffffce21.toInt()
        c.drawRect(620-half,520f,620+half,657f,ink)
        for (j in 0..1) for (i in -8..7) {
            val x = 620+i*13*unit
            val y = 533f+j*56
            ink.color = if ((i+j)%2==0) 0xff161624.toInt() else 0xffeeeeee.toInt()
            c.drawRect(x,y,x+13*unit+1,y+56,ink)
        }
        c.restore()
        if (half==727f) {
            for (side in intArrayOf(-1,1)) {
                val x = 620f+side*half
                for (i in 0..14) for (j in 0..4) {
                    val u = x+side*(j*72+36)
                    ink.color = if ((i+j)%2==0) 0xff191925.toInt() else 0xffdddddf.toInt()
                    c.drawRect(u-36,i*72f,u+36,i*72f+72,ink)
                }
                ink.color = 0xffffce21.toInt()
                c.drawRect(x-5,0f,x+5,1080f,ink)
            }
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x: Float,y: Float,w: Float,h: Float,r: Float,color: Long) {
            ink.color = color.toInt()
            c.drawRoundRect(x-w/2,y,x+w/2,y+h,r,r,ink)
        }
        fun line(x: Float,y: Float,u: Float,v: Float,w: Float,color: Long) {
            ink.color = color.toInt()
            ink.strokeWidth = w
            c.drawLine(x,y,u,v,ink)
        }
        val width = (c.clipBounds.right-c.clipBounds.left).toFloat()
        box(620f,0f,width,1080f,0f,0xff472348)
        for (i in 0..158) {
            val col = 0xff000000.toInt() or ((94+i) shl 16) or ((42+i/2) shl 8) or (114-i/4)
            ink.color = col
            c.drawRect(620-width/2,i*5f,620+width/2,i*5f+6,ink)
        }
        ink.color = 0xffffdc75.toInt()
        c.drawCircle(390f,692f,181f,ink)
        for (i in 0..5) box(390f,628f+29*i,370f,3f+2*i,0f,0xffef7651)
        for (i in -13..13) {
            val h = 35+(i*i*43+17*i)%94
            box(400f+i*78,820f-h,84f,h.toFloat(),0f,0xff48254a)
        }
        box(620f,810f,width,270f,0f,0xff48254a)
        val road = Path().apply {
            moveTo(361f,809f)
            lineTo(430f,809f)
            lineTo(1016f,1080f)
            lineTo(-230f,1080f)
            close()
        }
        ink.color = 0xff26213a.toInt()
        c.drawPath(road,ink)
        line(361f,809f,-230f,1080f,8f,0xffffb78d)
        line(430f,809f,1016f,1080f,8f,0xffffb78d)
        for (i in 0..4) {
            val y = 818f+(1 shl i)*10
            box(395f,y,5f+i*4,(1 shl i)*6f,0f,0xffffda88)
        }
        for (side in intArrayOf(-1,1)) {
            val x = 380f+side*211
            line(x,828f,x-side*33,558f,21f,0xff301b40)
            for (j in -3..3) {
                val u = x-side*33
                val v = 495f+16*j*j
                val leaf = Path().apply {
                    moveTo(u,559f)
                    quadTo(u+j*35,389f+j*j*16,u+j*37,v)
                    quadTo(u+j*36,454f+j*j*13,u,566f)
                    close()
                }
                ink.color = 0xff301b40.toInt()
                c.drawPath(leaf,ink)
            }
        }
        for (x in intArrayOf(48,1149)) {
            box(x.toFloat(),300f,26f,551f,0f,0xff372e43)
            box(x-5f,300f,7f,551f,0f,0xffb18a84)
        }
        for (y in intArrayOf(147,265)) box(620f,y.toFloat(),1200f,24f,0f,0xff38233a)
        for (i in 0..1) {
            val x = if (i==0) 284f else 865f
            val w = if (i==0) 474f else 654f
            box(x,57f,w,342f,30f,0xff312237)
            box(x,49f,w-8,331f,27f,0xffeeefdb)
            box(x,58f,w-26,313f,20f,0xff075646)
            box(x,176f,w-70,161f,14f,0xff091220)
        }
        box(916f,872f,44f,220f,0f,0xff554b5d)
        box(909f,872f,16f,220f,0f,0xffafa3ab)
        box(916f,510f,522f,421f,35f,0xff171931)
        box(916f,519f,504f,400f,28f,0xffefeeee)
        box(916f,531f,480f,376f,20f,0xff161822)
        box(916f,543f,456f,352f,14f,0xffb5ae9f)
        box(916f,568f,420f,174f,9f,0xff040b0b)
        // Isolate the dark strokes from the tiny shaded HUD plates before scaling.
        fun label(key: String, center: Float, top: Float, unit: Float, color: Long) {
            val plate = art.getValue(key)
            val speed = key == "mph"
            val total = key == "total"
            val gap = if (total) 5 else 0
            fun marked(x: Int,y: Int) =
                (plate.getPixel(x,y) ushr 16 and 255) < (if (speed) 100 else 32)
            fun column(x: Int): Int {
                val space = when {
                    !total -> 0
                    x >= 17 -> gap
                    x >= 10 -> 3
                    x >= 7 -> 2
                    x >= 4 -> 1
                    else -> 0
                }
                return x + space
            }
            val columns = 1 until plate.width-1
            val rows = 1 until plate.height-1
            fun visible(x: Int) = rows.any { marked(x,it) }
            val first = columns.firstOrNull(::visible) ?: return
            val last = columns.last(::visible)
            val left = center - (column(first)+column(last)+1)*unit/2
            ink.color = color.toInt()
            for (y in rows) for (x in columns) {
                if (!marked(x,y)) continue
                val u = left + column(x) * unit
                val v = top + (y-1) * unit
                c.drawRect(u,v,u+unit+0.5f,v+unit+0.5f,ink)
            }
        }
        label("time",284f,81f,12f,0xffeeefdb)
        label("total",865f,81f,12f,0xffeeefdb)
        label("mph",916f,764f,12f,0xff161822)
        // All three signs use the large countdown font, including elapsed hundredths.
        val row = PageStrip(c,ink)
        for (i in 0..2) {
            val x = 786f+i*130
            val digit = values.getValue("digit$i")
            row.tile(art.getValue(digit.toString()),x-46,589f,92f,132f)
        }
        row.draw(916f)
        val slots = intArrayOf(-219,-87,0,132,219)
        for (i in slots.indices) {
            val x = 865f+slots[i]
            val digit = values.getValue("t$i")
            row.tile(art.getValue(digit.toString()),x-36,205f,72f,103f)
        }
        row.draw(865f)
        for (x in intArrayOf(712,931)) for (y in intArrayOf(229,267)) {
            box(x.toFloat(),y.toFloat(),18f,18f,5f,0xffffdc80)
        }
    }
}
