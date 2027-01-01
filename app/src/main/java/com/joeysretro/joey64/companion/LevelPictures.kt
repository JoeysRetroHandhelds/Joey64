package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.zip.Inflater

/** Only compressed banks from the verified cartridge survive the initial decode.
 * Render one background on demand. A map and its side rooms share one world. */
internal class LevelPictures private constructor(
    private val worlds: Map<Int, Int>?,
    private val pictures: Map<Int, () -> Bitmap>,
    val packedBytes: Int,
    /** By level: the map's name on the page and how to draw it. */
    private val maps: Map<Int, Pair<String, () -> Bitmap>> = emptyMap(),
    private val cache: PageCache? = null,
    private val arenas: Boolean = false,
    /** The areas' grounds, drawn with their backdrops. */
    private val grounds: Map<Int, () -> Bitmap>? = null
) {
    /** The same, with a play's level maps and its kept pictures. */
    fun with(drawn: Map<Int, Pair<String, () -> Bitmap>>, kept: PageCache) =
        LevelPictures(worlds, pictures, packedBytes, drawn, kept, arenas, grounds)

    fun key(row: Map<String, Int>): Int = if (grounds != null) OwnAreas.key(row).takeIf { it in pictures } ?: -1
        else if (arenas) row["stage"]?.takeIf { it in pictures } ?: -1
        else if (worlds != null) worlds[row["map"]] ?: 0
        else row["level"]?.takeIf { it in pictures || it in maps || it == 16 } ?: 0

    fun needsWorker(key: Int) = key in pictures || key in maps

    /** What the page adds in level [key]: its background and its map. One that fails leaves the other. */
    fun render(key: Int, failed: (Throwable) -> Unit): Map<String, Bitmap> {
        val added = mutableMapOf<String, Bitmap>()
        fun add(name: String, draw: () -> Bitmap) = try {
            added[name] = cache?.picture("$key-${name.removePrefix("@")}", draw) ?: draw()
        } catch (e: Exception) { failed(e) } catch (e: OutOfMemoryError) { failed(e) }
        pictures[key]?.let { add(LEVEL, it) }
        grounds?.get(key)?.let { add(OwnAreas.GROUND, it) }
        maps[key]?.let { (name, draw) -> add(name) { MapLight.lifted(draw()) } }
        return added
    }

    /** [art] with the picture it already has for level [key] as its background, if it has none of its own. */
    fun withExisting(key: Int, art: Map<String, Bitmap>): Map<String, Bitmap> =
        if (LEVEL in art) art else existing(key, art)?.let { art + (LEVEL to it) } ?: art

    /** The title's castle, kept or drawn now. */
    fun late(name: String, draw: () -> Bitmap): Bitmap = cache?.picture(name.substringAfterLast('/'), draw) ?: draw()

    private fun existing(key: Int, art: Map<String, Bitmap>): Bitmap? = when {
        arenas || grounds != null -> null
        worlds != null && key == 1 -> art["mountain"]
        worlds == null && pictures.isNotEmpty() && key == 16 -> art[CASTLE]
        else -> null
    }

    companion object {
        const val LEVEL = "@level"
        const val CASTLE = "@title/castle"

        /** The name of each level's map, for a page that can draw them one at a time. */
        fun maps(spec: JSONObject): Map<Int, String>? {
            if (spec.has("campaign")) return (0 until CampaignChart.COUNT).associateWith(CampaignChart::terrain)
            val names = spec.optJSONObject("courseTable")?.optJSONObject("maps") ?: return null
            return names.keys().asSequence().associate { it.toInt() to names.getString(it) }
        }

        /** For a page without backgrounds, or whose backgrounds can't be made: its maps still can. */
        fun mapsOnly() = LevelPictures(null, emptyMap(), 0)

        fun prepare(spec: JSONObject, bytes: ByteArray): LevelPictures? = when (spec.optString("levelBackdrop")) {
            "world" -> worlds(spec, ByteBuffer.wrap(bytes))
            "course" -> courses(bytes, spec.optJSONObject("levelBanks"))
            "arena" -> arenas(spec.getJSONObject("levelBanks"), bytes)
            "areas" -> OwnAreas.prepare(spec.getJSONObject("levelAreas"), bytes).let { (behind, grounds, size) ->
                LevelPictures(null, behind, size, grounds = grounds)
            }
            else -> null
        }

        /** Each stage's own backdrop, "offset, packed size"; stages that share one name the same bank. */
        private fun arenas(spec: JSONObject, bytes: ByteArray): LevelPictures {
            val banks = mutableMapOf<Int, ByteArray>()
            val renderers = mutableMapOf<Int, () -> Bitmap>()
            for (stage in spec.keys()) {
                val place = spec.getJSONArray(stage)
                val start = place.getString(0).toInt(16)
                val size = place.getInt(1)
                val packed = banks.getOrPut(start) { bytes.copyOfRange(start, start + size) }
                renderers[stage.toInt()] = {
                    val plain = packed.size == SmashStage.STAGE_BYTES
                    SmashStage.stage(if (plain) ByteBuffer.wrap(packed)
                        else CartridgeBank.vpk(ByteBuffer.wrap(packed), 0, size, SmashStage.STAGE_BYTES))
                }
            }
            return LevelPictures(null, renderers, banks.values.sumOf { it.size }, arenas = true)
        }

        private data class World(val id: Int, val primary: Int, val overlay: Int, val camera: SpiralMountain.Camera)

        private fun worlds(spec: JSONObject, rom: ByteBuffer): LevelPictures {
            val targets = spec.optJSONArray("worlds")?.let(::ownWorlds) ?: listOf(
                World(105, 0x14f3, 0x150b,
                    SpiralMountain.Camera(4.2f, 0.06f, 0f, 620f, 0f, 1400f, 1070f, 494f, 190f, 0x342c20)),
                World(2, 0x14aa, 0x14ab,
                    SpiralMountain.Camera(4.7f, 0.45f, 500f, 1400f, 500f, 6700f, 1130f, 495f, 900f)),
                World(7, 0x146b, 0x146c,
                    SpiralMountain.Camera(0.25f, 0.42f, 0f, 1700f, -180f, 9800f, 1280f, 490f, 1500f)),
                World(11, 0x14ed, 0x14ee,
                    SpiralMountain.Camera(5.6f, 0.08f, 4000f, 3960f, 0f, 2500f, 1070f, 494f, 190f, 0x0b2b35)),
                World(13, 0x14d1, 0x14d2,
                    SpiralMountain.Camera(0.68f, 0.42f, 1100f, 300f, -1500f, 3150f, 1100f, 470f, 520f, 0x293c1e)),
                World(39, 0x14c8, 0x14c9,
                    SpiralMountain.Camera(1.25f, 0.13f, -400f, 4480f, 500f, 8850f, 980f, 478f, 950f, 0x2b437b)),
                World(18, 0x1474, 0x1475,
                    SpiralMountain.Camera(4.8f, 0.45f, 0f, 2400f, 1200f, 10600f, 1180f, 506f, 1400f)),
                World(27, 0x147f, 0x1480,
                    SpiralMountain.Camera(2.8f, 0.11f, 500f, 1170f, -500f, 4600f, 1070f, 494f, 190f, 0x16223b)),
                World(49, 0x14b0, 0x14b1,
                    SpiralMountain.Camera(2.8f, 0.18f, 0f, 1060f, 0f, 6300f, 1070f, 494f, 190f, 0x48525f)),
                World(67, 0x14d9, 0x14e4,
                    SpiralMountain.Camera(1.6f, 0.45f, 0f, 1600f, 0f, 7450f, 940f, 510f, 1570f))
            )
            val captions = spec.getJSONArray("captions").getJSONObject(0).getJSONObject("decoded")
            val names = (targets.map { it.id } + if (spec.has("worlds")) emptyList() else listOf(1)).associateBy { captions.getString(it.toString()) }
            val world = captions.keys().asSequence().associate { it.toInt() to names.getValue(captions.getString(it)) }
            var total = 0
            fun bank(index: Int) = worldBank(rom, index).also { total += it.size }
            val renderers = targets.associate { target ->
                val first = bank(target.primary)
                val second = bank(target.overlay)
                target.id to { SpiralMountain.landscape(target.camera, inflate(first), inflate(second)) }
            }
            return LevelPictures(world, renderers, total)
        }

        private fun worldBank(rom: ByteBuffer, index: Int): ByteArray {
            val count = rom.getInt(0x5e90)
            require(count == 0x15c7 || count == 0xe24)
            // Both revisions keep the same distance from the end of the archive.
            val entry = 0x5e98 + (index + count - 0x15c7) * 8
            val start = 0x5e98 + count * 8 + rom.getInt(entry)
            val length = rom.getInt(entry + 8) - rom.getInt(entry)
            require(length in 7..524288 && rom.getShort(start).toInt() == 0x1172)
            return ByteArray(length).also { rom.position(start); rom.get(it) }
        }

        fun ownWorld(row: JSONArray, rom: ByteBuffer): Bitmap {
            val world = ownWorlds(JSONArray().put(row)).single()
            return SpiralMountain.landscape(world.camera, inflate(worldBank(rom, world.primary)),
                inflate(worldBank(rom, world.overlay)))
        }

        /** A hack's own places: map, ground, details, then the camera's numbers and the colours behind the top and bottom. */
        private fun ownWorlds(rows: JSONArray) = List(rows.length()) { i ->
            val row = rows.getJSONArray(i)
            fun n(at: Int) = row.getDouble(at).toFloat()
            World(row.getInt(0), row.getInt(1), row.getInt(2),
                SpiralMountain.Camera(n(3), n(4), n(5), n(6), n(7), n(8), 1070f, n(9), n(10), row.getString(11).toInt(16),
                    skipClear = true, floor = row.getString(12).toInt(16)))
        }

        private fun inflate(bytes: ByteArray): ByteBuffer {
            val size = ByteBuffer.wrap(bytes).getInt(2)
            require(size in 1..1048576)
            val raw = ByteArray(size)
            val stream = Inflater(true)
            try {
                stream.setInput(bytes, 6, bytes.size - 6)
                require(stream.inflate(raw) == size && PageArt.ended(stream))
            } finally { stream.end() }
            return ByteBuffer.wrap(raw)
        }

        /** [moved] names the same skies and rooms where another cartridge keeps them. */
        private fun courses(bytes: ByteArray, moved: JSONObject?): LevelPictures {
            val banks = mutableMapOf<Int, ByteArray>()
            val renderers = mutableMapOf<Int, () -> Bitmap>()
            val code = DrawCode.of(moved?.opt("newer"))
            fun bank(start: Int, end: Int) = banks.getOrPut(start) { bytes.copyOfRange(start, end) }
            fun sky(id: Int, start: Int, end: Int, top: Int) {
                val data = bank(start, end)
                renderers[id] = { panorama(PageBanks.mio(ByteBuffer.wrap(data), 0), top, code.second) }
            }
            if (moved != null) {
                fun JSONArray.at(i: Int) = getString(i).toInt(16)
                val skies = moved.getJSONObject("skies")
                for (id in skies.keys()) skies.getJSONArray(id).let { sky(id.toInt(), it.at(0), it.at(1), it.getInt(2)) }
            } else {
                sky(9, 0x2ac6b0, 0x2b8f10, 39)
                sky(24, 0x2e7880, 0x2f14e0, 10)
                sky(12, 0x2c73d0, 0x2d0040, 1)
                sky(5, 0x2b8f10, 0x2c73d0, 39)
                sky(4, 0x2fb1b0, 0x301cd0, 16)
                sky(22, 0x2d0040, 0x2d64f0, 39)
                sky(8, 0x2f14e0, 0x2fb1b0, 39)
                sky(23, 0x2ac6b0, 0x2b8f10, 39)
                sky(10, 0x2b8f10, 0x2c73d0, 39)
                sky(11, 0x2d64f0, 0x2e7880, 39)
                sky(36, 0x2ac6b0, 0x2b8f10, 39)
                sky(13, 0x2ac6b0, 0x2b8f10, 39)
                sky(15, 0x2e7880, 0x2f14e0, 10)
                sky(17, 0x301cd0, 0x30cec0, 32)
                sky(19, 0x2d0040, 0x2d64f0, 24)
                sky(21, 0x30cec0, 0x31e1d0, 10)
                sky(30, 0x301cd0, 0x30cec0, 32)
                sky(33, 0x2d0040, 0x2d64f0, 24)
                sky(34, 0x30cec0, 0x31e1d0, 10)
            }

            fun room(id: Int, start: Int, end: Int, next: Int, material: Int, limit: Int, camera: CastleView.Camera, code: DrawCode = DrawCode(0)) {
                val model = bank(start, end)
                val texture = bank(material, limit)
                // Ordered display list calls in the area script, excluding repeats.
                val source = ByteBuffer.wrap(bytes)
                val calls = linkedSetOf<Int>()
                for (at in end until next - 8 step 4) {
                    if (bytes[at].toInt() == 0x15 && bytes[at+1].toInt() in 0..8 && bytes[at+4].toInt() == 7)
                        calls += source.getInt(at+4) and 0xffffff
                }
                val lists = calls.toIntArray()
                require(lists.size in 1..256)
                renderers[id] = {
                    val pixels = CastleView.interior(PageBanks.mio(ByteBuffer.wrap(model), 0),
                        PageBanks.mio(ByteBuffer.wrap(texture), 0), camera, lists, code)
                    Bitmap.createBitmap(pixels, CastleView.W, CastleView.H, Bitmap.Config.ARGB_8888)
                }
            }
            if (moved != null) {
                val rooms = moved.getJSONObject("rooms")
                for (id in rooms.keys()) rooms.getJSONArray(id).let { room ->
                    fun at(i: Int) = room.getString(i).toInt(16)
                    val eye = room.getJSONArray(5).let { a -> FloatArray(5) { a.getDouble(it).toFloat() } }
                    room(id.toInt(), at(0), at(1), at(2), at(3), at(4),
                        CastleView.Camera(eye[0], eye[1], eye[2], eye[3], eye[4]), DrawCode.of(moved.opt("newer")))
                }
                return LevelPictures(null, renderers, banks.values.sumOf { it.size })
            }
            room(6, 0x396340, 0x3cf0d0, 0x3d0dc0, 0x365980, 0x36f530,
                CastleView.Camera(0f, 430f, 1900f, 0f, 0.07f))
            room(7, 0x3d0dc0, 0x3e6a00, 0x3e76b0, 0x347a50, 0x34e760,
                CastleView.Camera(4700f, 370f, 3900f, 1f, 0.06f))
            room(14, 0x42cf20, 0x437400, 0x437870, 0x34e760, 0x351960,
                CastleView.Camera(0f, -2100f, 1700f, 0.35f, 0.06f))
            return LevelPictures(null, renderers, banks.values.sumOf { it.size })
        }

        /** A sky shares its last row and column with its neighbours. Follow the
         * cartridge's tile pointers, including repeats, for the visible strip. They
         * come after the tiles, or [first]. */
        fun panorama(data: ByteBuffer, top: Int, first: Boolean = false): Bitmap {
            val table = if (first) 0 else data.limit() - 320
            val pixels = IntArray(248 * 140)
            for (i in pixels.indices) {
                val x = i % 248
                val y = top + i / 248
                val tile = data.getInt(table + 4 * (y / 31 * 10 + x / 31)) and 0xffffff
                val value = data.getShort(tile + 2 * (y % 31 * 32 + x % 31)).toInt() and 65535
                pixels[i] = PageBanks.rgba(value) or (255 shl 24)
            }
            return Bitmap.createBitmap(pixels, 248, 140, Bitmap.Config.ARGB_8888)
        }

        fun draw(canvas: Canvas, bitmap: Bitmap, course: Boolean, ink: Paint) {
            canvas.drawColor(0xff041324.toInt())
            canvas.drawBitmap(bitmap, null, RectF(-340f, 0f, 1580f, 1080f), ink)
            if (course) {
                canvas.drawColor(0x7e00123a)
                shade(canvas, course = true)
            }
        }

        private val worldShade by lazy { gradient(120, 167) }
        private val courseShade by lazy { gradient(70, 90) }
        private fun gradient(top: Int, bottom: Int) = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, 1080f,
                intArrayOf(top shl 24, 0, 0, bottom shl 24),
                floatArrayOf(0f, 260f/1080, 710f/1080, 1f), Shader.TileMode.CLAMP)
        }

        fun shade(canvas: Canvas, course: Boolean) {
            canvas.drawRect(-340f, 0f, 1580f, 1080f, if (course) courseShade else worldShade)
        }
    }
}
