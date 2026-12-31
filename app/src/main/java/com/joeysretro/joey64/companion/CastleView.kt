package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import kotlin.math.*

/**
 * The castle and its grounds from the front, behind the title of the verified cartridge: the level's own draw lists,
 * textures, sky, water and trees. Drawn once on the cartridge worker.
 */
internal object CastleView {
    const val W = 1920
    const val H = 1080
    private const val LEVEL = 0x44abc0
    private const val OUTSIDE = 0x35ed10
    private const val COMMON = 0x108a40
    private const val ACTORS = 0x201410
    private const val SKY = 0x2ac6b0
    private const val WATER = 0x14ab8
    /** Solid lists, then the ones with holes, then the shadows on the grass (drawn over what is there). */
    private val LISTS = intArrayOf(0x6d70, 0x95f0, 0xa860, 0xba20, 0xbb80, 0xbc68, 0xc210, 0xc430, 0xb1d0)
    private const val TOWER = 0xa290
    private const val OBJECTS = 0x114a0
    private const val TREE = 121
    private const val LEFT_TREE = 0x2de28
    private const val RIGHT_TREE = 0x2ee28
    private const val EYE_Y = 1800f
    private const val EYE_Z = 5400f
    private const val LENS = 850f
    private const val HORIZON = 600f
    private const val NEAR = 60f

    private class Texture(val w: Int, val h: Int, val px: IntArray, val u: Int, val v: Int)
    /** x to the right, y up, z away from the eye; texture place and light. */
    private class Vertex(val x: Float, val y: Float, val z: Float, val s: Float, val t: Float, val r: Float, val g: Float, val b: Float)

    /** Where another cartridge keeps the same scene. */
    class Place(val lists: IntArray, val tower: Int, val objects: Int, val trees: IntArray, val code: DrawCode) {
        init { require(lists.size == LISTS.size && trees.size in listOf(2, 4)) }
    }

    private val ORIGINAL = Place(LISTS, TOWER, OBJECTS, intArrayOf(LEFT_TREE, RIGHT_TREE), DrawCode(0))

    private val SOURCES = intArrayOf(LEVEL, OUTSIDE, COMMON, ACTORS, SKY, WATER)

    /** Where the banks [render] asks for are; the last number is a place inside one of them. */
    fun banks(offsets: IntArray?): List<Int> = (offsets ?: SOURCES).take(5)

    fun render(offsets: IntArray? = null, place: Place? = null, bank: (Int) -> ByteBuffer): IntArray {
        val source = offsets ?: SOURCES
        require(source.size == 6)
        return View(mapOf(7 to bank(source[0]), 9 to bank(source[1]), 2 to bank(source[2]),
            3 to bank(source[3])), bank(source[4]), source[5], place = place ?: ORIGINAL).pixels
    }

    data class Camera(val x: Float, val y: Float, val z: Float, val yaw: Float, val pitch: Float)

    fun interior(level: ByteBuffer, materials: ByteBuffer, camera: Camera, lists: IntArray, code: DrawCode = DrawCode(0)): IntArray =
        View(mapOf(7 to level, 9 to materials), null, 0, camera, lists, Place(LISTS, TOWER, OBJECTS, ORIGINAL.trees, code)).pixels

