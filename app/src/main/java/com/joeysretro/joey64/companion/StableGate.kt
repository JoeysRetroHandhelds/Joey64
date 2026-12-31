package com.joeysretro.joey64.companion

import android.graphics.*

internal object StableGate {
    // The stable menu keeps the rider above and below two reused texture strips.
    fun clearPaper(pixels: IntArray) {
        val first = 320*240
        val paper = pixels[first]
        val stack = IntArray(pixels.size-first)
        var size = 0
        fun visit(i: Int) {
            if (i in first until pixels.size && pixels[i] == paper) {
                pixels[i] = 0
                stack[size++] = i
            }
        }
        if (paper == 0) return
        // Remove the neutral shadow of the copyright line below the wordmark.
        for (i in 422*320 until pixels.size) {
            val rgb = pixels[i] and 0xffffff
            if (rgb == (rgb and 255)*0x10101 && (rgb and 255) >= 168) pixels[i] = paper
        }
        for (i in pixels.size-320 until pixels.size) visit(i)
        visit(first)
        while (size > 0) {
            val i = stack[--size]
            visit(i-320)
            visit(i+320)
            if (i%320 != 0) visit(i-1)
            if (i%320 != 319) visit(i+1)
        }
    }

    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,0,320,240),RectF(-100f,0f,1340f,1080f),p)
        c.drawCenteredImage(image,Rect(36,240,284,429),620f,42f,1216f,960f,p)
    }

    fun valid(row: Map<String,Int>): Boolean =
        (0..7).sumOf { row.getValue("finish$it") } == row.getValue("starts")

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val board = art.getValue("board")
        c.drawColor(0xff352324.toInt())
        c.drawBitmap(art.getValue("barn"),Rect(222,0,542,64),RectF(0f,0f,1240f,248f),p)
        p.color = 0xfff3ebbf.toInt()
        c.drawRoundRect(66f,134f,1174f,350f,20f,20f,p)
        c.drawBitmap(art.getValue("faces"),Rect(64,0,96,32),RectF(80f,140f,278f,338f),p)
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = 74f
        p.color = 0xff4c2422.toInt()
        c.drawCenteredText("No. ${values.getValue("number")+1}",437f,262f,p)
        val weight = values.getValue("weight")
        val delta = weight - values.getValue("previous")
        val diff = if (delta > 0) "+$delta" else delta.toString()
        c.drawCenteredText("$weight ($diff)",880f,262f,p)
        c.drawBitmap(board,Rect(0,0,98,43),RectF(184f,382f,1056f,761f),p)
        c.drawBitmap(board,Rect(0,57,98,90),RectF(184f,761f,1056f,1052f),p)
        p.textSize = 72f
        for (i in 0..3) {
            val turf = values.getValue("finish$i")
            val dirt = values.getValue("finish${i+4}")
            val x = 453f + 148f*i
            c.drawCenteredText(turf.toString(),x,482f,p)
            c.drawCenteredText(dirt.toString(),x,605f,p)
            c.drawCenteredText((turf+dirt).toString(),x,730f,p)
        }
        c.drawCenteredText(values.getValue("purse").toString(),638f,857f,p)
        c.drawCenteredText(values.getValue("total").toString(),638f,982f,p)
    }
}
