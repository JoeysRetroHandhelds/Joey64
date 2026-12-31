package com.joeysretro.joey64.companion

import android.graphics.*


/** Championship totals stay in rider-slot order, including the results phase. */
internal object WaveRace {
    private val haze = LinearGradient(0f,0f,0f,1080f,
        0xcc063c75.toInt(),0x3320dfe5,Shader.TileMode.CLAMP)

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        val water = art.getValue("water")
        val pen = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        var y = 0f
        var row = 0
        while (y < 1080) {
            val h = 86f+row*32
            var x = left-(row%2)*h
            while (x<right) {
                c.drawBitmap(water,null,RectF(x,y,x+2*h+1,y+h+1),pen)
                x += 2*h
            }
            y += h
            row++
        }
        pen.shader = haze
        c.drawRect(left,0f,right,1080f,pen)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        background(c,art)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun oval(x: Float,y: Float,w: Float,h: Float,color: Int) {
            pen.color = color
            c.drawOval(RectF(x-w/2,y-h/2,x+w/2,y+h/2),pen)
        }
        fun badge(im: Bitmap,x: Float,y: Float,h: Float) {
            val w = h*im.width/im.height
            pen.alpha = 255
            c.drawBitmap(im,null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),pen)
        }
        // Two offset pairs of course buoys, each with the rider's own helmet.
        for (slot in 0..3) {
            val x = 286f+slot%2*610+slot/2*56
            val y = 300f+slot/2*444+slot%2*52
            val red = slot%2==0
            val paint = if (red) 0xffe9291d.toInt() else 0xffffbe0b.toInt()
            val shade = if (red) 0xff8c1520.toInt() else 0xffb45600.toInt()
            oval(x,y+177,477f,94f,0x66052758)
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 6f
            oval(x,y+178,495f,104f,0x99e8ffff.toInt())
            oval(x+5,y+179,527f,129f,0x77e8ffff)
            pen.style = Paint.Style.FILL
            oval(x,y+130,448f,150f,shade)
            oval(x,y+112,448f,150f,paint)
            oval(x,y+95,442f,156f,0xfffff5de.toInt())
            oval(x,y+63,444f,238f,shade)
            oval(x,y+46,444f,263f,paint)
            oval(x,y+39,410f,238f,0xff092044.toInt())
            oval(x,y-105,156f,77f,paint)
            c.save()
            c.clipPath(Path().apply { addCircle(x,y-114,54f,Path.Direction.CW) })
            badge(art.getValue("helm"+values.getValue("id$slot")),x,y-114,116f)
            c.restore()
            val score = values.getValue("total$slot").toString()
            val strip = PageStrip(c,pen)
            score.forEachIndexed { i,digit ->
                val image = art.getValue(digit.toString())
                val width = 96f*image.width/image.height
                strip.tile(image,i*85f-width/2,y-49,width,96f)
            }
            strip.draw(x)
        }
    }
}
