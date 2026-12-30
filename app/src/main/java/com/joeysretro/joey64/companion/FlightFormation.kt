package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.random.Random

/** Squadron diagram in the page's 1240 by 1080 coordinate system. */
internal object FlightFormation {
    private val stars = Random(64).let { rng ->
        List(3) { layer ->
            FloatArray(2 * (400 shr layer)) { i -> rng.nextFloat() * if (i % 2 == 0) 1920 else 1080 }
        }
    }
    private val sky = LinearGradient(0f, 0f, 340f, 1080f,
        0xff040517.toInt(), 0xff222056.toInt(), Shader.TileMode.CLAMP)
    private val horizon = RadialGradient(620f, 1800f, 970f,
        intArrayOf(0xff102455.toInt(), 0xff10618a.toInt(), 0xff42dce5.toInt(),
            0xffc6ffff.toInt(), 0x883aabff.toInt(), 0x003aabff),
        floatArrayOf(0f, .79f, .925f, .93f, .935f, 1f), Shader.TileMode.CLAMP)
    private val spectrum = intArrayOf(0xffff4622.toInt(), 0xffffaa07.toInt(),
        0xffffe54a.toInt(), 0xff6194ff.toInt())

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        sky(c)
        val ship = art.getValue("ship")
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun fly(x: Float, y: Float, width: Float, angle: Float) {
            c.save()
            c.translate(x,y)
            c.rotate(angle)
            val h = width*ship.height/ship.width
            c.drawBitmap(ship,null,RectF(-width/2,-h/2,width/2,h/2),paint)
            c.restore()
        }
        fly(620f,193f,457f,0f)
        fly(238f,337f,343f,15f)
        fly(1002f,337f,343f,-15f)
        fly(620f,874f,345f,0f)
    }

    private fun sky(c: Canvas) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG)
        pen.shader = sky
        c.drawRect(-340f, 0f, 1580f, 1080f, pen)
        pen.shader = null
        c.save()
        c.translate(-340f,0f)
        stars.forEachIndexed { i, points ->
            pen.strokeWidth = 1.4f + i
            pen.color = if (i == 2) Color.WHITE else 0x99c3cbff.toInt()
            c.drawPoints(points, pen)
        }
        c.restore()
        pen.shader = horizon
        c.drawRect(-340f, 830f, 1580f, 1080f, pen)
        pen.shader = null

    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        sky(c)
        fun sprite(key: String, x: Float, y: Float, h: Float, opacity: Int = 255) {
            val tile = art.getValue(key)
            val w = h * tile.width / tile.height
            pen.alpha = opacity
            c.drawCenteredImage(tile,null,x,y-h/2,w,h,pen)
        }
        fun number(key: String, x: Float, y: Float) {
            values.getValue(key).toString().forEachIndexed { i, digit ->
                sprite(digit.toString(), x + i*61, y, 58f)
            }
        }
        fun pilot(key: String, x: Float, y: Float, h: Float, tint: Int, active: Boolean) {
            pen.color = tint
            pen.alpha = if (active) 255 else 110
            val r = h/2 + 4
            c.drawRect(x-r, y-r, x+r, y+r, pen)
            pen.color = Color.BLACK
            c.drawRect(x-h/2, y-h/2, x+h/2, y+h/2, pen)
            sprite(key, x, y, h, if (active) 255 else 90)
            if (key != "pilot") {
                sprite(key+"Name", x, y+h/2+28, 30f)
            }
        }
        fun craft(x: Float, y: Float, scale: Float, shield: Int, max: Int = 255) {
            c.save()
            c.translate(x, y)
            c.scale(scale, scale)
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = 19f
            val arc = RectF(-215f, -240f, 215f, 190f)
            val count = 36
            val lit = if (shield == 0) 0 else ((shield * count + max/2) / max).coerceIn(1, count)
            repeat(count) { i ->
                pen.color = if (i >= lit) 0xff353956.toInt() else {
                    val t = i * 3f / count
                    ramp(t)
                }
                c.drawArc(arc, 198f + i*4, 3.25f, false, pen)
            }
            pen.style = Paint.Style.FILL
            sprite("ship", 0f, -32f, 264f, if (shield > 0) 255 else 75)
            c.restore()
        }
        fun wingman(key: String, x: Float, y: Float, tint: Int) {
            val shield = values.getValue(key)
            pilot(key, x, y, 120f, tint, shield > 0)
            craft(x, y+320, .78f, shield)
        }
        pilot("pilot", 620f, 94f, 148f, 0xffffc31a.toInt(), true)
        craft(620f, 444f, 1f, values.getValue("shield0"), values.getValue("capacity"))
        wingman("wing3", 220f, 331f, 0xffef4934.toInt())
        wingman("wing1", 1020f, 331f, 0xff3665ef.toInt())
        wingman("wing2", 620f, 635f, 0xff26c26c.toInt())
        sprite("life", 78f, 85f, 67f)
        number("lives", 164f, 85f)
        sprite("bomb", 1060f, 88f, 75f)
        number("bombs", 1150f, 85f)
        val hits = PageStrip(c,pen)
        fun hitTile(key: String, x: Float, h: Float) {
            val tile = art.getValue(key)
            val w = h * tile.width / tile.height
            hits.tile(tile,x-w/2,802f-h/2,w,h)
        }
        hitTile("hit",0f,37f)
        values.getValue("hits").toString().forEachIndexed { i, ch ->
            hitTile(ch.toString(),118f+i*61,58f)
        }
        hits.draw(1043f)
        val rings = values.getValue("rings")
        repeat(3) { i ->
            val x = 956f + i*87
            if (i < rings % 3) {
                pen.style = Paint.Style.STROKE
                pen.strokeWidth = 11f
                pen.color = 0xffffcf24.toInt()
                c.drawArc(RectF(x-27, 865f, x+27, 919f), 0f, 360f, false, pen)
                pen.style = Paint.Style.FILL
            } else sprite("slot", x, 892f, 75f, 205)
        }
    }

    private fun ramp(t: Float): Int {
        val i = t.toInt()
        val a = spectrum[i]
        val b = spectrum[i+1]
        fun channel(shift: Int): Int {
            val start = (a shr shift) and 255
            return start + ((((b shr shift) and 255) - start) * (t-i)).toInt()
        }
        return Color.rgb(channel(16), channel(8), channel(0))
    }
}
