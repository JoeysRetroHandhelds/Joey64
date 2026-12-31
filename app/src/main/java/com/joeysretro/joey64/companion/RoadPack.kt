package com.joeysretro.joey64.companion

import android.graphics.*

/** Thrash race order, viewed from above the double yellow lines. */
internal object RoadPack {
    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        // The original title is a single tiled image. The centre of the chain sits above halfway.
        val w = maxOf(c.clipBounds.width()+2f,1440f)
        val h = w*mark.height/mark.width
        val top = minOf(0f,540f-h*.40f)
        c.drawBitmap(mark,null,RectF(620-w/2,top,620+w/2,top+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Opponents can change in the same slots. Read up to the terminator of the current name.
    private fun rider(v: Map<String, Int>, i: Int): String? {
        val s = StringBuilder()
        for (j in 0..2) {
            val word = v.getValue("rider${i}_$j")
            for (shift in 24 downTo 0 step 8) {
                val ch = (word ushr shift and 255).toChar()
                if (ch.code==0) return s.toString().trim().ifEmpty { null }
                if (ch !in 'a'..'z' && ch !in 'A'..'Z' && ch !in '0'..'9' && ch!=' ') return null
                s.append(ch.uppercaseChar())
            }
        }
        return null
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun color(rgb: Int): Paint {
            p.color = 0xff000000.toInt() or rgb
            return p
        }
        fun tile(key: String, x: Float, y: Float, w: Float, h: Float) =
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        val clip = c.clipBounds
        for (x in clip.left..clip.right step 270)
            for (y in 0 until 1080 step 270) tile("grit",x.toFloat(),y.toFloat(),271f,271f)
        for (y in 0 until 1080 step 280) tile("road",60f,y.toFloat(),1120f,281f)
        c.drawColor(0x66070208)

        fun label(s: String, mid: Float, y: Float, highlight: Boolean) {
            val gap = 6f
            fun width(ch: Char) = if (ch==' ') 18f else art.getValue(ch.toString()).width*3.2f
            val strip = PageStrip(c,p)
            var x = 0f
            p.colorFilter = PorterDuffColorFilter(if (highlight) 0xffffda42.toInt() else -1,PorterDuff.Mode.SRC_IN)
            for (ch in s) {
                val w = width(ch)
                if (ch!=' ') strip.tile(art.getValue(ch.toString()),x,y-28,w,56f)
                x += w+gap
            }
            strip.draw(mid)
            p.colorFilter = null
        }

        fun bike(x: Float, y: Float, player: Boolean) {
            fun oval(w: Float, h: Float, dy: Float, rgb: Int) =
                c.drawOval(x-w,y+dy-h,x+w,y+dy+h,color(rgb))
            fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float, rgb: Int) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = w
                c.drawLine(x+x1,y+y1,x+x2,y+y2,color(rgb))
                p.style = Paint.Style.FILL
            }
            oval(21f,36f,0f,0x16141a)
            oval(10f,13f,-23f,0x080708)
            oval(11f,12f,24f,0x080708)
            val paint = if (player) 0xe73127 else 0x757682
            val jacket = if (player) 0x2963ed else 0x373b4c
            oval(16f,13f,-24f,paint)
            oval(10f,7f,-27f,0xc5dbe4)
            line(-29f,-16f,29f,-16f,5f,0x12131b)
            for (side in listOf(-1f,1f)) {
                line(side*16,14f,side*16,31f,6f,0xb4a697)
                line(side*13,4f,side*25,-16f,10f,0x16141a)
                line(side*13,4f,side*25,-16f,6f,jacket)
            }
            oval(14f,13f,21f,paint)
            line(-7f,30f,7f,30f,5f,0xff4b28)
            oval(18f,15f,5f,jacket)
            line(-13f,6f,13f,6f,5f,if (player) 0xffd339 else 0x8a8f95)
            oval(12f,12f,-7f,0x13131a)
            oval(9f,9f,-6f,if (player) 0xffca20 else 0xd6d2be)
            oval(5f,3f,-10f,0xfff8e6)
        }

        for (i in 0..10) {
            val rank = values.getValue("rank$i")
            val y = 70f+rank*94f
            val player = i==0
            if (player) {
                p.color = 0xc28a1d0d.toInt()
                c.drawRect(97f,y-43,590f,y+43,p)
                c.drawRect(650f,y-43,1143f,y+43,p)
            }
            label((rank+1).toString(),226f,y,player)
            bike(if (rank%2==0) 407f else 482f,y,player)
            rider(values,i)?.let { label(it,896f,y,player) }
        }
    }
}
