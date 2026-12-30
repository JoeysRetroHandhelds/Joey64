package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.RectF

/** The title galaxy and cast, with the pause screen's gems and lettering. */
internal object Clancer {
    private fun galaxy(c: Canvas, art: Map<String, Bitmap>, p: Paint) {
        val bg = art.getValue("sky")
        val scale = maxOf((c.clipBounds.width()+2f)/bg.width,1080f/bg.height)
        val x = bg.width*scale/2
        val y = bg.height*scale/2
        c.drawBitmap(bg,null,RectF(620-x,540-y,620+x,540+y),p)
    }

    private fun image(c: Canvas, p: Paint, b: Bitmap, x: Float, top: Float, width: Float) {
        c.drawBitmap(b,null,RectF(x-width/2,top,x+width/2,top+width*b.height/b.width),p)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        galaxy(c,art,p)
        p.alpha = 190
        image(c,p,art.getValue("prof"),250f,560f,800f)
        image(c,p,art.getValue("marina"),1000f,570f,780f)
        p.alpha = 255
        image(c,p,mark,620f,66f,1120f)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        galaxy(c,art,p)
        c.drawColor(0x72000018)
        image(c,p,art.getValue("marina"),349f,146f,660f)

        // Crops remove the wide side bearings without enlarging punctuation.
        fun word(s: String, cx: Float, cy: Float, height: Float, limit: Float = 470f, gem: String? = null) {
            fun glyph(ch: Char) = art.getValue(ch.toString())
            fun width(ch: Char) = if (ch==' ') 4 else glyph(ch).width
            val units = s.sumOf { width(it) } + 2*(s.length-1)
            val scale = minOf(height/12,limit/units)
            val row=PageStrip(c,p)
            var x = 0f
            if (gem!=null) {
                val icon=art.getValue(gem)
                row.tile(icon,0f,cy-57.5f,92f,92f*icon.height/icon.width)
                x=148f
            }
            for (ch in s) {
                if (ch!=' ') {
                    val tile = glyph(ch)
                    row.tile(tile,x,cy-tile.height*scale/2,tile.width*scale,tile.height*scale)
                }
                x += (width(ch)+2)*scale
            }
            row.draw(cx)
        }
        val mid = 931f
        val stage = values.getValue("stage")
        word("STAGE ${stage shr 8}-${stage and 255}",mid,118f,61f)
        word("HEALTH",mid,267f,43f)
        word(values.getValue("hp").toString(),mid,366f,89f)
        val hp = values.getValue("hp")
        val left = mid-225
        p.color = 0xff302742.toInt()
        c.drawRect(left,450f,left+450,470f,p)
        p.shader = LinearGradient(left,0f,left+450,0f,
            intArrayOf(0xffff1800.toInt(),0xffffeb00.toInt(),0xff00ff65.toInt(),0xff00cdff.toInt()),
            null,Shader.TileMode.CLAMP)
        c.drawRect(left,450f,left+450*hp/1500f,470f,p)
        p.shader = null
        val seconds = values.getValue("frames")/60
        val clock = listOf(seconds/3600,seconds/60%60,seconds%60).joinToString(":") { it.toString().padStart(2,'0') }
        word("PLAY TIME",mid,559f,43f)
        word(clock,mid,654f,78f)
        word(values.getValue("redGems").toString(),mid,818f,75f,315f,"red")
        word(if (values.getValue("goldGem")==1) "GOT IT" else "NOT YET",mid,971f,50f,315f,"gold")
    }
}