    private class View(private val banks: Map<Int, ByteBuffer>, sky: ByteBuffer?, private val waterOffset: Int,
                       private val camera: Camera? = null, lists: IntArray? = null,
                       private val place: Place = ORIGINAL) {
        val pixels = IntArray(W * H)
        private val depth = FloatArray(W * H)
        private val level = banks.getValue(7)
        private val textures = HashMap<List<Int>, Texture>()
        private val code = place.code
        private var cull = true
        private var blend = false
        private var budget = if (lists == null) 20000 else 250000

        init {
            if (lists != null) {
                for (list in lists) run(list, State(), 0f, 0f, 0)
            } else {
                for (list in place.lists) {
                    if (list == place.lists.last()) sea()
                    run(list, State(), 0f, 0f, 0)
                    if (list == place.lists[0]) run(place.tower, State(), 2867f, -3924f, 0)
                }
                trees()
                sky(requireNotNull(sky))
            }
        }

        private fun texture(bank: Int, at: Int, format: Int, w: Int, h: Int, u: Int = 0, v: Int = 0): Texture =
            textures.getOrPut(listOf(bank, at, format, w, h, u, v)) {
                val d = banks.getValue(bank)
                require(w in 1..64 && h in 1..64 && at in 0..d.limit() - 2 * w * h)
                Texture(w, h, IntArray(w * h) { i -> colour(d.getShort(at + 2 * i).toInt() and 65535, format) }, u, v)
            }

        private fun indexed(bank: Int, at: Int, table: Int, w: Int, h: Int): Texture {
            val d = banks.getValue(bank)
            require(at in 0..d.limit() - w * h)
            return Texture(w, h, IntArray(w * h) { i ->
                colour(d.getShort(table + 2 * (d.get(at + i).toInt() and 255)).toInt() and 65535, 0x10)
            }, 2, 2)
        }

        private fun colour(p: Int, format: Int): Int {
            if (format == 0x70) return (p and 255 shl 24) or (p ushr 8) * 0x010101
            fun c(shift: Int) = (p ushr shift and 31) * 255 / 31
            return ((p and 1) * 255 shl 24) or (c(11) shl 16) or (c(6) shl 8) or c(1)
        }

        /** The panorama is 8 by 8 tiles, which share their edge row and column. Last, where nothing stands before it. */
        private fun sky(d: ByteBuffer) {
            val n = 248
            val all = IntArray(n * n) { i ->
                val x = i % n
                val y = i / n
                // Tiles in the order they are seen, or named by a table of ten a row before them.
                val tile = if (code.second) d.getInt(4 * (y / 31 * 10 + x / 31)) and 0xffffff else (y / 31 * 8 + x / 31) * 2048
                colour(d.getShort(tile + 2 * (y % 31 * 32 + x % 31)).toInt() and 65535, 0x10)
            }
            val t = Texture(n, n, all, 0, 2)
            val top = W / 2 - HORIZON
            for (y in 0 until H) for (x in 0 until W) if (depth[y * W + x] == 0f)
                pixels[y * W + x] = sample(t, (x + .5f) * n / W, (y + top + .5f) * n / W) or -0x1000000
        }

        private inner class State {
            var bank = 0; var at = 0; var format = 0; var w = 32; var h = 32; var u = 0; var v = 0
            var lit = true; var on = false; var cull = true
            val vertices = arrayOfNulls<Vertex>(code.slots)
        }

        private fun run(list: Int, s: State, up: Float, back: Float, deep: Int) {
            require(deep < 8)
            var p = list
            while (true) {
                require(--budget >= 0)
                val word = code.read(level.getInt(p), level.getInt(p + 4))
                val cmd = (word ushr 32).toInt()
                val arg = word.toInt()
                val at = arg and 0xffffff
                p += 8
                when (cmd ushr 24) {
                    0xb8 -> return
                    6 -> {
                        run(at, s, up, back, deep + 1)
                        if (code.second && cmd and 0xff0000 != 0) return
                    }
                    DrawCode.MODES -> {
                        if (cmd and 0x20000 != 0) s.lit = false
                        if (cmd and 0x2000 != 0) s.cull = false
                        if (arg and 0x20000 != 0) s.lit = true
                        if (arg and 0x2000 != 0) s.cull = true
                    }
                    0xfd -> { s.bank = arg ushr 24; s.at = at; s.format = cmd ushr 16 and 255 }
                    0xf2 -> { s.w = (arg ushr 12 and 0xfff) / 4 + 1; s.h = (arg and 0xfff) / 4 + 1 }
                    0xf5 -> if (arg ushr 24 == 0) { s.u = arg ushr 8 and 3; s.v = arg ushr 18 and 3 }
                    0xb6 -> { if (arg and 0x20000 != 0) s.lit = false; if (arg and 0x2000 != 0) s.cull = false }
                    0xb7 -> { if (arg and 0x20000 != 0) s.lit = true; if (arg and 0x2000 != 0) s.cull = true }
                    0xbb -> s.on = cmd and 1 != 0
                    4 -> repeat(code.count(cmd)) { i -> s.vertices[code.first(cmd) + i] = vertex(at + 16 * i, s.lit, up, back) }
                    0xbf, 0xb1 -> code.faces(cmd, arg)?.let { corners ->
                        val t = if (s.on && s.bank in banks && (s.format == 0x10 || s.format == 0x70)) texture(s.bank, s.at, s.format, s.w, s.h, s.u, s.v) else null
                        cull = s.cull
                        blend = s.on && s.format != 0x10
                        fun of(i: Int) = requireNotNull(s.vertices[corners[i]])
                        for (i in corners.indices step 3) triangle(of(i), of(i + 1), of(i + 2), t)
                    }
                }
            }
        }

        private fun vertex(p: Int, lit: Boolean, up: Float, back: Float): Vertex {
            var r = (level.get(p + 12).toInt() and 255) / 255f
            var g = (level.get(p + 13).toInt() and 255) / 255f
            var b = (level.get(p + 14).toInt() and 255) / 255f
            if (lit) {
                val x = level.get(p + 12).toFloat()
                val y = level.get(p + 13).toFloat()
                val z = level.get(p + 14).toFloat()
                r = min(1f, .5f + max(0f, .577f * (x + y + z) / max(1f, sqrt(x * x + y * y + z * z))))
                g = r
                b = r
            }
            if (camera != null) {
                val dx = level.getShort(p) - camera.x
                val dy = level.getShort(p + 2) - camera.y
                val dz = level.getShort(p + 4) - camera.z
                val tx = dx*cos(camera.yaw) - dz*sin(camera.yaw)
                val tz = -(dx*sin(camera.yaw) + dz*cos(camera.yaw))
                return Vertex(tx, dy*cos(camera.pitch) + tz*sin(camera.pitch),
                    tz*cos(camera.pitch) - dy*sin(camera.pitch),
                    level.getShort(p + 8)/32f, level.getShort(p + 10)/32f, r, g, b)
            }
            return Vertex(level.getShort(p).toFloat(), level.getShort(p + 2) + up - EYE_Y, EYE_Z - level.getShort(p + 4) - back,
                level.getShort(p + 8) / 32f, level.getShort(p + 10) / 32f, r, g, b)
        }

        private fun flat(x: Float, y: Float, z: Float, s: Float, t: Float) = Vertex(x, y - EYE_Y, EYE_Z - z, s, t, 1f, 1f, 1f)

        private fun sea() {
            cull = false
            blend = false
            val t = texture(2, waterOffset, 0x10, 32, 32)
            fun corner(x: Float, z: Float) = flat(x, -81f, z, x / 24, z / 24)
            val a = corner(-9000f, -9000f)
            val c = corner(9000f, 9000f)
            triangle(a, corner(9000f, -9000f), c, t)
            triangle(a, c, corner(-9000f, 9000f), t)
        }

        private fun trees() {
            require(level.getShort(place.objects).toInt() == 67)
            cull = false
            blend = false
            // Pictures with a colour table name the two tables after them.
            fun half(i: Int) = if (place.trees.size == 2) texture(3, place.trees[i], 0x10, 32, 64, 2, 2)
                else indexed(3, place.trees[i], place.trees[i + 2], 32, 64)
            val left = half(0)
            val right = half(1)
            for (i in 0 until 26) {
                val p = place.objects + 14 + 8 * i
                require(level.getShort(p).toInt() == TREE)
                val x = level.getShort(p + 2).toFloat()
                val y = level.getShort(p + 4).toFloat()
                val z = level.getShort(p + 6).toFloat()
                val far = hypot(x, EYE_Z - z)
                val dx = (EYE_Z - z) / far
                val dz = x / far
                fun corner(a: Float, h: Float, s: Float, t: Float) = flat(x + dx * a, y + h, z + dz * a, s / 32, t / 32)
                triangle(corner(-356f, -9f, -796f, 2012f), corner(0f, -9f, 990f, 2012f), corner(0f, 800f, 990f, -712f), left)
                triangle(corner(0f, -9f, 0f, 2012f), corner(358f, -9f, 1756f, 2012f), corner(0f, 800f, 0f, -712f), right)
            }
        }

        private fun triangle(a: Vertex, b: Vertex, c: Vertex, t: Texture?) {
            if (a.z >= NEAR && b.z >= NEAR && c.z >= NEAR) return fill(a, b, c, t)
            val out = ArrayList<Vertex>(4)
            val all = arrayOf(a, b, c)
            for (i in 0..2) {
                val m = all[i]
                val n = all[(i + 1) % 3]
                if (m.z >= NEAR) out += m
                if ((m.z >= NEAR) != (n.z >= NEAR)) {
                    val k = (NEAR - m.z) / (n.z - m.z)
                    fun mix(x: Float, y: Float) = x + (y - x) * k
                    out += Vertex(mix(m.x, n.x), mix(m.y, n.y), NEAR, mix(m.s, n.s), mix(m.t, n.t), mix(m.r, n.r), mix(m.g, n.g), mix(m.b, n.b))
                }
            }
            for (i in 1 until out.size - 1) fill(out[0], out[i], out[i + 1], t)
        }

        private fun fill(a: Vertex, b: Vertex, c: Vertex, t: Texture?) {
            val ax = W / 2 + LENS * a.x / a.z; val ay = HORIZON - LENS * a.y / a.z
            val bx = W / 2 + LENS * b.x / b.z; val by = HORIZON - LENS * b.y / b.z
            val cx = W / 2 + LENS * c.x / c.z; val cy = HORIZON - LENS * c.y / c.z
            val area = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
            if (cull && area >= 0 || abs(area) < 1e-6f) return
            val x0 = max(0, minOf(ax, bx, cx).toInt()); val x1 = min(W - 1, maxOf(ax, bx, cx).toInt())
            val y0 = max(0, minOf(ay, by, cy).toInt()); val y1 = min(H - 1, maxOf(ay, by, cy).toInt())
            for (y in y0..y1) {
                val dy = y + .5f - cy
                // The row's part inside the triangle, two pixels more on each side for rounding.
                var from = x0.toFloat()
                var to = x1.toFloat()
                fun edge(step: Float, start: Float) { // start + step * x >= 0
                    if (abs(step) < 1e-9f) return
                    val x = -start / step
                    if (step > 0) from = max(from, x - 2) else to = min(to, x + 2)
                }
                val left = .5f - cx
                val uStep = (by - cy) / area; val uStart = ((by - cy) * left + (cx - bx) * dy) / area
                val vStep = (cy - ay) / area; val vStart = ((cy - ay) * left + (ax - cx) * dy) / area
                edge(uStep, uStart)
                edge(vStep, vStart)
                edge(-uStep - vStep, 1 - uStart - vStart)
                for (x in max(x0, floor(from).toInt())..min(x1, ceil(to).toInt())) {
                    val dx = x + .5f - cx
                    val u = ((by - cy) * dx + (cx - bx) * dy) / area
                    val v = ((cy - ay) * dx + (ax - cx) * dy) / area
                    if (u < 0 || v < 0 || u + v > 1) continue
                    val i = u / a.z
                    val j = v / b.z
                    val k = (1 - u - v) / c.z
                    val near = i + j + k
                    val at = y * W + x
                    if (near <= depth[at]) continue
                    fun mix(p: Float, q: Float, r: Float) = (i * p + j * q + k * r) / near
                    val texel = if (t == null) -1 else sample(t, mix(a.s, b.s, c.s), mix(a.t, b.t, c.t))
                    val alpha = texel ushr 24
                    if (alpha < if (blend) 6 else 128) continue
                    val r = ((texel ushr 16 and 255) * mix(a.r, b.r, c.r)).toInt()
                    val g = ((texel ushr 8 and 255) * mix(a.g, b.g, c.g)).toInt()
                    val l = ((texel and 255) * mix(a.b, b.b, c.b)).toInt()
                    if (blend) {
                        val old = pixels[at]
                        fun over(new: Int, shift: Int) = ((old ushr shift and 255) * (255 - alpha) + new * alpha) / 255 shl shift
                        pixels[at] = -0x1000000 or over(r, 16) or over(g, 8) or over(l, 0)
                    } else {
                        pixels[at] = -0x1000000 or (r shl 16) or (g shl 8) or l
                        depth[at] = near
                    }
                }
            }
        }

        private fun wrap(i: Int, n: Int, mode: Int): Int = when {
            mode and 2 != 0 -> i.coerceIn(0, n - 1)
            mode and 1 != 0 -> i.mod(2 * n).let { if (it >= n) 2 * n - 1 - it else it }
            else -> i.mod(n)
        }

        private fun sample(t: Texture, s: Float, v: Float): Int {
            val x = floor(s - .5f)
            val y = floor(v - .5f)
            val fx = ((s - .5f - x) * 256).toInt()
            val fy = ((v - .5f - y) * 256).toInt()
            val x0 = wrap(x.toInt(), t.w, t.u); val x1 = wrap(x.toInt() + 1, t.w, t.u)
            val y0 = wrap(y.toInt(), t.h, t.v) * t.w; val y1 = wrap(y.toInt() + 1, t.h, t.v) * t.w
            val a = t.px[y0 + x0]; val b = t.px[y0 + x1]; val c = t.px[y1 + x0]; val d = t.px[y1 + x1]
            fun mix(shift: Int): Int {
                val top = (a ushr shift and 255) * (256 - fx) + (b ushr shift and 255) * fx
                val low = (c ushr shift and 255) * (256 - fx) + (d ushr shift and 255) * fx
                return (top * (256 - fy) + low * fy ushr 16) shl shift
            }
            return mix(24) or mix(16) or mix(8) or mix(0)
        }
    }
}
