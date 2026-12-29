package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/** Follow the left and right HUD totals, including when the player joins the right team. */
internal object Hardwood {
    // The score tiles and ball move by different amounts. All four HUD
    // markers must belong to one observed allocation.
    fun active(row: Map<String, Int>): Boolean =
        (row["scores"] == 4353 && row["panel"] == 3584 && row["ball"] == 14112 && row["quarter"] == 12593) ||
        (row["scores2"] == 4353 && row["panel2"] == 3584 && row["ball2"] == 14112 && row["quarter2"] == 12593)

    private fun backdrop(c:Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun plank(x:Int,y:Int,w:Int,a:Long,z:Long=a) {
            p.shader = LinearGradient(0f,y.toFloat(),0f,y+68f,a.toInt(),z.toInt(),Shader.TileMode.CLAMP)
            c.drawRect(x.toFloat(),y.toFloat(),x+w.toFloat(),y+68f,p)
        }
        c.drawColor(0xff080419.toInt())
        for (i in 0..14) {
            val y = i*72
            plank(-360,y,1960,0xff54213d,0xff2c122a)
            for (j in 0..4) plank(-350+j*440+i%3*146,y,4,0xff160e26)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        backdrop(c)
        val frame = Paint(Paint.ANTI_ALIAS_FLAG)
        frame.color = 0xff080419.toInt()
        c.drawRect(-18f,57f,1258f,1023f,frame)
        frame.color = 0xffa884ff.toInt()
        c.drawRect(-6f,69f,1246f,1011f,frame)
        frame.color = 0xff080419.toInt()
        c.drawRect(0f,75f,1240f,1005f,frame)
        c.drawBitmap(mark,null,RectF(0f,75f,1240f,1005f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun band(x:Int,y:Int,w:Int,h:Int,r:Int,a:Long,z:Long=a) {
            p.shader = LinearGradient(0f,y.toFloat(),0f,(y+h).toFloat(),a.toInt(),z.toInt(),Shader.TileMode.CLAMP)
            c.drawRoundRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),r.toFloat(),r.toFloat(),p)
        }
        backdrop(c)
        band(16,248,1208,734,56,0xff1e072c)
        band(26,258,1188,714,48,0xffa884ff,0xff4938be)
        band(35,267,1170,696,40,0xff570ea4,0xff1c0756)
        band(50,282,1140,666,32,0xff1d0436,0xff300759)
        for (i in 0..22) {
            for (y in listOf(329,901)) {
                val x = 92+i*48
                band(x-13,y-13,26,26,13,0xff180831)
                band(x-9,y-9,18,18,9,0xfffffc87,0xffef6a16)
            }
        }
        val pixels = Paint().apply { color = -1 }
        for (side in 0..1) {
            val x = 342+556*side
            val left = side==0
            band(x-264,380,528,470,28,if (left) 0xff32deff else 0xffff7148,
                if (left) 0xff3020df else 0xffae061a)
            band(x-252,392,504,446,20,0xff030318)
            val score = values.getValue(if (left) "home" else "away").toString()
            fun blankColumns(digit:Char) = when (digit) {
                '1' -> 3
                '3' -> 1
                else -> 0
            }
            val columns = score.sumOf { 5-blankColumns(it) } + score.lastIndex
            var start = x - columns*21f
            for (digit in score) {
                val origin = start-blankColumns(digit)*42
                start = origin+252
                c.drawBitmap(lit(art.getValue(digit.toString())),null,
                    RectF(origin,468f,origin+210,762f),pixels)
            }
        }
        // The game's ball hangs from the upper edge, flush with the trim.
        c.drawBitmap(art.getValue("ball"),null,RectF(446f,15f,794f,225f),Paint(Paint.FILTER_BITMAP_FLAG))
        band(-360,0,1960,16,0,0xfff8cd53,0xffaa411b)
    }

    // Keep only lit pixels, then scale the whole glyph so fractional sizes have no seams.
    private val masks = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun lit(source:Bitmap):Bitmap = synchronized(masks) {
        masks.getOrPut(source) {
            val pixels = IntArray(35)
            source.getPixels(pixels,0,5,0,0,5,7)
            for (i in pixels.indices) if (pixels[i] != -1) pixels[i] = 0
            Bitmap.createBitmap(pixels,5,7,Bitmap.Config.ARGB_8888)
        }
    }
}
