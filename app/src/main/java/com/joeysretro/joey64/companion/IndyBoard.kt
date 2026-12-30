package com.joeysretro.joey64.companion

import android.graphics.*
import java.util.WeakHashMap

/** Indianapolis pit board. The route texture and its world scale are a matched pair. */
internal object IndyBoard {
    private val padded = WeakHashMap<Bitmap, Bitmap>()

    // The masks extend to the last column. Give bilinear sampling a clear edge.
    private fun pad(src: Bitmap) = padded.getOrPut(src) {
        val w = src.width+2
        val h = src.height+2
        val pixels = IntArray(w*h)
        src.getPixels(pixels,w+1,w,0,0,w-2,h-2)
        Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun color(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        val edges = c.clipBounds
        val left = edges.left.toFloat()
        val right = edges.right.toFloat()
        p.shader = LinearGradient(0f,0f,0f,1080f,0xff14308c.toInt(),0xff081237.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(left,0f,right,1080f,p)
        p.shader = null
        // Two chequered panels point to the player's place.
        for (side in listOf(-1,1)) {
            for (row in 0..3) {
                val y = 86f+row*64
                var col = 0
                while (col*64<edges.width()/2-175) {
                    val x = 620f+side*(220+col*64+row*17)
                    val start = minOf(x,x+side*64)
                    val block = Path().apply {
                        moveTo(start,y)
                        lineTo(start+65,y)
                        lineTo(start+65+side*17,y+64.5f)
                        lineTo(start+side*17,y+64.5f)
                        close()
                    }
                    c.drawPath(block,
                        color(if ((col+row)%2==0) 0x081128 else 0xe6f3ff))
                    col++
                }
            }
            for (y in listOf(64f,356f)) {
                val x = 620f+side*232
                c.drawRect(minOf(x,if (side<0) left else right),y,
                    maxOf(x,if (side<0) left else right),y+8,color(0xffbc21))
            }
        }
        val rank = values.getValue("rank0")
        val digit = art.getValue("place$rank")
        val ordinal = art.getValue("ord$rank")
        val place = PageStrip(c,p)
        place.tile(pad(digit),0f,60f,180f,300f)
        place.tile(pad(ordinal),168f,70f,144f,128f)
        place.draw(620f)

        val map = art.getValue("indy")
        val box = RectF(72f,437f,1168f,985f)
        c.drawBitmap(map,null,box,p)
        // Positions are relative to the map centre, in world units. Paint the player last
        // so the red marker stays visible on the grid and during overtakes.
        for (i in 5 downTo 0) {
            val x = 620f+Float.fromBits(values.getValue("x$i"))*.082885f
            val y = 714.425f+Float.fromBits(values.getValue("z$i"))*.082885f
            val radius = if (i==0) 20f else 11f
            if (i==0) c.drawCircle(x,y,radius+7,color(0xffcf22))
            c.drawCircle(x,y,radius+4,color(0x080d22))
            c.drawCircle(x,y,radius,color(if (i==0) 0xf52015 else 0x2174d5))
            c.drawCircle(x-radius*.28f,y-radius*.32f,radius*.30f,color(0xffffff))
        }
    }
}
