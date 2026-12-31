package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.*

internal object CourseRacers {
    // Course model bounds, minimap rotation and scale, then sprite origins for both directions.
    private class Projection(val left: Int, val top: Int, val depth: Int, angle: Int,
        val sx: Float, val sy: Float, val x: Int, val y: Int, val mx: Int, val my: Int) {
        val cos = cos(Math.toRadians(angle.toDouble())).toFloat()
        val sin = sin(Math.toRadians(angle.toDouble())).toFloat()
    }
    private val courses = mapOf(
        3 to Projection(-8252, -2266, 11715, 245, 1.090000033378601f, 1.090000033378601f, 23, 66, 27, 68),
        4 to Projection(-5445, -4040, 8626, 269, 1.1299999952316284f, 1.1299999952316284f, -7, 79, 50, 79),
        5 to Projection(-5918, -12559, 10511, 0, 1.559999942779541f, 1.4900000095367432f, -9, -11, 43, -11),
        6 to Projection(-6400, -5974, 12374, 0, 1.0f, 1.0f, -1, 4, 60, 3),
        7 to Projection(-5600, -3984, 7171, 89, 0.6000000238418579f, 0.6000000238418579f, 37, -3, 5, -4),
        8 to Projection(-5160, -5806, 10321, 0, 1.399999976158142f, 1.399999976158142f, -23, -7, 73, -11),
        9 to Projection(-4807, -3428, 6098, 269, 0.8100000023841858f, 0.8100000023841858f, -6, 84, 56, 84),
        11 to Projection(-6474, -7653, 12755, 272, 1.1399999856948853f, 1.1399999856948853f, -9, 59, 75, 60),
        14 to Projection(-6094, -12451, 10661, 179, 0.9100000262260437f, 0.9100000262260437f, 56, 55, 1, 55),
        18 to Projection(-5112, -3810, 10587, 294, 0.9100000262260437f, 0.9100000262260437f, -11, 43, 77, 43),
        20 to Projection(-4162, -7136, 11391, 270, 0.9700000286102295f, 0.9700000286102295f, 2, 37, 64, 37),
        21 to Projection(-7185, -5688, 9004, 90, 0.7200000286102295f, 0.7200000286102295f, 45, 3, 4, 1),
        23 to Projection(-3840, -7063, 10903, 177, 0.8700000047683716f, 0.8700000047683716f, 57, 45, 1, 46),
        24 to Projection(-7065, -13728, 14035, 0, 1.0399999618530273f, 1.0399999618530273f, -6, 2, 56, 3),
        29 to Projection(-4624, -7743, 19615, 268, 1.399999976158142f, 1.399999976158142f, -1, 42, 69, 42),
        30 to Projection(-4510, -4719, 9170, 269, 0.9900000095367432f, 0.9900000095367432f, 3, 52, 64, 54),
        31 to Projection(-4276, -8552, 12828, 0, 1.559999942779541f, 1.559999942779541f, -1, -24, 53, -25),
        32 to Projection(-3840, -3840, 6400, 269, 0.8700000047683716f, 0.8700000047683716f, -18, 70, 52, 68),
        33 to Projection(-3903, -8519, 9621, 105, 0.8999999761581421f, 0.8999999761581421f, 60, 3, -3, 3),
        34 to Projection(-729, -3872, 14191, 178, 1.0800000429153442f, 1.0800000429153442f, 40, 61, 2, 59),
    )

    fun mirrored(v: Map<String, Int>) = v["adventureTwo"] == 1 ||
        (v["tracks"] == 1 && v["trial"] == 0 && (v.getValue("magic") and 4) != 0)

    class Marker(val port: Int, val character: Int, val x: Float, val y: Float) {
        val size = when (port) { 0 -> 94f; -1 -> 68f; else -> 80f }
        var cx = x
        var cy = y
        val displaced get() = cx != x || cy != y
    }

    fun positions(v: Map<String, Int>, width: Int, height: Int, mirror: Boolean, shift: Float = 0f): List<Marker> {
        if (v["kind"] != 0) return emptyList()
        val p = courses[v["course"]] ?: return emptyList()
        val scale = 690f / max(width, height)
        return List(v.getValue("racers")) { i ->
            val dx = 60 * p.sx * (Float.fromBits(v.getValue("kartX$i")) - p.left) / p.depth
            val dz = 60 * p.sy * (Float.fromBits(v.getValue("kartZ$i")) - p.top) / p.depth
            val u = dx*p.cos - dz*p.sin
            val row = dx*p.sin + dz*p.cos
            val x = if (mirror) p.mx-u else p.x+u
            val y = row + if (mirror) p.my else p.y
            Marker(v.getValue("port$i"), v.getValue("character$i"),
                422f + shift + (x-width/2f)*scale, 432f + (y-height/2f)*scale)
        }
    }

