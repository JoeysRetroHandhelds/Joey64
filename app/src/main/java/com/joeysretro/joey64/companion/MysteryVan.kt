package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Classic Creep Capers. The cartridge stores 480 samples across a 4:3 TV picture. */
internal object MysteryVan {
    private val grounds = java.util.WeakHashMap<Bitmap, Bitmap>()
    private val scenes = java.util.WeakHashMap<Bitmap, Bitmap>()

    private fun show(c: Canvas, source: Bitmap, title: Boolean) {
        val scene = scenes.getOrPut(source) {
            val raw = IntArray(480 * 240)
            source.getPixels(raw, 0, 480, 0, 0, 480, 240)
            if (!title) {
                // Each card includes its own curved silhouette and colored corners.
                // Keep all four edges so the complete illustration is visible.
                val pixels = IntArray(raw.size) { i ->
                    raw[if (i / 480 % 2 == 0) i else i xor 4] or -0x1000000
                }
                return@getOrPut Bitmap.createBitmap(pixels,480,240,Bitmap.Config.ARGB_8888)
            }
            // Exchange the two words of each odd-row TMEM group before resampling.
            // Only repeat background pixels outside the original picture.
            val pixels = IntArray(736 * 272)
            for (i in pixels.indices) {
                val col = i % 736 - 128
                val x = col.coerceIn(0, 479)
                val y = (i / 736 - 16).coerceIn(0, 239)
                val distance = kotlin.math.abs(col-x)
                val sample = when {
                    col < 0 -> minOf(25, distance/3)
                    col > 479 -> 479-minOf(15, distance/5)
                    else -> x
                }
                val word = if (y % 2 == 0) sample else (sample xor 4)
                val rgb = raw[y * 480 + word]
                // Fade the extra columns beyond the 4:3 frame on wider panels.
                val shade = 255-distance
                fun channel(bits: Int) = ((rgb ushr bits) and 255)*shade/255
                pixels[i] = 0xff000000.toInt() or (channel(16) shl 16) or
                    (channel(8) shl 8) or channel(0)
            }
            Bitmap.createBitmap(pixels, 736, 272, Bitmap.Config.ARGB_8888)
        }
        if (!title) {
            val half = maxOf(620f,c.clipBounds.width()/2f)
            val width = minOf(688f,half-26f)
            val height = width*.75f
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            // Carry the colors of this episode to the panel edges behind the complete card.
            val ground = grounds.getOrPut(scene) {
                val pixels = IntArray(480*240)
                scene.getPixels(pixels,0,480,0,0,480,240)
                val colors = IntArray(16*12)
                for (i in colors.indices) {
                    var r = 0
                    var g = 0
                    var b = 0
                    for (y in 0..19) for (x in 0..29) {
                        val rgb = pixels[(i/16*20+y)*480+i%16*30+x]
                        r += rgb ushr 16 and 255
                        g += rgb ushr 8 and 255
                        b += rgb and 255
                    }
                    colors[i] = -0x1000000 or (r/1400 shl 16) or (g/1400 shl 8) or (b/1400)
                }
                Bitmap.createBitmap(colors,16,12,Bitmap.Config.ARGB_8888)
            }
            val radius = maxOf(720f,half)
            c.drawBitmap(ground,null,RectF(620f-radius,540f-radius*.75f,620f+radius,540f+radius*.75f),paint)
            c.drawBitmap(scene,null,RectF(620f-width,540f-height,620f+width,540f+height),paint)
            return
        }
        val scale = 3f
        val w = 368f * scale
        val h = 204f * scale
        c.drawBitmap(scene, null, RectF(620f-w, 540f-h, 620f+w, 540f+h), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        show(c, mark, true)
        val indices = art.getValue("sub")
        val subtitle = scenes.getOrPut(indices) {
            val colors = IntArray(40)
            art.getValue("colors").getPixels(colors, 0, 40, 0, 0, 40, 1)
            // The last six columns are padding, outside the 250-pixel subtitle.
            val pixels = IntArray(250 * 32)
            indices.getPixels(pixels, 0, 250, 0, 0, 250, 32)
            for (i in pixels.indices) pixels[i] = colors[pixels[i] ushr 24]
            Bitmap.createBitmap(pixels, 250, 32, Bitmap.Config.ARGB_8888)
        }
        c.drawBitmap(subtitle, null, RectF(26f, 437f, 776f, 581f), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        // Match both the script count and the relocated table at its end.
        val offset = values.getValue("table") - values.getValue("base")
        val key = "episode"+values.getValue("count")+"_"+offset
        show(c, art[key] ?: return, false)
    }
}
