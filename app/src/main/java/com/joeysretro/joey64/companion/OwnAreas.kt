package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * The page of a hack with areas of its own: the area's name in the game's dialog letters, its ground from above with
 * the player on it, its stars in the game's order, and the counters. "levelAreas" has one entry for each area, by level
 * times 8 plus area.
 */
internal object OwnAreas {
    const val GROUND = "@ground"
    private const val SPACE = 158
    private const val END = 255
    private const val CELL = 16
    private const val WORD_GAP = 5f
    private const val LETTER_GAP = 1.1f

    fun key(row: Map<String, Int>) = (row["level"] ?: 0) * 8 + (row["area"] ?: 0)

    private fun JSONObject.at(name: String) = getString(name).toInt(16)

    /** The names, as codes of the game's font, and the letters they use. */
    fun names(rom: ByteBuffer, data: ByteBuffer, spec: JSONObject, art: MutableMap<String, Bitmap>): JSONObject {
        val areas = spec.getJSONObject("areas")
        val font = spec.getInt("font")
        val result = JSONObject()
        for (id in areas.keys()) {
            var at = areas.getJSONObject(id).optString("name").ifEmpty { null }?.toInt(16) ?: continue
            val codes = mutableListOf<Int>()
            while (true) {
                val code = rom.get(at++).toInt() and 255
                if (code == END) break
                require(codes.size < 64)
                codes += code
            }
            val name = codes.dropWhile { it == SPACE }.dropLastWhile { it == SPACE }
            require(name.isNotEmpty())
            for (code in name) if (code != SPACE) CourseStars.glyph(data, font, code, art, false)
            result.put(id, JSONArray(name))
        }
        return result
    }

