package com.joeysretro.joey64.companion

import android.graphics.*

internal object Speedway {
    fun title(c: Canvas, mark: Bitmap) {
        // The assembled image holds the full car above the transparent wordmark.
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left-1f
        val right = c.clipBounds.right+1f
        p.shader = LinearGradient(0f,0f,0f,800f,0xff0b386d.toInt(),0xff420808.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,800f,p)
        p.shader = null
        val half = (620f-left).coerceIn(650f,780f)
        if (left < 620f-half) {
            // Carry the chequered backdrop into both wings on widescreen.
            for (row in 0..13) {
                for (col in 0..((620f-half-left)/60f).toInt()) {
                    p.color = if ((row+col)%2 == 0) 0xff101a22.toInt() else 0xffc9d1d8.toInt()
                    val x = half+col*60f
                    c.drawRect(620f+x,row*60f,680f+x,row*60f+60f,p)
                    c.drawRect(560f-x,row*60f,620f-x,row*60f+60f,p)
                }
            }
            p.color = Color.WHITE
        }
        val height = (790f*130f/half).toInt()
        val y = 100-height/2
        c.drawBitmap(mark,Rect(0,y,260,y+height),RectF(620f-half,0f,620f+half,790f),p)
        p.color = 0xff0e3a74.toInt()
        c.drawRect(left,790f,right,1080f,p)
        p.color = Color.WHITE
        c.drawRect(left,806f,right,1064f,p)
        val word = Rect(0,200,238,mark.height)
        val start = PageInk.start(mark,620f,1118f,word)
        c.drawBitmap(mark,word,RectF(start,818f,start+1118f,818f+(mark.height-200)*4.7f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val left = c.clipBounds.left-1f
        val right = c.clipBounds.right+1f
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff213847.toInt(),0xff03080e.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,p)
        p.shader = null
        // The course layer draws last. Reserve its full coordinate bounds above the HUD.
        p.color = 0xff111c23.toInt()
        for (i in 0..15) {
            for (j in (left/50).toInt()-1..(right/50).toInt()+1) {
                if ((i+j)%2 == 0) c.drawRect(j*50f,i*50f,j*50f+50,i*50f+50,p)
            }
        }
        p.color = 0xff1873a3.toInt()
        c.drawRect(left,0f,right,22f,p)
        c.drawRect(left,777f,right,1080f,p)
        // The HUD glyphs have their own coverage. At integral scale, filtering
        // shifts the visible edge of narrow digits away from its measured column.
        p.setFilterBitmap(false)
        fun readout(center: Float, label: String, key: String) {
            p.color = Color.BLACK
            c.drawPath(Path().apply {
                moveTo(center-290f,794f)
                lineTo(center+290f,794f)
                lineTo(center+217f,975f)
                lineTo(center-217f,975f)
                close()
            },p)
            p.color = 0xff11354a.toInt()
            c.drawRect(center-217f,975f,center+217f,1080f,p)
            p.color = Color.WHITE
            fun text(s: String, y: Float, scale: Float) {
                val letters = s.map { art.getValue("@padded/"+it) }
                val row = PageStrip(c,p)
                var x = 0f
                for (letter in letters) {
                    val h = letter.height*scale/2
                    row.tile(letter,x,y-h,letter.width*scale,2*h)
                    x += (letter.width-1)*scale
                }
                row.draw(center)
            }
            text(values.getValue(key).toString(),884f,14f)
            text(label,1028f,10f)
        }
        readout(318f,"POS","pos")
        readout(922f,"LAP","lap")
    }
}
