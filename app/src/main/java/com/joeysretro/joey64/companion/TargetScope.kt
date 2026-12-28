package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Shadows cockpit. The sight is a fixed bezel, with no implied enemy positions. */
internal object TargetScope {
    private val stars = FloatArray(550 * 2).apply {
        val random = java.util.Random(64)
        for (i in indices step 2) {
            this[i] = random.nextFloat() * 1920 - 340
            this[i + 1] = random.nextFloat() * 780
        }
    }
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    @Suppress("UNUSED_PARAMETER")
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        background(c, art)
    }

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        c.drawColor(0xff020610.toInt())
        val p = pen
        p.style = Paint.Style.STROKE
        p.color = 0xff879ec5.toInt()
        p.strokeWidth = 2f
        c.drawPoints(stars, p)
        p.color = 0xfff6faff.toInt()
        p.strokeWidth = 4f
        c.drawPoints(stars, 0, 86, p)

        c.save()
        c.translate(620f, 350f)
        p.style = Paint.Style.FILL
        p.color = 0xf0061220.toInt()
        c.drawCircle(0f, 0f, 293f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = 0xff306889.toInt()
        c.drawCircle(0f, 0f, 292f, p)
        repeat(120) { i ->
            val major = i % 5 == 0
            p.color = if (major) 0xffbdf8fa.toInt() else 0xff448ead.toInt()
            c.drawLine(304f, 0f, if (major) 326f else 313f, 0f, p)
            c.rotate(3f)
        }
        p.color = 0xff70ebde.toInt()
        p.strokeWidth = 8f
        repeat(4) {
            c.drawArc(-278f, -278f, 278f, 278f, 9f, 72f, false, p)
            c.drawLine(265f, 0f, 327f, 0f, p)
            c.rotate(90f)
        }
        repeat(2) {
            p.color = 0xff85ebe3.toInt()
            p.strokeWidth = 4f
            c.drawLine(356f, 0f, 564f, 0f, p)
            repeat(6) { i ->
                val x = 380f + i * 33
                val h = 51f - i * 7
                c.drawLine(x, -h, x, h, p)
            }
            p.color = 0xffff673c.toInt()
            p.strokeWidth = 9f
            c.drawLine(248f, 0f, 266f, 0f, p)
            c.rotate(180f)
        }
        c.restore()

        // Crop the padded edge tiles and keep the three instrument wells in view.
        p.style = Paint.Style.FILL
        p.color = -1
        val cockpit = art.getValue("cockpit")
        val edges = c.clipBounds
        c.drawBitmap(cockpit, Rect(0, 0, 400, 93), RectF(-136f, 708f, 1464f, 1080f), p)
        // Continue only the cabin trim beyond the original windshield on wide screens.
        if (edges.left < -136 || edges.right > 1464) {
            c.save()
            c.scale(-1f, 1f)
            c.drawBitmap(cockpit, Rect(0, 0, 51, 93), RectF(136f, 708f, 340f, 1080f), p)
            c.drawBitmap(cockpit, Rect(371, 0, 400, 93), RectF(-1580f, 708f, -1464f, 1080f), p)
            c.restore()
        }
    }
}
