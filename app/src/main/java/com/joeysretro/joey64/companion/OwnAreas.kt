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

    private const val PACKED = 0x524e4301

    /** A piece of the ROM of [size] bytes, unpacked, when the hack keeps it packed. */
    private fun opened(rom: ByteBuffer, start: Int, size: Int): ByteBuffer? =
        if (start in 0..rom.limit() - 18 && rom.getInt(start) == PACKED && rom.getInt(start + 4) == size) PageBanks.mio(rom, start) else null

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
     * hack's own title screen as the logo, or its "words". */
    fun title(data: ByteBuffer, spec: JSONObject, art: MutableMap<String, Bitmap>, rom: ByteBuffer) {
        fun part(from: Int, end: Int) = opened(rom, from, end - from) ?: rom.duplicate().apply { position(from); limit(end) }.slice()
        fun textures(name: String) = spec.getJSONArray(name).let { a -> (0 until a.length()).map { a.getString(it).toInt(16) }.toSet() }
        val lists = spec.getJSONArray("lists")
        val eye = spec.getJSONArray("eye")
        val model = spec.optJSONObject("model")
        val words = spec.optJSONObject("words")
        if (model != null || words != null) {
            val others = if (spec.has("common")) mapOf(9 to data.limit()) else emptyMap()
            val whole = if (others.isEmpty()) data else spec.at("common").let { PageBanks.mio(part(it, it + 65536), 0) }
                .let { ByteBuffer.allocate(data.limit() + it.limit()).put(data.duplicate()).put(it).apply { rewind() } }
            val place = OwnGround(whole, spec.optInt("segment", 14), others, spec.optBoolean("bright"), DrawCode.of(spec.opt("newer"))).seen(lists, eye, 1920, 1080)
            val sky = spec.getJSONArray("sky")
            val room = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            val c = Canvas(room)
            val ink = Paint(Paint.FILTER_BITMAP_FLAG)
            val behind = LevelPictures.panorama(part(sky.getString(0).toInt(16), sky.getString(1).toInt(16)), sky.getInt(2), sky.optBoolean(3))
            c.drawBitmap(behind, null, RectF(0f, 0f, 1920f, 1084f), ink)
            c.drawBitmap(place, null, RectF(0f, 0f, 1920f, 1080f), ink)
            art["room"] = room
            art["logo"] = if (model == null) written(requireNotNull(words), ::part) else trimmed(OwnGround(part(model.at("rom"), model.at("end")), model.getInt("segment"), code = DrawCode.of(model.opt("newer")))
                .seen(model.getJSONArray("lists"), model.getJSONArray("eye"), 1920, 1080))
            return
        }
        val sign = textures("sign")
        val away = textures("away")
        art["room"] = OwnGround(data) { it in sign || it in away }.seen(lists, eye, 1920, 1080)
        art["logo"] = trimmed(OwnGround(data) { it !in sign }.seen(lists, eye, 1920, 1080))
    }

    /** A title the game writes in its coloured letters, line under line in a frame of its stars. */
    private fun written(words: JSONObject, part: (Int, Int) -> ByteBuffer): Bitmap {
        val from = words.at("font")
        val font = part(from, from + 32768)
        val table = words.getInt("table")
        fun glyph(at: Int) = Bitmap.createBitmap(IntArray(256) { PageBanks.rgba(font.getShort(at + 2 * it).toInt()) }, 16, 16, Bitmap.Config.ARGB_8888)
        val lines = words.getJSONArray("lines").let { a -> (0 until a.length()).map { a.getString(it).toInt(16) } }.map { at ->
            val text = part(at, at + 24)
            (0 until 24).map { text.get(it).toInt().toChar() }.takeWhile { it.code != 0 }
        }
        val size = 4
        val across = 24 * 10 + 16
        val down = 25 * (lines.size + 1) + 16
        val made = Bitmap.createBitmap(across * size, down * size, Bitmap.Config.ARGB_8888)
        val c = Canvas(made)
        val ink = Paint()
        fun put(art: Bitmap, x: Int, y: Int) = c.drawBitmap(art, null, RectF((x * size).toFloat(), (y * size).toFloat(), ((x + 16) * size).toFloat(), ((y + 16) * size).toFloat()), ink)
        val star = glyph(words.getInt("star"))
        for (row in 0..lines.size + 1) for (i in 0..10) if (row == 0 || row == lines.size + 1 || i == 0 || i == 10) put(star, 24 * i, 25 * row)
        lines.forEachIndexed { row, line ->
            require(line.size in 1..18)
            line.forEachIndexed { i, letter ->
                if (letter == ' ') return@forEachIndexed
                val n = if (letter in '0'..'9') letter - '0' else 10 + (letter - 'A')
                require(n in 0..35)
                put(glyph(font.getInt(table + 4 * n) and 0xffffff), (across - 12 * line.size - 4) / 2 + 12 * i, 25 * (row + 1))
            }
        }
        return trimmed(made)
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
            require(size in 1..2097152)
            val packed = blocks.getOrPut(start) {
                val open = opened(ByteBuffer.wrap(rom), start, size)
                if (open != null) deflate(ByteArray(size).also { open.duplicate().get(it) }, 0, size)
                else {
                    require(start in 0..rom.size - size)
                    deflate(rom, start, size)
                }
            }
            return { inflate(packed, size) }
        }
        val behind = mutableMapOf<Int, () -> Bitmap>()
        val grounds = mutableMapOf<Int, () -> Bitmap>()
        val areas = spec.getJSONObject("areas")
        for (id in areas.keys()) {
            val area = areas.getJSONObject(id)
            val own = block(area.at("rom"), area.getInt("size"))
            // What the place draws from the game's segment 7, and the shared textures of segment 9, go behind its own block.
            val more = area.optJSONArray("more")?.let { val from = it.getString(0).toInt(16); block(from, it.getString(1).toInt(16) - from) }
            val common = if (area.has("common")) area.at("common").let { at -> { PageBanks.mio(ByteBuffer.wrap(rom), at) } } else null
            val others = mutableMapOf<Int, Int>()
            if (more != null) others[7] = area.getInt("size")
            if (common != null) others[9] = area.getInt("size") + more?.invoke().let { it?.limit() ?: 0 }
            val data = {
                val parts = listOfNotNull(own(), more?.invoke(), common?.invoke())
                if (parts.size == 1) parts[0] else ByteBuffer.allocate(parts.sumOf { it.limit() }).apply { parts.forEach { put(it) }; rewind() }
            }
            val lists = area.getJSONArray("lists")
            val view = area.getJSONArray("view")
            val low = area.optDouble("low", -1e9).toFloat()
            fun side(i: Int) = view.getDouble(i)
            val box = box(view)
            // A sheet of cloud over the whole place would be all that's seen from above.
            val without = area.optJSONArray("without")?.let { a -> (0 until a.length()).map { a.getString(it).toInt(16) }.toSet() }
            val bright = area.optBoolean("bright")
            val segment = area.optInt("segment", 14)
            val code = DrawCode.of(area.opt("newer"))
            val ground = { if (without == null) OwnGround(data(), segment, others, bright, code) else OwnGround(data(), segment, others, bright, code) { it in without } }
            grounds[id.toInt()] = { MapLight.lifted(ground().above(lists, view, box.first, box.second, low)) }
            val sky = area.optJSONArray("sky")
            behind[id.toInt()] = if (sky != null) {
                val from = sky.getString(0).toInt(16)
                val picture = block(from, sky.getString(1).toInt(16) - from)
                ({ LevelPictures.panorama(picture(), sky.getInt(2), sky.optBoolean(3)) })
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
        // A place with more stars than one row holds has them in two, and no name over it.
        val rows = if (stars != null && stars.length() > ROW) 2 else 1
        val bottom = if (rows == 2) 770f else if (stars != null) 850f else 945f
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
            // One course's stars are its bits; stars of the whole game are eight times their course plus the bit.
            val course = area.optInt("course")
            fun got(star: Int) = values.getValue("slot" + if (course > 0) course - 1 else star / 8 - 1)
            val each = (stars.length() + rows - 1) / rows
            // Some games only say how many of a place's stars are found, not which.
            val found = if (area.optBoolean("counted")) (got(0) and 0x3f).countOneBits() else -1
            for (i in 0 until stars.length()) {
                val bit = stars.getInt(i)
                val key = if (if (found >= 0) i < found else got(bit) ushr (if (course > 0) bit else bit % 8) and 1 == 1) "star" else if (course > 0 && bit == 6) "starOff100" else "starOff"
                if (rows == 1) draw(key, 620 + (i - (stars.length() - 1) / 2f) * 92, 908f, 80f)
                else {
                    val row = i / each
                    val long = minOf(each, stars.length() - row * each)
                    draw(key, 620 + (i % each - (long - 1) / 2f) * 86, 822f + 88 * row, 76f)
                }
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

    private const val ROW = 7
    private const val WIDTH = 1100.0
    private const val HEIGHT = 730.0
}