    private val rays = List(24) {
        val angle = it * PI / 12
        cos(angle).toFloat() to sin(angle).toFloat()
    }
    private val distances = intArrayOf(68,83,99,120,145,167,188,216,244,270)

    fun arrange(points: List<Marker>): List<Marker> {
        val placed = ArrayList<Marker>(points.size)
        for (m in points.sortedWith(compareBy({ it.port < 0 }, { it.y }))) {
            val half = m.size/2
            fun free(x: Float, y: Float): Boolean {
                if (x < 18+half || x > 794-half || y < 15+half || y > 806-half) return false
                for (other in placed) {
                    val gap = half + other.size/2 + 9
                    if (abs(x-other.cx) < gap && abs(y-other.cy) < gap) return false
                }
                for (other in points) {
                    if (other === m && x == m.x && y == m.y) continue
                    if (abs(x-other.x) < half+13 && abs(y-other.y) < half+13) return false
                }
                return true
            }
            if (!free(m.x, m.y)) {
                var best = Float.MAX_VALUE
                val outward = if (m.x < 422) -65 else 65
                for (r in distances) {
                    if (r >= best) break
                    for ((a,b) in rays) {
                        val x = m.x + a*r
                        val y = m.y + b*r
                        val cost = r + .17f*abs(a*r-outward) + .09f*abs(b*r+40)
                        if (cost < best && free(x,y)) {
                            best = cost
                            m.cx = x
                            m.cy = y
                        }
                    }
                }
                if (best == Float.MAX_VALUE) continue
            }
            placed.add(m)
        }
        return placed
    }

    private val colors = intArrayOf(0xffa000, 0xffff00, 0x0080ff, 0xffffff, 0x00af00,
        0x00ff80, 0xff0000, 0xff80be, 0x808080, 0x0000ff)

    fun draw(c: Canvas, art: Map<String, Bitmap>, v: Map<String, Int>, map: Bitmap, mirror: Boolean, shift: Float) {
        // Apply the map's shift before enforcing the marker placement limits.
        val points = positions(v, map.width, map.height, mirror, shift)
        val multiplayer = points.count { it.port >= 0 } > 1
        val order = arrange(points).asReversed()
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val navy = 0xff071e32.toInt()
        for (m in order) if (m.displaced) {
            ink.color = navy
            ink.strokeWidth = 6.5f
            c.drawLine(m.x, m.y, m.cx, m.cy, ink)
            ink.color = if (m.port == 0) 0xffff6040.toInt() else 0xffffe493.toInt()
            ink.strokeWidth = 3f
            c.drawLine(m.x, m.y, m.cx, m.cy, ink)
        }
        for (m in order) if (m.displaced) {
            ink.color = navy
            c.drawCircle(m.x, m.y, 9.5f, ink)
            ink.color = if (m.port == 0) 0xffff502c.toInt() else colors[m.character] or 0xff000000.toInt()
            c.drawCircle(m.x, m.y, 6.5f, ink)
        }
        for (m in order) {
            val x = m.cx
            val y = m.cy
            fun frame(radius: Float, color: Int) {
                ink.color = color
                c.drawRoundRect(x-radius, y-radius, x+radius, y+radius, 12f, 12f, ink)
            }
            frame(m.size/2+2, navy)
            frame(m.size/2, when (m.port) {
                0 -> 0xffffda32.toInt()
                -1 -> 0xffd6ecf3.toInt()
                else -> 0xff5dfaff.toInt()
            })
            val r = m.size/2 - when (m.port) { 0 -> 7.5f; -1 -> 2.5f; else -> 5.5f }
            c.drawBitmap(art.getValue("portrait${m.character}"), null, RectF(x-r,y-r,x+r,y+r), ink)
            if (multiplayer && m.port >= 0) {
                val u = x + r*.88f
                val z = y + r*.84f
                ink.color = 0xfffff3b1.toInt()
                c.drawCircle(u,z,16f,ink)
                ink.color = 0xff143461.toInt()
                c.drawCircle(u,z,14.5f,ink)
                c.drawBitmap(art.getValue((m.port+1).toString()), null, RectF(u-12.5f,z-12.5f,u+12.5f,z+12.5f), ink)
            }
        }
    }
}
