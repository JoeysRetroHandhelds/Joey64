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
        // A game without a picture for a star still to get has its own star in grey.
        art["star"]?.let { star -> for (key in listOf("starOff", "starOff100")) if (key !in art) art[key] = grey(star) }
        return result
    }

    private fun grey(star: Bitmap): Bitmap {
        val pixels = IntArray(star.width * star.height)
        star.getPixels(pixels, 0, star.width, 0, 0, star.width, star.height)
        for (i in pixels.indices) {
            val p = pixels[i]
            val light = ((p ushr 16 and 255) * 77 + (p ushr 8 and 255) * 150 + (p and 255) * 29 ushr 8) * 3 / 4
            pixels[i] = (p ushr 24) * 5 / 8 shl 24 or (light * 0x10101)
        }
        return Bitmap.createBitmap(pixels, star.width, star.height, Bitmap.Config.ARGB_8888)
    }

    /** The title's room without its sign, and the sign; or a place of the game under its sky, with the "model" of the
     * hack's own title screen as the logo. */
    fun title(data: ByteBuffer, spec: JSONObject, art: MutableMap<String, Bitmap>, part: (Int, Int) -> ByteBuffer) {
        fun textures(name: String) = spec.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it).toInt(16) }.toSet() }
        val lists = spec.getJSONArray("lists")
        val eye = spec.getJSONArray("eye")
        val model = spec.optJSONObject("model")
        if (model != null) {
            val place = OwnGround(data).seen(lists, eye, 1920, 1080)
            val sky = spec.getJSONArray("sky")
            val room = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            val c = Canvas(room)
            val ink = Paint(Paint.FILTER_BITMAP_FLAG)
            val behind = LevelPictures.panorama(part(sky.getString(0).toInt(16), sky.getString(1).toInt(16)), sky.getInt(2))
            c.drawBitmap(behind, null, RectF(0f, 0f, 1920f, 1084f), ink)
            c.drawBitmap(place, null, RectF(0f, 0f, 1920f, 1080f), ink)
            art["room"] = room
            art["logo"] = trimmed(OwnGround(part(model.at("rom"), model.at("end")), model.getInt("segment"))
                .seen(model.getJSONArray("lists"), model.getJSONArray("eye"), 1920, 1080))
            return
        }
        val sign = textures("sign")
        val away = textures("away")
        art["room"] = OwnGround(data) { it in sign || it in away }.seen(lists, eye, 1920, 1080)
        art["logo"] = trimmed(OwnGround(data) { it !in sign }.seen(lists, eye, 1920, 1080))
    }

    /** The part of a picture that has anything on it. */
    private fun trimmed(whole: Bitmap): Bitmap {
        val row = IntArray(whole.width)
        var left = whole.width; var right = -1; var top = whole.height; var bottom = -1
        for (y in 0 until whole.height) {
            whole.getPixels(row, 0, whole.width, 0, y, whole.width, 1)
            for (x in row.indices) if (row[x] ushr 24 != 0) {
                left = minOf(left, x); right = maxOf(right, x); top = minOf(top, y); bottom = maxOf(bottom, y)
            }
        }
        require(right > left && bottom > top)
        return Bitmap.createBitmap(whole, left, top, right - left + 1, bottom - top + 1)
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
            val own = block(area.at("rom"), area.getInt("size"))
            // What the place draws from the game's segment 7 goes behind its own block.
            val more = area.optJSONArray("more")?.let { val from = it.getString(0).toInt(16); block(from, it.getString(1).toInt(16) - from) }
            val start = if (more == null) 0 else area.getInt("size")
            val data = {
                val first = own()
                if (more == null) first else more().let { ByteBuffer.allocate(first.limit() + it.limit()).put(first).put(it).apply { rewind() } }
            }
            val lists = area.getJSONArray("lists")
            val view = area.getJSONArray("view")
            val low = area.optDouble("low", -1e9).toFloat()
            fun side(i: Int) = view.getDouble(i)
            val box = box(view)
            // A sheet of cloud over the whole place would be all that's seen from above.
            val without = area.optJSONArray("without")?.let { a -> (0 until a.length()).map { a.getString(it).toInt(16) }.toSet() }
            val ground = { if (without == null) OwnGround(data(), more = start) else OwnGround(data(), more = start) { it in without } }
            grounds[id.toInt()] = { ground().above(lists, view, box.first, box.second, low) }
            val sky = area.optJSONArray("sky")
            behind[id.toInt()] = if (sky != null) {
                val from = sky.getString(0).toInt(16)
                val picture = block(from, sky.getString(1).toInt(16) - from)
                ({ LevelPictures.panorama(picture(), sky.getInt(2)) })
            } else {
                // An area without a sky stands on its own colours: so few pixels that
                // the ground's outlines can't be taken for part of the map over them.
                val half = maxOf(side(1) - side(0), (side(3) - side(2)) * 16 / 9) / 2
                val x = (side(0) + side(1)) / 2
                val z = (side(2) + side(3)) / 2
                val wide = JSONArray(listOf(x - half, x + half, z - half * 9 / 16, z + half * 9 / 16));
                { ground().above(lists, wide, 32, 18, low) }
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

    /** The game moves 12 pixels from digit to digit. Digits thinner than their 16 pixel cell stand as close here. */
    fun closeUp(art: MutableMap<String, Bitmap>) {
        val digits = ('0'..'9').map { art[it.toString()]?.takeIf { d -> d.width == 16 } ?: return }
        val thin = digits.all { d -> listOf(0, 13, 14, 15).all { x -> (0 until d.height).all { y -> d.getPixel(x, y) ushr 24 == 0 } } }
        if (thin) digits.forEachIndexed { n, d -> art["$n"] = Bitmap.createBitmap(d, 1, 0, 12, d.height) }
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
