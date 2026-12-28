package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object DeedLedger {
    private fun group(i: Int) = when (i) {
            1,3 -> 0
            6,8,9 -> 1
            11,13,14 -> 2
            16,18,19 -> 3
            21,23,24 -> 4
            26,27,29 -> 5
            31,32,34 -> 6
            37,39 -> 7
            else -> -1
        }

    private fun board(c: Canvas, p: Paint) {
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        fun block(x: Float, y: Float, r: Float, b: Float, color: Long) {
            p.color = color.toInt()
            c.drawRect(x,y,r,b,p)
        }
        block(left,0f,right,1080f,0xff165641)
        for (i in -14..14) {
            val x = 620+i*84f
            block(x,0f,x+3,1080f,0xff1b6349)
        }
        block(33f,23f,1207f,1057f,0xff071f1c)
        block(41f,31f,1199f,1049f,0xffbce3ce)
        val groups = longArrayOf(0xff741653,0xff89d9ef,0xffc62787,0xffff8e1c,
            0xffe71f28,0xfff9dc1f,0xff17a458,0xff1335a0)
        for (i in 0..39) {
            val x = centerX(i)
            val y = centerY(i)
            val side = i/10
            block(x-51,y-44,x+51,y+44,0xff15312a)
            block(x-48,y-41,x+48,y+41,0xffd3edde)
            val group = group(i)
            if (group>=0) {
                val color = groups[group]
                when (side) {
                    0 -> block(x-48,y-41,x+48,y-22,color)
                    1 -> block(x+27,y-41,x+48,y+41,color)
                    2 -> block(x-48,y+22,x+48,y+41,color)
                    3 -> block(x-48,y-41,x-27,y+41,color)
                }
            } else if (i%10==5) {
                block(x-24,y-24,x+24,y-17,0xff203732)
                block(x-24,y+17,x+24,y+24,0xff203732)
                for (j in -2..2) block(x+j*10-2,y-27,x+j*10+2,y+27,0xff203732)
            }
        }
        p.alpha = 255
    }

    private fun centerX(i: Int) = 620f+105*when (i/10) {
        0 -> 5-i
        1 -> -5
        2 -> i-25
        else -> 5
    }
    private fun centerY(i: Int) = 540f+92*when (i/10) {
        0 -> 5
        1 -> 15-i
        2 -> -5
        else -> i-35
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        board(c,p)
        c.drawBitmap(mark,null,RectF(178f,208.5f,1062f,871.5f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        board(c,p)
        p.color = 0xff8fbb9b.toInt()
        c.drawRect(170f,175f,1070f,905f,p)
        p.color = 0xff000000.toInt()
        c.drawRect(180f,185f,1060f,895f,p)
        p.color = 0xff79a583.toInt()
        c.drawRect(220f,537f,1020f,543f,p)
        fun icon(key: String, x: Float, y: Float, half: Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x-half,y-half,x+half,y+half),p)
        }
        val together = values.getValue("pos0")==values.getValue("pos1")
        for (j in 0..1) {
            val key = if (j==0) "iron" else "dog"
            val y = 362f+j*356
            icon(key,333f,y,111f)
            val digits = values.getValue("cash$j").toString()
            val step = minOf(94f,530f/(digits.length+1))
            val scale = step/10
            for ((i,ch) in ("$"+digits).withIndex()) {
                val x = 742f+(i-digits.length*.5f)*step
                val image = art.getValue(if (ch=='$') "currency" else ch.toString())
                val w = image.width*scale/2
                val h = image.height*scale/2
                c.drawBitmap(image,null,RectF(x-w,y-h,x+w,y+h),p)
            }
            val pos = values.getValue("pos$j")
            val x = centerX(pos)
            val v = centerY(pos)
            // Place both tokens along the free part of the square.
            val side = pos/10
            val inset = if (group(pos)>=0) 9.5f else 0f
            val offset = if (together) j*40f-20f else 0f
            val u = x+when (side) { 1 -> -inset; 3 -> inset; else -> offset }
            val w = v+when (side) { 0 -> inset; 2 -> -inset; else -> offset }
            icon(key,u,w,if (together) 18f else 27f)
        }
    }
}
