package com.joeysretro.joey64.companion

import android.graphics.*

/** First-floor plaza. The camera looks along the diagonal of the actor grid. */
internal object CubeArena {
    private const val dark = 0xff11233a.toInt()
    private const val yellow = 0xffffda36.toInt()
    private val residents = mapOf(
        7 to 6, 8 to 0, 10 to 25, 11 to 1, 12 to 11, 13 to 39, 14 to 39,
        15 to 4, 16 to 4, 17 to 7, 18 to 12, 19 to 7, 20 to 4, 21 to 4,
        23 to 9, 24 to 13
    )

    private fun rail(c: Canvas, p: Paint) {
        p.shader = LinearGradient(0f,0f,0f,72f,0xff758cae.toInt(),dark,Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,72f,p)
        p.shader = null
        p.color = dark
        c.drawRect(-340f,63f,1580f,72f,p)
        for (i in -14..14) {
            val x = 620f+i*64
            p.color = if (i in -2..2) yellow else 0xff273651.toInt()
            c.drawPath(Path().apply {
                moveTo(x-10,15f)
                lineTo(x+24,15f)
                lineTo(x+10,47f)
                lineTo(x-24,47f)
                close()
            },p)
        }
    }

    private fun frame(c: Canvas, p: Paint) {
        rail(c,p)
        c.save()
        c.translate(1240f,1080f)
        c.rotate(180f)
        rail(c,p)
        c.restore()
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = LinearGradient(0f,72f,0f,1008f,0xff054e97.toInt(),0xff12c3de.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.shader = null
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f,540f)
            c.scale(side,1f)
            p.color = dark
            c.drawRect(596f,-468f,634f,468f,p)
            p.color = yellow
            c.drawRect(612f,-468f,620f,468f,p)
            c.restore()
        }
        p.color = Color.WHITE
        c.drawBitmap(mark,null,RectF(20f,90f,1220f,990f),p)
        p.color = dark
        c.drawRect(20f,72f,1220f,90f,p)
        c.drawRect(20f,990f,1220f,1008f,p)
        frame(c,p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun diamond(x: Float, y: Float, w: Float, h: Float, color: Int) {
            p.color = color
            c.drawPath(Path().apply {
                moveTo(x,y-h)
                lineTo(x+w,y)
                lineTo(x,y+h)
                lineTo(x-w,y)
                close()
            },p)
        }
        fun pin(x: Float, y: Float) {
            diamond(x,y,15f,15f,dark)
            diamond(x,y,12f,12f,Color.WHITE)
            diamond(x,y,9f,9f,0xffed282f.toInt())
        }
        fun sprite(id: Int, x: Float, y: Float, h: Float) {
            val image = art.getValue("actor$id")
            val w = h*image.width/image.height
            p.color = Color.WHITE
            c.drawBitmap(image,null,RectF(x-w/2,y-h/2,x+w/2,y+h/2),p)
        }
        fun east(x: Float,z: Float) = 620f+(x-z-1f)*28
        fun down(x: Float,z: Float) = 540f+(x+z-47f)*22
        p.color = 0xff80b9aa.toInt()
        c.drawRect(-340f,0f,1580f,1080f,p)
        for (i in -19..19) for (j in -16..16) {
            if ((i+j)%2==0) diamond(620f+i*56,540f+j*44,56f,44f,if (i%2==0) 0xff96c4ad.toInt() else 0xffafd2b1.toInt())
        }
        // Entry mat and the two stairways flank the checkerboard floor.
        diamond(716f,940f,140f,60f,0xff236456.toInt())
        diamond(716f,940f,119f,49f,0xff31845e.toInt())
        for (i in 0..8) {
            for (side in listOf(-1f,1f)) {
                val x = (if (side>0) 1040f else 490f)+side*14*i
                val y = (if (side>0) 768f else 252f)-16*i
                p.color = dark
                c.drawRect(x-56,y,x+56,y+19,p)
                p.color = 0xff908e86.toInt()
                c.drawRect(x-53,y,x+53,y+16,p)
                p.color = 0xffe6e0ca.toInt()
                c.drawRect(x-53,y,x+53,y+6,p)
            }
        }
        // The two arena participants are absent from the crowd.
        val ringX = east(25f,10f)
        val ringY = down(25f,10f)-34
        diamond(ringX,ringY+13,121f,93f,dark)
        diamond(ringX,ringY,121f,93f,0xff4d6b57.toInt())
        diamond(ringX,ringY,106f,81f,0xffb8f15b.toInt())
        diamond(ringX,ringY,97f,74f,0xff487930.toInt())
        diamond(ringX,ringY,62f,48f,0xffd993ee.toInt())
        // The player location uses hundredths of the units in the resident table.
        val x = Float.fromBits(values.getValue("x"))/100f
        val z = Float.fromBits(values.getValue("z"))/100f
        val playerX = east(x,z).coerceIn(24f,1216f)
        val playerY = down(x,z).coerceIn(96f,984f)
        for ((slot,id) in residents) {
            val actorX = Float.fromBits(values.getValue("east$slot"))
            val actorZ = Float.fromBits(values.getValue("south$slot"))
            // Keep the marker fixed. Make room for it on every side of the speaker.
            val dx = east(actorX,actorZ)-playerX
            val dy = down(actorX,actorZ)-playerY
            val distance = kotlin.math.sqrt(dx*dx+dy*dy)
            val shift = (45f-distance).coerceIn(0f,18f)
            val unit = maxOf(distance,1f)
            val u = playerX+dx+shift*dx/unit
            val v = playerY+dy+shift*dy/unit
            val h = (distance-5f).coerceIn(36f,53f)
            p.color = 0x65436156
            c.drawOval(RectF(u-h*.4f,v+h*.36f,u+h*.4f,v+h*.60f),p)
            if (values.getValue("talk$slot")==1) {
                p.color = yellow
                c.drawCircle(u,v,33f,p)
            }
            sprite(id,u,v,h)
        }
        pin(playerX,playerY)
        val badge = 172f
        p.color = dark
        c.drawCircle(badge,839f,107f,p)
        p.color = 0xffceeefe.toInt()
        c.drawCircle(badge,839f,98f,p)
        sprite(32,badge,815f,122f)
        pin(badge,905f)
        frame(c,p)
    }
}
