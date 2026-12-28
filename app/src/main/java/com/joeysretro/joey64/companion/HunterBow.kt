package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

internal object HunterBow {
    private fun forest(c: Canvas, ink: Paint) {
        val edges = c.clipBounds
        ink.color = 0xff311a39.toInt()
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,ink)
        for (i in -6..6) {
            val x = 620f+i*178
            val y = 360f+(i*i*117)%440
            val peak = Path().apply {
                moveTo(x-230,1080f)
                lineTo(x-55,y)
                lineTo(x+72,y-44)
                lineTo(x+211,1080f)
                close()
            }
            ink.color = if (i%2==0) 0xff191823.toInt() else 0xff131320.toInt()
            c.drawPath(peak,ink)
        }
    }

    fun title(c: Canvas, art: Map<String,Bitmap>, mark: Bitmap) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        forest(c,ink)
        for (side in 0..1) {
            c.save()
            if (side==1) c.scale(-1f,1f,620f,0f)
            c.drawBitmap(art.getValue("fern"),null,RectF(-400f,-20f,163f,589f),ink)
            c.scale(1f,-1f,0f,540f)
            c.drawBitmap(art.getValue("fern"),null,RectF(-437f,-27f,119f,513f),ink)
            c.restore()
        }
        // Use the menu alphabet around the four original dinosaur quadrants.
        fun letter(key: String,x: Float,y: Float,w: Float,h: Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),ink)
        }
        letter("f28",15f,273f,234f,306f)
        letter("f29",250f,273f,234f,306f)
        letter("f26",485f,273f,204f,306f)
        c.save()
        c.clipPath(Path().apply { addCircle(848f,426f,140f,Path.Direction.CW) })
        c.drawBitmap(mark,null,RectF(707f,285f,989f,567f),ink)
        c.restore()
        letter("f19",1007f,273f,217f,306f)
        val subtitle = intArrayOf(0,3,4,5,7,10,9,6,2,9,4,8,1,6)
        var x = 116f
        for ((i,j) in subtitle.withIndex()) {
            if (i==8) x+=42
            letter("letter$j",x,667f,67f,70f)
            x+=69
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        forest(c,ink)
        fun line(x: Float,y: Float,u: Float,v: Float,w: Float,color: Long) {
            ink.color = color.toInt()
            ink.strokeWidth = w
            c.drawLine(x,y,u,v,ink)
        }
        fun stone(x: Float,y: Float,w: Float,h: Float,color: Long) {
            val shape = Path().apply {
                moveTo(x-w*.73f,y-h)
                lineTo(x+w*.73f,y-h)
                lineTo(x+w,y-h*.59f)
                lineTo(x+w,y+h*.68f)
                lineTo(x,y+h)
                lineTo(x-w,y+h*.68f)
                lineTo(x-w,y-h*.59f)
                close()
            }
            ink.color = color.toInt()
            c.drawPath(shape,ink)
        }
        for ((i,x) in floatArrayOf(233f,620f,1007f).withIndex()) {
            val y = if (i==1) 258f else 341f
            stone(x,y,181f,224f,0xff0b0e0c)
            stone(x,y,174f,216f,0xff9a7950)
            stone(x,y,161f,203f,0xff394435)
            stone(x,y,149f,191f,0xff0e1515)
        }
        val bow = Path().apply {
            moveTo(56f,568f)
            cubicTo(161f,842f,448f,745f,620f,960f)
            cubicTo(792f,745f,1079f,842f,1184f,568f)
            cubicTo(1114f,888f,806f,782f,620f,1044f)
            cubicTo(434f,782f,126f,888f,56f,568f)
            close()
        }
        ink.color = 0xff99542c.toInt()
        c.drawPath(bow,ink)
        line(59f,578f,1181f,578f,4f,0xffe4c49a)
        for (side in intArrayOf(-1,1)) {
            for (i in 0..6) {
                val x = 620f+side*i*11
                line(x,967f-i*12,x,1033f-i*13,8f,0xffd7a254)
            }
        }
        val count = values.getValue("arrows").toString()
        val digits = count.map { art.getValue(it.toString()) }
        val span = digits.sumOf { it.width * 7 } - (digits.size-1)*5
        val brush = Paint(Paint.FILTER_BITMAP_FLAG)
        var start = 620f-(90+20+span)*.5f
        c.drawBitmap(art.getValue("arrow"),null,RectF(start,729f,start+90,837f),brush)
        start += 110
        for (digit in digits) {
            val w = 7f*digit.width
            c.drawBitmap(digit,null,RectF(start,737.5f,start+w,828.5f),brush)
            start += w-5
        }
        // One fletching per arrow. Empty slots stay dark.
        for (i in 0..29) {
            val x = 199.5f+i*29
            val color = if (i<values.getValue("arrows")) 0xfff1c36d else 0xff52434a
            line(x,611f,x,705f,5f,color)
            for (j in 0..3) {
                val y = 638f+j*13
                line(x-8,y-11,x,y,4f,color)
                line(x+8,y-11,x,y,4f,color)
            }
        }
    }
}
