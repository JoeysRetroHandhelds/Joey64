package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.*
import kotlin.random.Random

/** Arena coordinates use the game's X/Z plane. Keep each pilot's colour and corner fixed. */
internal object VersusRadar {
    private val faces = arrayOf("pilot", "wing3", "wing2", "wing1")
    private val colours = intArrayOf(0xffcc19, 0xfb504d, 0x60ff61, 0x599dff)
    private val shields = intArrayOf(0xff422c, 0xff932b, 0xffe049, 0x4c80ff)
    private val stars = intArrayOf(0x606894, 0x505285, 0xadbfea)
    private val horizon = intArrayOf(1640, 1630, 1625, 1616, 1570, 1490, 1470)
    private val atmosphere = intArrayOf(0x4a61b0, 0xacffff, 0x3cc1eb, 0x166498, 0x17477d, 0x132855, 0x11173c)
    private val galaxy = Random(617).let { random ->
        Array(3) { FloatArray(1400) { random.nextFloat() * if (it % 2 == 0) 1920f else 1080f } }
    }
    private val sky by lazy {
        RadialGradient(620f, 540f, 1060f, 0xff121854.toInt(), 0xff05051c.toInt(), Shader.TileMode.CLAMP)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun ink(tint: Int, width: Float = 0f): Paint {
            paint.color = tint or (255 shl 24)
            paint.style = if (width == 0f) Paint.Style.FILL else Paint.Style.STROKE
            paint.strokeWidth = width
            return paint
        }
        paint.shader = sky
        c.drawPaint(paint)
        paint.shader = null
        c.save()
        c.translate(-340f, 0f)
        for (i in stars.indices) c.drawPoints(galaxy[i], ink(stars[i], i + 1f))
        c.restore()
        for (i in horizon.indices) c.drawCircle(620f, 2430f, horizon[i].toFloat(), ink(atmosphere[i]))
        c.drawCircle(620f, 540f, 503f, ink(0x070726))
        c.drawCircle(620f, 540f, 500f, ink(0x393f78, 6f))
        c.drawCircle(620f, 540f, 484f, ink(0x10174a))
        c.drawCircle(620f, 540f, 483f, ink(0x82c6f6, 3f))
        c.save()
        c.translate(620f, 540f)
        for (i in 0 until 120) {
            val major = i % 5 == 0
            c.drawLine(if (major) 462f else 476f, 0f, 484f, 0f, ink(0xadcbf9, if (major) 6f else 3f))
            c.rotate(3f)
        }
        for (i in 1..5) c.drawCircle(0f, 0f, 90f*i, ink(0x285592, 3f))
        repeat(8) {
            c.drawLine(0f, 0f, 450f, 0f, ink(0x23477e, 3f))
            c.rotate(45f)
        }
        c.restore()
        c.drawCircle(620f, 540f, 11f, ink(0xbfeaff))
        val box = RectF()
        for (i in faces.indices) {
            val hp = values["hp$i"] ?: continue
            val x = if (i % 2 == 0) 190f else 1050f
            val y = if (i < 2) 210f else 870f
            c.drawCircle(x, y, 174f, ink(0x020726))
            c.drawCircle(x, y, 171f, ink(0x485992, 6f))
            box.set(x-137, y-137, x+137, y+137)
            c.drawArc(box, -235f, 290f, false, ink(0x243468, 28f))
            repeat((hp.coerceIn(0, 255)*24 + 127)/255) { n ->
                c.drawArc(box, -235f + 290f*n/24, 10f, false, ink(shields[n/6], 28f))
            }
            box.set(x-79, y-79, x+79, y+79)
            c.drawBitmap(art.getValue(faces[i]), null, box, ink(0xffffff))
        }
        for (i in faces.indices) {
            if (values["hp$i"] == 0) continue // awaiting respawn
            val x = Float.fromBits(values["x$i"] ?: continue)
            val z = Float.fromBits(values.getValue("z$i"))
            val scale = min(.026f, 405f / max(1f, hypot(x, z)))
            val u = 620f + x*scale
            val v = 540f + z*scale
            c.drawCircle(u, v, 38f, ink(0x060d2e))
            c.drawCircle(u, v, 35f, ink(colours[i], 6f))
            c.drawCircle(u, v, 19f, ink(colours[i]))
        }
    }
}
