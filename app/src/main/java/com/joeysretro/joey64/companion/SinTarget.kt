package com.joeysretro.joey64.companion

import android.graphics.*

internal object SinTarget {
    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color = Color.BLACK
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.color = Color.WHITE
        c.drawBitmap(mark,null,RectF(0f,168f,1240f,912f),p)
        // The first six tile rows contain the complete mark and its surrounding glow.
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,540f)
            c.scale(side,side)
            p.shader = LinearGradient(574f,0f,620f,0f,0,Color.BLACK,Shader.TileMode.CLAMP)
            c.drawRect(574f,-372f,620f,372f,p)
            p.shader = LinearGradient(0f,318f,0f,372f,0,Color.BLACK,Shader.TileMode.CLAMP)
            c.drawRect(-620f,318f,620f,372f,p)
            c.restore()
        }
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val time = values.getValue("timer")
        val life = values.getValue("life")
        val points = values.getValue("score").toString()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = LinearGradient(0f,120f,0f,1060f,0xff241507.toInt(),0xffed7307.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (i in 0..170) {
            val x = -380f+12f*i
            val y = 590f+(i*133%277)
            p.color = if (i%3==0) 0x90ffc126.toInt() else 0x80ff940b.toInt()
            c.drawPath(Path().apply {
                moveTo(x-14f,1080f)
                quadTo(x+28f,880f,x+(i*73%175)-78f,y)
                lineTo(x+16f,1080f)
                close()
            },p)
        }
        fun image(key: String, x: Float, y: Float, h: Float) {
            val im = art.getValue(key)
            val w = im.width*h/im.height
            p.color = Color.WHITE
            c.drawBitmap(im,null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        p.color = 0xff200e08.toInt()
        c.drawCircle(620f,400f,301f,p)
        p.color = 0x90ee3920.toInt()
        for (s in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,400f)
            c.scale(s,s)
            c.drawRect(312f,-2f,960f,2f,p)
            c.drawRect(-2f,312f,2f,400f,p)
            c.restore()
        }
        p.style = Paint.Style.STROKE
        repeat(4) { i ->
            p.color = 0xfffc5037.toInt()
            p.strokeWidth = 17f
            c.drawArc(RectF(308f,88f,932f,712f),i*90f-34f,68f,false,p)
            p.strokeWidth = 5f
            p.color = 0xffffaf66.toInt()
            c.drawArc(RectF(316f,96f,924f,704f),i*90f-34f,68f,false,p)
        }
        p.style = Paint.Style.FILL
        c.save()
        c.translate(620f,400f)
        c.rotate(45f)
        repeat(4) {
            p.color = 0xffff462a.toInt()
            c.drawRect(248f,-9f,407f,9f,p)
            c.rotate(90f)
        }
        c.restore()
        image(if (values.getValue("clockHold")>0) "stop" else "time",620f,218f,69f)
        // Each cropped glyph has one transparent pixel on both sides.
        fun digits(key: String, text: String, y: Float, h: Float, gap: Float) {
            fun inkWidth(ch: Char) = art.getValue(key+ch).run { (width-2)*h/height }
            val total = text.fold(0f) { sum, ch -> sum+inkWidth(ch) }+gap*(text.length-1)
            var x = 620f-total/2
            for (ch in text) {
                val width = inkWidth(ch)
                image(key+ch,x+width/2,y,h)
                x += width+gap
            }
        }
        digits("clock",time.toString(),403f,187f,27f)
        image("life",620f,563f,52f)
        p.color = 0xff655119.toInt()
        c.drawRect(470f,609f,770f,639f,p)
        p.color = if (time == 0) 0xffff3a29.toInt() else 0xffffe735.toInt()
        c.drawRect(470f,609f,470f+life*3,639f,p)
        p.color = 0xf5180e0c.toInt()
        c.drawRect(-340f,787f,1580f,1032f,p)
        image("score",620f,849f,72f)
        digits("point",points,952f,100f,31f)
    }
}
