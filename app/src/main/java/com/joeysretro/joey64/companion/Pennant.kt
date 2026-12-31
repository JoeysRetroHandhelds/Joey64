package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.util.WeakHashMap

/** Triple Play 2000. The game stores the home club first but displays the visitors on the left. */
internal object Pennant {
    private val centered = WeakHashMap<Bitmap,Bitmap>()

    // Center the visible mark rather than its registration point in the team's texture.
    private fun crest(src: Bitmap) = centered.getOrPut(src) {
        val w = src.width
        val h = src.height
        val raw = IntArray(w*h)
        src.getPixels(raw,0,w,0,0,w,h)
        var left = w
        var right = -1
        var top = h
        var bottom = -1
        for (i in raw.indices) if (raw[i] ushr 24 != 0) {
            left = minOf(left,i%w)
            right = maxOf(right,i%w)
            top = minOf(top,i/w)
            bottom = maxOf(bottom,i/w)
        }
        require(left<=right && top<=bottom)
        val width = right-left+3
        val height = bottom-top+3
        val pixels = IntArray(width*height)
        src.getPixels(pixels,width+1,width,left,top,width-2,height-2)
        Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }

    private fun field(c: Canvas, image: Bitmap, paint: Paint, bottom: Float) {
        val half = maxOf(620f,c.clipBounds.width()/2f)
        c.drawBitmap(image,Rect(27,19,490,331),RectF(620f-half,0f,620f+half,bottom),paint)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        field(c,mark,Paint(Paint.FILTER_BITMAP_FLAG),1080f)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        // Both roster numbers must match the four-byte tags on the two loaded overlay images.
        fun club(side: String) = art["club"+values.getValue(side)+"_"+values.getValue(side+"Tag")]
        val visitor = club("visitor")
        val home = club("home")
        val background = art.getValue("park")
        if (visitor==null || home==null) return title(c,art,background)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff00180a.toInt())
        field(c,background,paint,880f)
        paint.shader = LinearGradient(0f,550f,0f,865f,0x0000180a,0xff00180a.toInt(),Shader.TileMode.CLAMP)
        val clip = c.clipBounds
        c.drawRect(clip.left.toFloat(),530f,clip.right.toFloat(),1080f,paint)
        paint.shader = null
        // The cartridge uses magenta for the transparent parts of its uniform lettering.
        fun lettering(text: String, x: Float, y: Float, scale: Float) {
            val advance = if (text.first().isDigit()) 28f else 9f
            val strip = PageStrip(c,paint)
            text.forEachIndexed { index, ch ->
                val image = art.getValue("ink$ch")
                val glyph = centered.getOrPut(image) {
                    val pixels = IntArray(image.width*image.height)
                    image.getPixels(pixels,0,image.width,0,0,image.width,image.height)
                    for (i in pixels.indices) {
                        val color = pixels[i]
                        pixels[i] = when {
                            (color and 255)>200 && (color ushr 16 and 255)>200 -> 0
                            (color and 0xffffff)==0 -> 0xff00180a.toInt()
                            ch.isDigit() -> 0xffffd667.toInt()
                            (color and 255)==0 -> 0xff997128.toInt()
                            else -> 0xfffff3d2.toInt()
                        }
                    }
                    Bitmap.createBitmap(pixels,image.width,image.height,Bitmap.Config.ARGB_8888)
                }
                val cx = index*advance*scale
                val w = glyph.width*scale/2
                val h = glyph.height*scale/2
                strip.tile(glyph,cx-w,y-h,w*2,h*2)
            }
            strip.draw(x)
        }
        fun plate(src: Bitmap, x: Float, runs: Int) {
            val logo = crest(src)
            val scale = minOf(386f/logo.width,238f/logo.height)
            val w = scale*logo.width/2
            val h = scale*logo.height/2
            paint.color = 0xffefbd3e.toInt()
            c.drawRect(x-235f,501f,x+235f,1007f,paint)
            paint.color = 0xff002911.toInt()
            c.drawRect(x-230f,506f,x+230f,1002f,paint)
            c.drawBitmap(logo,null,RectF(x-w,652f-h,x+w,652f+h),paint)
            lettering(runs.toString(),x,890f,4.8f)
        }
        plate(visitor,278f,values.getValue("visitorRuns"))
        plate(home,962f,values.getValue("homeRuns"))
        lettering(if (values.getValue("top")==1) "TOP" else "BOT",620f,610f,5f)
        lettering(values.getValue("inning").toString(),620f,719f,3.2f)
        val outs = values.getValue("outs")
        lettering(outs.toString(),620f,875f,2.5f)
        lettering(if (outs==1) "OUT" else "OUTS",620f,968f,4f)
    }
}
