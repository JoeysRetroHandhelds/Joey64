package com.joeysretro.joey64.companion

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A fresh layout for each reading. Keep the gold marker on its exact position. */
internal class RivalMarkers(
    private val playerX: Float, private val playerY: Float,
    private val radius: Float, private val clearance: Float
) {
    class Dot(val x: Float, val y: Float, val atX: Float, val atY: Float, val color: Int)
    private val dots = mutableListOf<Dot>()

    fun add(x: Float, y: Float, color: Int): Dot? {
        fun square(a: Float) = a * a
        for (step in 0..10) {
            val distance = step * radius * .78f
            for (k in 0 until if (step == 0) 1 else 24) {
                val cx = x + distance * dx[k]
                val cy = y + distance * dy[k]
                if (cx !in radius..(1240f - radius) || cy !in (170f + radius)..(1080f - radius)) continue
                if (square(cx - playerX) + square(cy - playerY) < square(radius + clearance)) continue
                if (dots.any { square(cx - it.x) + square(cy - it.y) < square(2 * radius + 3) }) continue
                return Dot(cx, cy, x, y, color).also { dots.add(it) }
            }
        }
        return null
    }

    fun draw(canvas: Canvas, paint: Paint, rim: Int) {
        val width = paint.strokeWidth
        for (dot in dots) with(dot) {
            if (x != atX || y != atY) {
                paint.strokeWidth = 5f
                paint.color = 0xff001126.toInt()
                canvas.drawLine(atX, atY, x, y, paint)
                paint.strokeWidth = 2f
                paint.color = 0xffffe6ae.toInt()
                canvas.drawLine(atX, atY, x, y, paint)
                paint.color = 0xff182130.toInt()
                canvas.drawCircle(atX, atY, 4f, paint)
            }
        }
        paint.strokeWidth = width
        for (dot in dots) with(dot) {
            paint.color = 0xff041422.toInt()
            canvas.drawCircle(x, y, radius, paint)
            paint.color = rim
            canvas.drawCircle(x, y, radius - 3, paint)
            paint.color = color
            canvas.drawCircle(x, y, radius - 5, paint)
        }
    }

    companion object {
        private val dx = FloatArray(24) { cos(it * PI / 12).toFloat() }
        private val dy = FloatArray(24) { sin(it * PI / 12).toFloat() }

        // Both time trials and split screen have no place number. Keep the second local driver.
        fun racing(v: Map<String, Int>, slot: Int) = when (v["driverType$slot"]) {
            0x4c6f636c -> true
            0x41414949 -> v["position"] in 1..12
            else -> false
        }

        fun spriteColor(v: Map<String, Int>, slot: Int): Int? {
            val sprite = v.getValue("sprite")
            val rival = v.getValue("sprite$slot")
            if (rival != sprite && rival != sprite + 12) return null
            val xy = v.getValue("rivalXY$slot")
            if (xy ushr 16 !in 16..95 || xy and 65535 !in 66..167) return null
            val rgba = v.getValue("rgba$slot")
            if (rgba and 255 == 0) return null
            return (rgba ushr 8) or 0xff000000.toInt()
        }
    }
}
