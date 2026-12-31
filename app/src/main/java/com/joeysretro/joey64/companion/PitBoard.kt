package com.joeysretro.joey64.companion

import android.graphics.*

internal object PitBoard {
    private const val navy = 0xff071427.toInt()
    private const val gold = 0xffffae13.toInt()

    private fun grid(c: Canvas, p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff2d5c87.toInt(),navy,Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (y in 0..17) for (x in -6..26) {
            if ((x+y)%2 == 0) {
                p.color = 0x24000000
                c.drawRect(x*60f,y*60f,x*60f+60,y*60f+60,p)
            }
        }
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        grid(c,p)
        p.color = 0xff33373c.toInt()
        c.drawRect(-340f,258f,1580f,822f,p)
        for (i in 0 until 94) {
            p.color = if (i%3 == 0) 0xff3d4045.toInt() else 0xff45484c.toInt()
            c.drawRect(-340f,258f+6*i,1580f,263f+6*i,p)
        }
        for (y in listOf(232f,825f)) {
            p.color = gold
            c.drawRect(-340f,y,1580f,y+22,p)
        }
        p.color = Color.WHITE
        val h = 567f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(53f,540f-h,1187f,540f+h),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        grid(c,p)
        fun plate(x: Float, y: Float, w: Float, h: Float) {
            p.color = 0xff06101b.toInt()
            c.drawRect(x-w/2-8,y-h/2-8,x+w/2+8,y+h/2+10,p)
            p.color = 0xff89b1cb.toInt()
            c.drawRect(x-w/2,y-h/2,x+w/2,y+h/2,p)
            p.color = navy
            c.drawRect(x-w/2+5,y-h/2+5,x+w/2-5,y+h/2-5,p)
            for (s in listOf(-1,1)) {
                p.color = gold
                val u = x+s*(w/2-21)
                c.drawRect(u-11,y-23,u+11,y+23,p)
            }
        }
        val strip = PageStrip(c,p)
        fun layout(text: String, x: Float, y: Float, h: Float) {
            fun glyph(ch: Char) = art.getValue("@padded/"+ch)
            fun width(ch: Char) = if (ch == ' ') h*.4f else glyph(ch).run { (width-2)*h/height }
            val gap = h*.07f
            val total = text.fold(0f) { sum, ch -> sum+width(ch) }+gap*(text.length-1)
            var u = x-total/2
            p.color = Color.WHITE
            for (ch in text) {
                val w = width(ch)
                if (ch != ' ') {
                    val pad = h/glyph(ch).height
                    strip.tile(glyph(ch),u-pad,y-h/2,w+2*pad,h)
                }
                u += w+gap
            }
        }
        fun word(text: String, x: Float, y: Float, h: Float) {
            layout(text,x,y,h)
            strip.draw(x)
        }
        fun time(key: String, label: String, y: Float) {
            val seconds = Float.fromBits(values.getValue(key)).toInt()
            plate(620f,y,1094f,293f)
            word(label,620f,y-84f,72f)
            layout((seconds/60).toString().padStart(2,'0'),462f,y+48f,169f)
            layout((seconds%60).toString().padStart(2,'0'),778f,y+48f,169f)
            val colon = 620f+strip.shift(620f)
            strip.draw(620f)
            p.color = gold
            for (v in listOf(26f,70f)) c.drawCircle(colon,y+v,10f,p)
        }
        time("elapsed","TOTAL TIME",199f)
        time("record","TOTAL RECORD",540f)
        plate(335f,881f,524f,293f)
        plate(905f,881f,524f,293f)
        word("PLACE",335f,800f,72f)
        word("LAPS",905f,800f,72f)
        word((values.getValue("rank0")+1).toString(),335f,930f,164f)
        word(values.getValue("laps").toString(),905f,930f,164f)
    }
}
