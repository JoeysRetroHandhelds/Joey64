package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.WeakHashMap

internal object PodRace {
    private class Course(val path: Path, val scale: Float, val x: Float, val y: Float)

    // Each page owns its art. Drop the derived paths with it on a game switch.
    private val courses = WeakHashMap<Bitmap, Map<Int, Course>>()

    fun decode(source: ByteBuffer, spec: JSONObject, art: MutableMap<String, Bitmap>) {
        val base = spec.getString("podRace").toInt(16)
        val count = source.getInt(base)
        require(count in 1..128)
        val paths = mutableMapOf<Int, Course>()
        repeat(count) { slot ->
            val pos = base + source.getInt(base + 4 + slot * 4)
            val end = base + source.getInt(base + 8 + slot * 4)
            val n = source.getInt(pos + 4)
            require(n in 1..256 && end <= source.limit() && end - pos == 16 + n * 84)
            val start = pos + 16
            // Camera paths can be open. Race lines have a predecessor at the start.
            if (source.getShort(start + 2).toInt() == 0) return@repeat
            fun at(i: Int, off: Int) = source.getFloat(start + 84 * i + off).also {
                require(it.isFinite())
            }
            val left = (0 until n).minOf { at(it, 16) }
            val right = (0 until n).maxOf { at(it, 16) }
            val top = (0 until n).maxOf { at(it, 20) }
            val bottom = (0 until n).minOf { at(it, 20) }
            val scale = minOf(714f / (right - left), 371f / (top - bottom))
            if (!scale.isFinite()) return@repeat
            val ox = 620f - scale * (left + right) / 2f
            val oy = 501f + scale * (top + bottom) / 2f
            fun x(i: Int, off: Int) = ox + scale * at(i, off)
            fun y(i: Int, off: Int) = oy - scale * at(i, off)
            val path = Path()
            repeat(n) { i ->
                val row = start + 84 * i
                val branches = source.getShort(row).toInt()
                require(branches in 0..2)
                repeat(branches) { branch ->
                    val j = source.getShort(row + 4 + branch * 2).toInt()
                    require(j in 0 until n)
                    path.moveTo(x(i, 16), y(i, 20))
                    path.cubicTo(x(i, 52), y(i, 56), x(j, 40), y(j, 44), x(j, 16), y(j, 20))
                }
            }
            paths[slot] = Course(path, scale, ox, oy)
        }
        synchronized(courses) { courses[art.getValue("arc")] = paths }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        ink.shader = LinearGradient(0f, 0f, 0f, 1080f, 0xff07182c.toInt(), 0xff14465b.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(-342f, 0f, 1582f, 1080f, ink)
        ink.shader = null
        val hud = Path().apply {
            moveTo(-342f, 0f)
            lineTo(1582f, 0f)
            lineTo(1582f, 145f)
            lineTo(1190f, 145f)
            lineTo(1120f, 231f)
            lineTo(120f, 231f)
            lineTo(50f, 145f)
            lineTo(-342f, 145f)
            close()
        }
        ink.color = 0xff165e7a.toInt()
        c.drawPath(hud, ink)
        ink.color = 0xff60dec8.toInt()
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 5f
        c.drawPath(hud, ink)

        val key = values.getValue("routeId")
        val course = synchronized(courses) { courses[art.getValue("arc")]?.get(key) }
        if (course != null) {
            ink.strokeCap = Paint.Cap.ROUND
            fun trace(color: Int, width: Float) {
                ink.strokeWidth = width
                ink.color = color
                c.drawPath(course.path, ink)
            }
            trace(0x253dff98, 49f)
            trace(0x5545ffa1, 33f)
            trace(0xff53ff9c.toInt(), 18f)
            trace(0xffc4ffcd.toInt(), 5f)
            val x = course.x + course.scale * Float.fromBits(values.getValue("podX"))
            val y = course.y - course.scale * Float.fromBits(values.getValue("podY"))
            if (x in 170f..1070f && y in 254f..836f) {
                ink.style = Paint.Style.FILL
                val rivals = RivalMarkers(x, y, 12f, 31f)
                for (slot in 1 until (values["gridSize"] ?: 0)) {
                    if (!RivalMarkers.racing(values, slot)) continue
                    val rx = course.x + course.scale * Float.fromBits(values.getValue("rivalX$slot"))
                    val ry = course.y - course.scale * Float.fromBits(values.getValue("rivalY$slot"))
                    if (rx in 170f..1070f && ry in 254f..836f) rivals.add(rx, ry, 0xffff6953.toInt())
                }
                rivals.draw(c, ink, 0xffffd4a7.toInt())
                ink.color = 0xff051426.toInt()
                c.drawCircle(x, y, 26f, ink)
                ink.color = 0xffffd340.toInt()
                c.drawCircle(x, y, 18f, ink)
            }
        }
        ink.style = Paint.Style.FILL
        ink.color = -1
        c.drawBitmap(art.getValue("arc"), null, RectF(190f, 809f, 1050f, 973f), ink)
        // Trace the engine silhouette on the cartridge illustration in its native pixel coordinates.
        val engine = Path().apply {
            moveTo(46f, 144f)
            lineTo(56f, 124f)
            lineTo(83f, 117f)
            lineTo(123f, 135f)
            lineTo(135f, 152f)
            lineTo(193f, 188f)
            lineTo(198f, 215f)
            lineTo(187f, 225f)
            lineTo(133f, 188f)
            quadTo(124f, 207f, 95f, 205f)
            lineTo(120f, 266f)
            lineTo(95f, 260f)
            lineTo(58f, 184f)
            close()
        }
        repeat(2) { side ->
            c.save()
            if (side == 1) {
                c.translate(1240f, 0f)
                c.scale(-1f, 1f)
            }
            c.translate(-78f, 348f)
            c.scale(2.65f, 2.65f)
            c.clipPath(engine)
            c.drawBitmap(art.getValue("engine"), null, RectF(0f, 66f, 256f, 290f), ink)
            c.restore()
        }
    }
}
