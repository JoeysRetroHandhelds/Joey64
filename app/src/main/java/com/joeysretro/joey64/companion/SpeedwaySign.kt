package com.joeysretro.joey64.companion

import android.graphics.*

internal object SpeedwaySign {
    private const val red = 0xffad172c.toInt()
    private const val navy = 0xff080d28.toInt()
    private const val chrome = 0xffa9ccef.toInt()

    private fun scene(c: Canvas, p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff19214c.toInt(),0xff80d9ff.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (x in -350..1650 step 310) {
            val peak = x.toFloat()
            val y = 305f + (x+350)%3*104f
            p.color = 0xff354a90.toInt()
            c.drawPath(Path().apply {
                moveTo(peak-488f,1080f)
                lineTo(peak,y)
                lineTo(peak+465f,1080f)
                close()
            },p)
            p.color = 0xffeaf8ff.toInt()
            c.drawPath(Path().apply {
                moveTo(peak-122f,y+(1080f-y)*.25f)
                lineTo(peak,y)
                lineTo(peak+116f,y+(1080f-y)*.25f)
                lineTo(peak+15f,y+96f)
                lineTo(peak-32f,y+145f)
                lineTo(peak-37f,y+110f)
                close()
            },p)
        }
        for (x in listOf(205f,1035f)) {
            p.shader = LinearGradient(x-45f,0f,x+45f,0f,chrome,navy,Shader.TileMode.CLAMP)
            c.drawRect(x-45f,310f,x+45f,1080f,p)
            p.shader = null
        }
    }

    private fun panel(c: Canvas,p: Paint,y: Float,h: Float,count: Int,fill: Int) {
        for ((d,colour) in listOf(0f to navy,7f to chrome,13f to red,51f to navy,56f to chrome,61f to fill)) {
            val edge = 7f+d
            val cut = 88f-d*.56f
            val top = y-h+d
            val bottom = y+h-d
            p.color = colour
            c.drawPath(Path().apply {
                moveTo(edge+cut,top)
                lineTo(1240f-edge-cut,top)
                lineTo(1240f-edge,top+cut)
                lineTo(1240f-edge,bottom-cut)
                lineTo(1240f-edge-cut,bottom)
                lineTo(edge+cut,bottom)
                lineTo(edge,bottom-cut)
                lineTo(edge,top+cut)
                close()
            },p)
        }
        fun lamp(x: Float,v: Float) {
            p.color = 0xff722621.toInt()
            c.drawCircle(x,v,15f,p)
            p.color = 0xffffb327.toInt()
            c.drawCircle(x,v,12f,p)
            p.color = 0xfffffabe.toInt()
            c.drawCircle(x,v-1f,8f,p)
        }
        for (s in listOf(-1f,1f)) {
            for (i in -10..10) lamp(620f+51f*i,y+s*(h-32f))
            for (i in -count..count) lamp(620f+s*581f,y+50f*i)
        }
    }

    private fun checks(c: Canvas,p: Paint,y: Float) {
        for (i in -25..24) for (j in 0..1) {
            val x = 620f + i*40f
            p.color = if ((i+j)%2==0) Color.WHITE else navy
            c.drawRect(x,y+j*40f,x+40f,y+j*40f+40f,p)
        }
    }

    fun title(c: Canvas,mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        scene(c,p)
        checks(c,p,145f)
        checks(c,p,855f)
        panel(c,p,540f,258f,3,Color.BLACK)
        p.color = Color.WHITE
        c.drawBitmap(mark,null,RectF(68f,399f,1172f,657.75f),p)
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        scene(c,p)
        checks(c,p,80f)
        panel(c,p,640f,401f,6,navy)
        for ((inset,colour) in listOf(0f to navy,7f to chrome,13f to red,23f to Color.BLACK)) {
            p.color = colour
            c.drawRect(229f+inset,18f+inset,1011f-inset,222f-inset,p)
        }
    }
}

