package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.atan2

internal object MudTrack {
    private fun arena(c: Canvas): Paint {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left - 2f
        val right = c.clipBounds.right + 2f
        ink.shader = RadialGradient(620f,420f,850f,
            intArrayOf(0xff343842.toInt(),0xff111216.toInt(),Color.BLACK),
            floatArrayOf(0f,.68f,1f),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,ink)
        ink.shader = null
        // Diagonal tread and steel rails frame the race without crossing the course.
        for (bottom in listOf(false,true)) {
            c.save()
            if (bottom) {
                c.translate(0f,1080f)
                c.scale(1f,-1f)
            }
            ink.color = Color.BLACK
            c.drawRect(left,0f,right,41f,ink)
            ink.color = 0xffdfb31c.toInt()
            for (i in (left/98).toInt()-2..(right/98).toInt()+1) {
                val x = i*98f
                c.drawPath(Path().apply {
                    moveTo(x,-1f)
                    lineTo(x+49f,-1f)
                    lineTo(x+12f,34f)
                    lineTo(x-37f,34f)
                    close()
                },ink)
            }
            ink.shader = LinearGradient(0f,34f,0f,43f,0xffcbced1.toInt(),0xff24272b.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(left,34f,right,43f,ink)
            ink.shader = null
            c.restore()
        }
        ink.color = Color.WHITE
        return ink
    }

    fun title(c: Canvas, mark: Bitmap) {
        val ink = arena(c)
        val half = 560f * mark.height / mark.width
        c.drawBitmap(mark,null,RectF(60f,540f-half,1180f,540f+half),ink)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val ink = arena(c)
        fun image(key: String) = art.getValue("@padded/"+key)
        fun stamp(key: String, x: Float, y: Float, scale: Float) {
            val im = image(key)
            val w = im.width*scale/2
            val h = im.height*scale/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),ink)
        }
        // The original HUD projection: each course has its own bounds, and the map covers them whole.
        c.save()
        val track = image("track"+values.getValue("track"))
        val across = track.width-2
        val down = track.height-2
        val scale = minOf(1000f/across,759f/down)
        val half = track.width*scale/2
        c.translate(PageInk.start(track,620f,2*half)+half,475f)
        stamp("track"+values.getValue("track"),0f,0f,scale)
        c.scale(.86f,.86f)
        fun field(key: String) = Float.fromBits(values.getValue(key))
        for (i in values.getValue("trucks")-1 downTo 0) {
            val x = (((field("x$i")-field("left"))/field("wide")).coerceIn(0f,1f)-.5f)*across*scale/.86f
            // Leave room for the full rotated arrow even at the course boundary.
            val radius = if (i == 0) 67f else 31f
            val y = ((((field("z$i")-field("top"))/field("deep")).coerceIn(0f,1f)-.5f)*down*scale/.86f)
                .coerceIn(radius-478f,478f-radius)
            if (i == 0) {
                c.save()
                c.translate(x,y)
                c.rotate(Math.toDegrees(atan2(-field("dz"),field("dx")).toDouble()).toFloat())
                stamp("player",0f,0f,11.75f)
                c.restore()
            } else stamp("rival",x,y,7.625f)
        }
        c.restore()
        val place = listOf("1ST","2ND","3RD","4TH")[values.getValue("place")]
        // Individual spacing accounts for the narrow 1 and the slanted T.
        val centers = when (place) {
            "1ST" -> intArrayOf(534,612,716)
            "2ND" -> intArrayOf(497,613,738)
            "3RD" -> intArrayOf(502,612,727)
            else -> intArrayOf(503,609,721)
        }
        val row = PageStrip(c,ink)
        for (i in place.indices) {
            val glyph = image(place[i].toString())
            row.tile(glyph,centers[i]-5f*glyph.width,959f-5f*glyph.height,10f*glyph.width,10f*glyph.height)
        }
        row.draw(620f)
    }
}
