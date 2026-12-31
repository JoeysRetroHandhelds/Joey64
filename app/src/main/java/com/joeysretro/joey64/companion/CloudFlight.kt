package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import java.util.WeakHashMap
import kotlin.math.roundToInt

internal object CloudFlight {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private enum class Layer { STAR, SYMBOL, DIGIT, HEALTH }
    private val masks = WeakHashMap<Bitmap, Bitmap>()
    private val models = WeakHashMap<Bitmap, Bitmap>()

    private fun cutout(source: Bitmap, layer: Layer): Bitmap = masks.getOrPut(source) {
        val w = source.width
        val h = source.height
        require(w in 1..96 && h in 1..96)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val color = pixels[i]
            val r = color ushr 16 and 255
            val g = color ushr 8 and 255
            val b = color and 255
            val alpha = when (layer) {
                Layer.STAR -> minOf(r - b - 26, g - b - 12) * 11
                Layer.SYMBOL -> (255 - minOf(r, g, b)) * 2
                Layer.DIGIT -> (b - 30) * 255 / 210
                Layer.HEALTH -> (g - r + 22) * 10
            }
            val rgb = if (layer == Layer.DIGIT) 0xffffff else color and 0xffffff
            pixels[i] = rgb or (alpha.coerceIn(0, 255) shl 24)
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun image(c: Canvas, b: Bitmap, x: Float, y: Float, width: Float) {
        val h = width * b.height / b.width
        c.drawCenteredImage(b,null,x,y-h/2,width,h,ink)
    }

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        val bounds = c.clipBounds
        val width = maxOf(1480f, bounds.width().toFloat())
        image(c, art.getValue("sky"), 620f, 540f, width)
        val span = 768f - bounds.left
        image(c, art.getValue("rainbow"), 768f-span/2, 415f + span*.22f, span)
    }

    private fun badge(c: Canvas, art: Map<String, Bitmap>, left: Int, right: Int) {
        if (left == 0) return
        fun ring(radius: Float, color: Int) {
            ink.color = color
            c.drawCircle(805f, 789f, radius, ink)
        }
        val mixed = right != 0 && right != left
        val size = if (mixed) 142f else 115f
        ring(size, 0xff74345c.toInt())
        ring(size-8, 0xfffffcdf.toInt())
        ring(size-19, if (left == right) 0xffff9e31.toInt() else 0xff48bbd1.toInt())
        ring(size-30, 0xfffff3c4.toInt())
        ink.color = -1
        fun power(id: Int, x: Float) {
            image(c, cutout(art.getValue("power$id"), Layer.SYMBOL), x, 789f, if (mixed) 91f else 110f)
        }
        power(left, if (mixed) 755f else 805f)
        if (mixed) power(right, 855f)
    }

    private fun rider(c: Canvas, art: Map<String, Bitmap>, width: Float): Bitmap {
        val bank = art.getValue("model")
        val size = (c.height * (width/1080)).roundToInt().coerceIn(32,1536)
        return models[bank]?.takeIf { it.width == size }
            ?: CloudRider.render(bank, art.getValue("face"), size).also { models[bank] = it }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>) {
        image(c, cutout(art.getValue("cloudStar"), Layer.STAR), 620f, 858f, 469f)
        image(c, rider(c, art, 348f), 620f, 650f, 348f)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        background(c, art)
        val star = cutout(art.getValue("cloudStar"), Layer.STAR)
        image(c, star, 805f, 725f, 824f)
        val rider = rider(c, art, 538f)
        image(c, rider, 805f, 416f, 538f)
        image(c, rider, 118f, 119f, 149f)
        badge(c, art, values.getValue("left"), values.getValue("right"))
        val shard = cutout(art.getValue("diamond"), Layer.SYMBOL)
        image(c, shard, 123f, 277f, 119f)
        repeat(minOf(3, values.getValue("total"))) { i ->
            image(c, shard, 425f - 147f*i, 437f + i*i*21f, 85f - 11f*i)
        }
        fun count(n: Int, y: Float) {
            repeat(2) { i ->
                val key = (if (i == 0) n/10 else n%10).toString()
                val digit = cutout(art.getValue(key), Layer.DIGIT)
                val x = 243f + i*96f
                ink.colorFilter = android.graphics.PorterDuffColorFilter(
                    0xff23164c.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                // Offset the same mask in every direction so the counters
                // and open ends get the same border as the outer silhouette.
                for (dx in -1..1) for (dy in -1..1) {
                    if (dx != 0 || dy != 0) image(c, digit, x + dx*5, y + dy*5 + 1, 79f)
                }
                ink.colorFilter = null
                image(c, digit, x, y, 79f)
            }
        }
        count(values.getValue("spare"), 115f)
        count(values.getValue("total"), 277f)
        val hp = cutout(art.getValue("hp"), Layer.HEALTH)
        repeat(6) {
            ink.alpha = if (it < values.getValue("hp")) 255 else 65
            image(c, hp, 465f + 120f*it, 117f, 94f)
        }
        ink.alpha = 255
    }

    /** The three shards of the stage picked on the level map, each on its star: found ones in their own colour. */
    fun shards(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val bounds = c.clipBounds
        image(c, art.getValue("sky"), 620f, 540f, maxOf(1480f, bounds.width().toFloat()))
        // The cartridge keeps the left half of the rainbow; the game mirrors it.
        val half = 620f - bounds.left
        for (side in 0..1) {
            c.save()
            if (side == 1) { c.translate(1240f, 0f); c.scale(-1f, 1f) }
            image(c, art.getValue("rainbow"), 620f - half/2, 345f + half*.26f, half)
            c.restore()
        }
        val found = values.getValue("shard${values.getValue("mapWorld")*4 + values.getValue("mapStage")}")
        val star = cutout(art.getValue("cloudStar"), Layer.STAR)
        val shard = cutout(art.getValue("diamond"), Layer.SYMBOL)
        for (slot in 0..2) {
            val x = 620f + (slot-1)*375f
            val low = if (slot == 1) 0f else 145f
            image(c, star, x, 634f+low, 360f)
            if (found shr slot and 1 == 0) {
                ink.colorFilter = PorterDuffColorFilter(0xff4c5470.toInt(), PorterDuff.Mode.SRC_IN)
                ink.alpha = 150
            }
            image(c, shard, x, 392f+low, 300f)
            ink.colorFilter = null
            ink.alpha = 255
            ink.colorFilter = PorterDuffColorFilter(0xff33316b.toInt(), PorterDuff.Mode.SRC_IN)
            image(c, cutout(art.getValue((slot+1).toString()), Layer.DIGIT), x, 668f+low, 62f)
            ink.colorFilter = null
        }
    }
}
