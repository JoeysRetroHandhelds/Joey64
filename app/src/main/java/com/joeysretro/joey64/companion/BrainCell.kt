package com.joeysretro.joey64.companion

import android.graphics.*

internal object BrainCell {
    private fun chamber(c: Canvas): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = RadialGradient(620f,540f,940f,
            intArrayOf(0xff431366.toInt(),0xff190d32.toInt(),0xff050419.toInt()),
            floatArrayOf(0f,.63f,1f),Shader.TileMode.CLAMP)
        c.drawRect(-350f,0f,1590f,1080f,p)
        p.shader = null
        // Twisted folds run around the dark centre of Jim's brain.
        c.save()
        c.translate(620f,540f)
        c.scale(1.48f,1f)
        repeat(30) { i ->
            c.rotate(12f)
            val y = 454f + (i*73%61)
            val fold = Path().apply {
                moveTo(8f,920f)
                lineTo(-48f,780f)
                cubicTo(-120f,600f,104f,y+116f,0f,y)
            }
            p.style = Paint.Style.STROKE
            for ((width,ink) in listOf(124f to 0xff210928,108f to 0xff76153e,
                85f to 0xffbc3559,52f to 0xffeb656b,16f to 0xffffab83)) {
                p.color = ink.toInt()
                p.strokeWidth = width
                c.drawPath(fold,p)
                p.style = Paint.Style.FILL
                c.drawCircle(0f,y,width/2,p)
                p.style = Paint.Style.STROKE
            }
        }
        c.restore()
        p.style = Paint.Style.FILL
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = chamber(c)
        // The title is composited on black by the game.
        p.colorFilter = ColorMatrixColorFilter(floatArrayOf(
            1f,0f,0f,0f,0f, 0f,1f,0f,0f,0f, 0f,0f,1f,0f,0f, 10f,10f,10f,0f,0f))
        c.drawBitmap(mark,null,RectF(42f,241f,1198f,839f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = chamber(c)
        fun sprite(key: String, x: Float, y: Float, size: Float) {
            val im = art.getValue("@padded/"+key)
            val h = size*im.height/im.width
            c.drawCenteredImage(im,null,x,y-h/2,size,h,p)
        }
        fun cell(x: Float, key: String, count: Int, health: Boolean) {
            p.shader = RadialGradient(x,428f,241f,
                intArrayOf(0xff47cad3.toInt(),0xff164873.toInt(),0xff080e34.toInt(),
                    0xff5df8ca.toInt(),0xff071328.toInt()),
                floatArrayOf(0f,.64f,.91f,.97f,1f),Shader.TileMode.CLAMP)
            c.drawCircle(x,428f,241f,p)
            p.shader = null
            sprite(key,x,428f,if (health) 350f else 307f)
            val digits = count.toString()
            val step = 100f
            // Include the multiplication sign or percent sign in the row.
            // Its edges are the rotated arms or the two dots respectively.
            val extent = if (health) 38f else 35.34f
            val sign = if (health) digits.length*step else 0f
            val bounds = PageInk()
            bounds.add(sign-extent,2*extent,PageInk.Edges(0f,1f))
            digits.forEachIndexed { i,digit ->
                val center = (i+if (health) 0 else 1)*step
                bounds.add(art.getValue("@padded/"+digit),center-58,116f)
            }
            var at = bounds.shift(x)
            if (!health) {
                p.color = 0xfffff300.toInt()
                c.save()
                c.translate(at,764f)
                c.rotate(39f)
                c.drawRect(-39f,-8f,39f,8f,p)
                c.drawRect(-8f,-39f,8f,39f,p)
                c.restore()
                at += step
            }
            for (digit in digits) {
                val im = art.getValue("@padded/"+digit)
                val h = 116f*im.height/im.width
                c.drawBitmap(im,null,RectF(at-58,764f-h/2,at+58,764f+h/2),p)
                at += step
            }
            if (health) {
                p.color = 0xfffff300.toInt()
                c.drawCircle(at-25f,742f,13f,p)
                c.drawCircle(at+25f,786f,13f,p)
                c.save()
                c.translate(at,764f)
                c.rotate(33f)
                c.drawRect(-8f,-48f,8f,48f,p)
                c.restore()
            }
        }
        cell(353f,"jim",values.getValue("lives"),false)
        cell(887f,"health",values.getValue("hp"),true)
    }
}