    /** The title's room without its sign, and the sign. */
    fun title(data: ByteBuffer, spec: JSONObject, art: MutableMap<String, Bitmap>) {
        fun textures(name: String) = spec.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it).toInt(16) }.toSet() }
        val sign = textures("sign")
        val away = textures("away")
        val lists = spec.getJSONArray("lists")
        val eye = spec.getJSONArray("eye")
        art["room"] = OwnGround(data) { it in sign || it in away }.seen(lists, eye, 1920, 1080)
        val whole = OwnGround(data) { it !in sign }.seen(lists, eye, 1920, 1080)
        val row = IntArray(1920)
        var left = 1920; var right = -1; var top = 1080; var bottom = -1
        for (y in 0 until 1080) {
            whole.getPixels(row, 0, 1920, 0, y, 1920, 1)
            for (x in 0 until 1920) if (row[x] ushr 24 != 0) {
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
            }
        }
        require(right > left && bottom > top)
        art["logo"] = Bitmap.createBitmap(whole, left, top, right - left + 1, bottom - top + 1)
    }

    /** Every area's block, packed, and the two pictures made from it when the player gets there. */
    fun prepare(spec: JSONObject, rom: ByteArray): Triple<Map<Int, () -> Bitmap>, Map<Int, () -> Bitmap>, Int> {
        val blocks = mutableMapOf<Int, ByteArray>()
        fun block(start: Int, size: Int): () -> ByteBuffer {
            require(size in 1..2097152 && start in 0..rom.size - size)
            val packed = blocks.getOrPut(start) { deflate(rom, start, size) }
            return { inflate(packed, size) }
        }
        val behind = mutableMapOf<Int, () -> Bitmap>()
        val grounds = mutableMapOf<Int, () -> Bitmap>()
        val areas = spec.getJSONObject("areas")
        for (id in areas.keys()) {
            val area = areas.getJSONObject(id)
            val data = block(area.at("rom"), area.getInt("size"))
            val lists = area.getJSONArray("lists")
            val view = area.getJSONArray("view")
            val low = area.optDouble("low", -1e9).toFloat()
            fun side(i: Int) = view.getDouble(i)
            val box = box(view)
            grounds[id.toInt()] = { OwnGround(data()).above(lists, view, box.first, box.second, low) }
            val sky = area.optJSONArray("sky")
            behind[id.toInt()] = if (sky != null) {
                val start = sky.getString(0).toInt(16)
                val picture = block(start, sky.getString(1).toInt(16) - start)
                ({ LevelPictures.panorama(picture(), sky.getInt(2)) })
            } else {
                // An area without a sky stands on its own colours: so few pixels that
                // the ground's outlines can't be taken for part of the map over them.
                val half = maxOf(side(1) - side(0), (side(3) - side(2)) * 16 / 9) / 2
                val x = (side(0) + side(1)) / 2
                val z = (side(2) + side(3)) / 2
                val wide = JSONArray(listOf(x - half, x + half, z - half * 9 / 16, z + half * 9 / 16));
                { OwnGround(data()).above(lists, wide, 32, 18, low) }
            }
        }
        return Triple(behind, grounds, blocks.values.sumOf { it.size })
    }

    /** The largest picture of a view that fits the place the page has for it. */
    private fun box(view: JSONArray): Pair<Int, Int> {
        val across = view.getDouble(1) - view.getDouble(0)
        val down = view.getDouble(3) - view.getDouble(2)
        require(across > 0 && down > 0)
        val scale = minOf(WIDTH / across, HEIGHT / down)
        return maxOf(16, (across * scale).toInt()) to maxOf(16, (down * scale).toInt())
    }

    private fun deflate(rom: ByteArray, start: Int, size: Int): ByteArray {
        val packer = Deflater(Deflater.BEST_SPEED)
        try {
            packer.setInput(rom, start, size)
            packer.finish()
            val out = ByteArrayOutputStream(size / 2)
            val part = ByteArray(16384)
            while (!packer.finished()) out.write(part, 0, packer.deflate(part))
            return out.toByteArray()
        } finally { packer.end() }
    }

    private fun inflate(packed: ByteArray, size: Int): ByteBuffer {
        val opener = Inflater()
        try {
            opener.setInput(packed)
            val raw = ByteArray(size)
            var at = 0
            while (at < size) {
                val n = opener.inflate(raw, at, size - at)
                require(n > 0)
                at += n
            }
            return ByteBuffer.wrap(raw)
        } finally { opener.end() }
    }

    fun draw(c: Canvas, spec: JSONObject, values: Map<String, Int>, art: Map<String, Bitmap>, ink: Paint,
             draw: (String, Float, Float, Float) -> Unit, counter: (String, String, Float, Float, Float) -> Unit) {
        val stage = values["coinsShown"] == 1
        val ground = art[GROUND]
        val area = spec.getJSONObject("levelAreas").getJSONObject("areas").optJSONObject(key(values).toString())
        if (ground == null || area == null) {
            if (stage) counter("coin", "coins", 620f, 360f, 208f)
            counter("star", "stars", 620f, if (stage) 740f else 540f, 208f)
            return
        }
        val name = spec.getJSONObject("areaNames").optJSONArray(key(values).toString())
        val stars = area.optJSONArray("stars")
        if (name != null) line(name, 62f, art, draw)
        val top = if (name != null) 120f else 40f
        val bottom = if (stars != null) 850f else 945f
        val view = area.getJSONArray("view")
        val h = ground.height.toFloat()
        val w = ground.width.toFloat()
        val y = (top + bottom) / 2
        c.drawBitmap(ground, null, RectF(620 - w / 2, y - h / 2, 620 + w / 2, y + h / 2), ink)
        fun along(field: String, i: Int) =
            (Float.fromBits(values.getValue(field)) - view.getDouble(i).toFloat()) / (view.getDouble(i + 1) - view.getDouble(i)).toFloat()
        val u = along("x", 0)
        val v = along("z", 2)
        // A step past the edge of the ground is still on it.
        if (u in -.04f..1.04f && v in -.04f..1.04f) draw("mario", 620 - w / 2 + u * w, y - h / 2 + v * h, 66f)
        if (stars != null) {
            val got = values.getValue("slot" + (area.getInt("course") - 1))
            for (i in 0 until stars.length()) {
                val bit = stars.getInt(i)
                val key = if (got ushr bit and 1 == 1) "star" else if (bit == 6) "starOff100" else "starOff"
                draw(key, 620 + (i - (stars.length() - 1) / 2f) * 92, 908f, 80f)
            }
        }
        if (stage) {
            counter("coin", "coins", 413f, 1010f, 92f)
            counter("star", "stars", 827f, 1010f, 92f)
        } else counter("star", "stars", 620f, 1010f, 92f)
    }

    private fun line(name: JSONArray, y: Float, art: Map<String, Bitmap>, draw: (String, Float, Float, Float) -> Unit) {
        fun advance(code: Int) = if (code == SPACE) WORD_GAP else art.getValue("@star/$code").width - 2 + LETTER_GAP
        val codes = (0 until name.length()).map { name.getInt(it) }
        val h = minOf(104f, 1160 * CELL / codes.map { advance(it) }.sum())
        val unit = h / CELL
        val bounds = PageInk()
        fun run(start: Float, put: (String, Float) -> Unit) {
            var x = start
            for (code in codes) {
                val step = advance(code) * unit
                if (code != SPACE) put("@star/$code", x + step / 2)
                x += step
            }
        }
        run(0f) { key, x -> bounds.centered(art.getValue(key), x, h) }
        run(bounds.shift(620f)) { key, x -> draw(key, x, y, h) }
    }

    private const val WIDTH = 1100.0
    private const val HEIGHT = 730.0
}
