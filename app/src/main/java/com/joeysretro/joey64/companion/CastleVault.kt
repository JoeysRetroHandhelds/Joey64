package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object CastleVault {
    private fun stone(c: Canvas, ink: Paint) {
        val edge = c.clipBounds
        ink.color = 0xff100d11.toInt()
        c.drawRect(edge.left.toFloat(),0f,edge.right.toFloat(),1080f,ink)
        val shades = longArrayOf(0xff403337,0xff332b32,0xff493a39,0xff34272a,0xff29232c)
        for (j in 0..9) for (i in -5..5) {
            val x = 620f+i*254-127*(j%2)
            val y = 114f*j-42
            ink.color = 0xff574443.toInt()
            c.drawRoundRect(x,y,x+249,y+109,10f,10f,ink)
            ink.color = shades[(39+i+3*j)%5].toInt()
            c.drawRoundRect(x,y+5,x+249,y+109,9f,9f,ink)
        }
        ink.alpha = 255
    }

    fun title(c: Canvas, mark: Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        stone(c,ink)
        val half = minOf(720f,620f-c.clipBounds.left)
        for (side in intArrayOf(-1,1)) {
            val edge = 620+half*side
            for (i in 0..2) {
                val a = edge+side*i*9
                ink.color = longArrayOf(0xff170e10,0xffb58646,0xff392024)[i].toInt()
                c.drawRect(minOf(a,a+side*9),0f,maxOf(a,a+side*9),1080f,ink)
            }
        }
        c.drawBitmap(mark,null,RectF(620-half,0f,620+half,1080f),ink)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val n = values.getValue("carried")
        fun item(i: Int) = (values.getValue("slots"+i/4) ushr (24-8*(i%4))) and 255
        if (n !in 1..70 || (0 until n).any { item(it) !in 1..70 }) return
        stone(c,ink)
        fun arch(x: Float, y: Float, color: Long) {
            val path = Path().apply {
                moveTo(x,1080f)
                lineTo(x,y+311)
                quadTo(x,y+121,620f,y)
                quadTo(1240-x,y+121,1240-x,y+311)
                lineTo(1240-x,1080f)
                close()
            }
            ink.color = color.toInt()
            c.drawPath(path,ink)
        }
        arch(59f,11f,0xff130d0d)
        arch(75f,28f,0xffb58646)
        arch(84f,38f,0xff392024)
        arch(108f,62f,0xff7e542b)
        arch(115f,70f,0xff110d11)
        for (i in 12 downTo 1) {
            ink.color = 0x10510d1b
            c.drawCircle(620f,589f,i*39f,ink)
        }
        for (i in 0..3) {
            ink.color = longArrayOf(0xff251314,0xffd9a257,0xff6c131b,0xffce3930)[i].toInt()
            c.drawCircle(620f,105f,54f-12*i,ink)
        }
        ink.alpha = 255
        ink.isFilterBitmap = false
        // Only carried items occupy cells. Use the largest square that fits the arch.
        val cols = (1..n).maxBy { minOf(784f/it,736f/((n+it-1)/it)) }
        val rows = (n+cols-1)/cols
        val size = minOf(784f/cols,736f/rows)
        for (i in 0 until n) {
            val count = minOf(cols,n-i/cols*cols)
            val x = 620f+(i%cols-(count-1)/2f)*size
            val y = 640f+(i/cols-(rows-1)/2f)*size
            fun tile(key: String, h: Float) {
                c.drawCenteredImage(art.getValue(key),null,x,y-h,2*h,2*h,ink)
            }
            tile("frame",size*.496f)
            val pad = size*.36f
            ink.color = 0xffc59f70.toInt()
            c.drawRoundRect(x-pad,y-pad,x+pad,y+pad,size*.04f,size*.04f,ink)
            tile("i"+item(i),size*.315f)
        }
    }
}
