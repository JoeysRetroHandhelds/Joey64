package com.joeysretro.joey64.companion

import android.graphics.*

/** A carved puzzle surround with a picture from Banjo's house. */
internal object TemplePuzzle {
    /** The temple's bare stone, dimmed: something to spell on. */
    fun wall(c: Canvas, stone: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        for (i in Math.floorDiv(edges.left-428,384)..(edges.right-428)/384) for (j in 0..2)
            c.drawBitmap(stone,null,RectF(428f+i*384,j*384f,812f+i*384,384f+j*384),p)
        c.drawColor(0x8a000000.toInt())
    }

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
            c.drawCenteredImage(tile,null,x,y-size/2,w,size,p)
            p.alpha = 255
        }
        fun number(key: String, x: Float, y: Float, size: Float, icon: String? = null) {
            val strip = PageStrip(c,p)
            var left = 0f
            if (icon != null) {
                val tile = art.getValue(icon)
                val width = 142f*tile.width/tile.height
                strip.tile(tile,0f,y-71,width,142f)
                left = width + 20f
            }
            for (d in values.getValue(key).toString()) {
                val tile = art.getValue(d.toString())
                val width = size*tile.width/tile.height
                strip.tile(tile,left,y-size/2,width,size)
                left += width+10
            }
            strip.draw(x)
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
        val capacity = if (duo) 10 else 11
        val spacing = 922f/capacity
        val bounds = PageInk()
        if (duo) bounds.centered(art.getValue("face"),-spacing-31,113f)
        repeat(capacity) { bounds.centered(art.getValue("health"),it*spacing,spacing*.91f) }
        val origin = bounds.shift(620f)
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
            number(listOf("jinjos","empty","pages")[i],x,896f,72f,key)
        }
    }
}
