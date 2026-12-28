package com.joeysretro.joey64.companion

import android.graphics.*

/** A carved puzzle surround with a picture from Banjo's house. */
internal object TemplePuzzle {
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(color: Int): Paint {
            p.color = color or 0xff000000.toInt()
            return p
        }
        fun box(x: Int, y: Int, w: Int, h: Int, color: Int) =
            c.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),ink(color))
        fun image(key: String, x: Float, y: Float, size: Float, opacity: Int = 255) {
            val tile = art.getValue(key)
            val w = size*tile.width/tile.height
            p.alpha = opacity
            c.drawBitmap(tile,null,RectF(x-w/2,y-size/2,x+w/2,y+size/2),p)
            p.alpha = 255
        }
        fun number(key: String, x: Float, y: Float, size: Float) {
            val digits = values.getValue(key).toString()
            fun width(d: Char) = art.getValue(d.toString()).run { size*width/height }
            val span = digits.fold(-10f) { n,d -> n+width(d)+10 }
            var left = x-span/2
            for (d in digits) {
                image(d.toString(),left+width(d)/2,y,size)
                left += width(d)+10
            }
        }

        val edges = c.clipBounds
        for (i in edges.left/208-1..edges.right/208+1) for (j in 0..5) {
            image("stone",i*208f+104,j*208f+104,208f)
        }
        c.drawColor(0x660f0803)
        // The lintel holds the current world name, added by the caption reader.
        box(39,31,1162,1018,0x281507)

        box(52,44,1136,992,0xbb7831)
        box(60,52,1120,976,0x412316)
        box(72,64,1096,952,0x27160f)
        for (x in listOf(97f,1143f)) for (y in listOf(91f,989f)) {
            c.drawCircle(x,y,13f,ink(0x915227))
            c.drawCircle(x-2,y-2,9f,ink(0xffca54))
        }
        box(123,162,994,5,0x915227)

        val duo = values.getValue("form") in listOf(1,9)
        val hp = values.getValue(if (duo) "duoHealth" else "health")
        val max = values.getValue(if (duo) "duoMax" else "maximum")
        val spacing = minOf(104f, 922f/max)
        val origin = 620f-(max-1)*spacing/2+if (duo) 66f else 0f
        if (duo) image("face",origin-spacing-31,241f,113f)
        repeat(max) { i ->
            image("health",origin+i*spacing,245f,spacing*.91f,if (i<hp) 255 else 69)
        }

        // Two interlocked leaves share one outline and an inset gold seam.
        box(133,324,974,462,0x8f4616)
        box(139,330,962,450,0xedac3e)
        box(149,340,942,430,0x301b0d)
        image("painting",367f,555f,414f)
        fun panel(offset: Float, color: Int) {
            val x = 575f+offset
            val path = Path()
            path.moveTo(x,348f)
            path.lineTo(x,496f)
            path.quadTo(x,514f,x-24,501f)
            path.quadTo(x-84,460f,x-84,555f)
            path.quadTo(x-84,650f,x-24,609f)
            path.quadTo(x,596f,x,614f)
            path.lineTo(x,762f)
            path.lineTo(1083f,762f)
            path.lineTo(1083f,348f)
            path.close()
            c.drawPath(path,ink(color))
        }
        panel(-9f,0xe3a43e)
        panel(0f,0x583018)
        panel(8f,0x40210e)
        image("jiggy",833f,487f,245f)
        number("total",833f,681f,114f)
        for ((i,key) in listOf("jinjo","comb","page").withIndex()) {
            val x = 286f+334*i
            image(key,x-77,896f,142f)
            number(listOf("jinjos","empty","pages")[i],x+71,896f,72f)
        }
    }
}
