package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray

internal object LessonBoard {
    /** Four consecutive CI8 banks. The vertex lists skip transparent tiles. */
    fun compose(raw: ByteArray, layers: JSONArray, sizes: List<Int>, colors: IntArray): IntArray {
        val out = IntArray(640*480)
        var pos = 0
        for (i in 0..3) {
            val layer = layers.getJSONArray(i)
            val left = layer.getInt(0)
            val top = layer.getInt(1)
            val scale = layer.getInt(2)
            val w = layer.getInt(3)
            val h = layer.getInt(4)
            val places = layer.getJSONArray(5)
            require(scale in 1..2 && w in 1..32 && h in 1..32 && places.length()*w*h == sizes[i])
            for (j in 0 until places.length()) {
                val xy = places.getInt(j)
                for (y in 0 until h) for (x in 0 until w) {
                    val color = colors[i*256+(raw[pos++ xor 3].toInt() and 255)]
                    if (color ushr 24 == 0) continue
                    val u = left+(xy%640+x)*scale
                    val v = top+(xy/640+y)*scale
                    for (dy in 0 until scale) for (dx in 0 until scale)
                        if (u+dx in 0..639 && v+dy in 0..479) out[(v+dy)*640+u+dx] = color
                }
            }
        }
        return out
    }

    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        if (left < 0) c.drawBitmap(image,Rect(0,0,1,480),RectF(left,0f,0f,1080f),p)
        if (right > 1240) c.drawBitmap(image,Rect(639,0,640,480),RectF(1240f,0f,right,1080f),p)
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),p)
    }

    fun pieceShape() = Path().apply {
        moveTo(0f,-50f)
        lineTo(37f,-39f)
        lineTo(46f,50f)
        lineTo(-46f,50f)
        lineTo(-37f,-39f)
        close()
    }

    fun mark(c: Canvas, p: Paint, x: Float, y: Float) {
        c.save()
        c.translate(x+56,y+56)
        repeat(4) {
            p.color = 0xff241912.toInt()
            c.drawRect(-55f,-55f,-21f,-44f,p)
            c.drawRect(-55f,-55f,-44f,-21f,p)
            p.color = 0xfff5f6ff.toInt()
            c.drawRect(-53f,-53f,-23f,-46f,p)
            c.drawRect(-53f,-53f,-46f,-23f,p)
            c.rotate(90f)
        }
        c.restore()
    }
}
