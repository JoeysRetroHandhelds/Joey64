package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import java.nio.ByteBuffer
import org.json.JSONArray
import kotlin.math.*

/**
 * One area of a hack that keeps every area in a plain block of its own, seen from above or from a camera: its display
 * lists with their textures, without the faces whose texture is one to [leave]. Lists of the see-through layers
 * (5 and up) are laid over the solid ones. [others] says where in the same data another segment the place draws from
 * begins. A [bright] place is one whose lights the game turns to full white as it loads.
 */
internal class OwnGround(private val data: ByteBuffer, private val segment: Int = 14, private val others: Map<Int, Int> = emptyMap(),
    private val bright: Boolean = false, private val leave: (Int) -> Boolean = { false }) {
    private class V(val x: Float, val y: Float, val z: Float, val s: Float, val t: Float, val rgba: Int)
    private class P(val x: Float, val y: Float, val near: Float, val w: Float, val s: Float, val t: Float, val light: Int)
    private class Texture(val levels: List<IntArray>, val width: Int, val height: Int)

    private var width = 0
    private var height = 0
    private var pixels = IntArray(0)
    private var depth = FloatArray(0)
    private val textures = HashMap<List<Int>, Texture?>()
    private var budget = 0
    private var lowest = -1e9f
    private var space = false
    /** Where the light comes from: over the camera's right shoulder, as the game sets it. */
    private var sun = FloatArray(3)

    /** From above: [view] is the lowest and highest x, then z, that fill the picture. North is up. Faces wholly
     * under [low] are left out: the floor of a bottomless pit would cover the page. */
    fun above(lists: JSONArray, view: JSONArray, w: Int, h: Int, low: Float = -1e9f) = picture(w, h, paintAbove(lists, view, w, h, low))

    fun paintAbove(lists: JSONArray, view: JSONArray, w: Int, h: Int, low: Float = -1e9f): IntArray {
        lowest = low
        val left = view.getDouble(0).toFloat()
        val top = view.getDouble(2).toFloat()
        val across = w / (view.getDouble(1).toFloat() - left)
        val down = h / (view.getDouble(3).toFloat() - top)
        space = false
        sun = floatArrayOf(THIRD, THIRD, -THIRD)
        return draw(lists, w, h) { v, light -> P((v.x - left) * across, (v.z - top) * down, v.y, 1f, v.s, v.t, light) }
    }

    /** From an eye: x, y, z, turn and tilt in degrees, and how far the view opens. */
    fun seen(lists: JSONArray, eye: JSONArray, w: Int, h: Int) = picture(w, h, paintSeen(lists, eye, w, h))

    fun paintSeen(lists: JSONArray, eye: JSONArray, w: Int, h: Int): IntArray {
        fun at(i: Int) = eye.getDouble(i).toFloat()
        val turn = Math.toRadians(eye.getDouble(3))
        val tilt = Math.toRadians(eye.getDouble(4))
        val ct = cos(turn).toFloat(); val st = sin(turn).toFloat()
        val cp = cos(tilt).toFloat(); val sp = sin(tilt).toFloat()
        val zoom = h / 2f / tan(Math.toRadians(eye.getDouble(5) / 2)).toFloat()
        space = true
        lowest = -1e9f
        sun = floatArrayOf(THIRD * (-ct - st * sp - st * cp), THIRD * (cp - sp), THIRD * (st - ct * sp - ct * cp))
        return draw(lists, w, h) { v, light ->
            val dx = v.x - at(0); val dy = v.y - at(1); val dz = v.z - at(2)
            val side = dz * st - dx * ct
            val along = dx * st + dz * ct
            val far = along * cp + dy * sp
            val up = dy * cp - along * sp
            // The near corner stays in space, so that a face that comes past the eye can be cut there.
            P(side * zoom, -up * zoom, 0f, far, v.s, v.t, light)
        }
    }

    private fun draw(lists: JSONArray, w: Int, h: Int, corner: (V, Int) -> P): IntArray {
        require(w in 16..2048 && h in 16..2048 && lists.length() in 1..128)
        width = w
        height = h
        pixels = IntArray(w * h)
        depth = FloatArray(w * h) { -1e9f }
        budget = 400_000
        for (glass in listOf(false, true)) for (i in 0 until lists.length()) {
            val list = lists.getJSONArray(i)
            if (list.getInt(1) >= 5 == glass) {
                put = if (list.length() > 2) placed(list) else null
                run(list.getInt(0), glass, corner)
            }
        }
        return pixels
    }

    /** Where the model being drawn stands: three rows of its turn, then its place. Null for the ground itself. */
    private var put: FloatArray? = null

    /** A list with a place: x, y, z, then its turns about the three axes in degrees, applied z, x, y as the game does. */
    private fun placed(list: JSONArray): FloatArray {
        fun turn(i: Int) = Math.toRadians(list.optDouble(i, 0.0))
        val sx = sin(turn(5)).toFloat(); val cx = cos(turn(5)).toFloat()
        val sy = sin(turn(6)).toFloat(); val cy = cos(turn(6)).toFloat()
        val sz = sin(turn(7)).toFloat(); val cz = cos(turn(7)).toFloat()
        return floatArrayOf(cy * cz + sx * sy * sz, cx * sz, sx * cy * sz - sy * cz,
            sx * sy * cz - cy * sz, cx * cz, sy * sz + sx * cy * cz,
            cx * sy, -sx, cx * cy,
            list.getDouble(2).toFloat(), list.getDouble(3).toFloat(), list.getDouble(4).toFloat())
    }

    private fun stand(m: FloatArray?, x: Float, y: Float, z: Float, i: Int) =
        if (m == null) floatArrayOf(x, y, z)[i] else x * m[i] + y * m[3 + i] + z * m[6 + i] + m[9 + i]

    private fun picture(w: Int, h: Int, drawn: IntArray) = Bitmap.createBitmap(drawn, w, h, Bitmap.Config.ARGB_8888)

    /** The colour rule of a material, (a - b) x c + d, for colour and then for opacity: the first pass of the two. */
    private val mix = IntArray(8)
    private var prim = -1
    private var env = -1

    private fun rule(cmd: Int, arg: Int) {
        if (cmd == -1) { intArrayOf(1, 15, 4, 7, 1, 7, 4, 7).copyInto(mix); return }
        mix[0] = cmd ushr 20 and 15
        mix[1] = arg ushr 28 and 15
        mix[2] = cmd ushr 15 and 31
        mix[3] = arg ushr 15 and 7
        mix[4] = cmd ushr 12 and 7
        mix[5] = arg ushr 12 and 7
        mix[6] = cmd ushr 9 and 7
        mix[7] = arg ushr 9 and 7
    }

    /** One colour of the rule's four at [slot], as a number from 0 to 255 in the place [shift] of a colour. */
    private fun input(slot: Int, shift: Int, texel: Int, shade: Int): Int = when (mix[slot]) {
        1, 2 -> texel ushr shift and 255
        3 -> prim ushr shift and 255
        4 -> shade ushr shift and 255
        5 -> env ushr shift and 255
        6 -> if (slot == 2 || slot == 6) 0 else 255
        8, 9 -> if (slot == 2) texel ushr 24 else 0
        10 -> if (slot == 2) prim ushr 24 else 0
        11 -> if (slot == 2) shade ushr 24 else 0
        12 -> if (slot == 2) env ushr 24 else 0
        else -> 0
    }

    private fun mixed(texel: Int, shade: Int): Int {
        fun part(first: Int, shift: Int) = ((input(first, shift, texel, shade) - input(first + 1, shift, texel, shade)) *
            input(first + 2, shift, texel, shade) / 255 + input(first + 3, shift, texel, shade)).coerceIn(0, 255)
        return argb(part(4, 24), part(0, 16), part(0, 8), part(0, 0))
    }

    private fun inside(arg: Int) = arg ushr 24 == segment || arg ushr 24 in others
    private fun place(arg: Int) = (arg and 0xffffff) + if (arg ushr 24 == segment) 0 else others.getValue(arg ushr 24)

    /** What a list has set so far. A list called from another one goes on with its caller's. */
    private class State {
        val vertices = arrayOfNulls<V>(16)
        var source = -1; var palette = -1; var image = -1; var size = 0
        var format = 0; var depthBits = 2
        var wrapS = 0; var wrapT = 0; var w = 32; var h = 32
        var scaleS = 0f; var scaleT = 0f
        var on = false
        var lit = true
        var light = -1
        var dark = 0xff7f7f7f.toInt()
    }

    private fun run(start: Int, glass: Boolean, corner: (V, Int) -> P) {
        rule(-1, 0)
        prim = -1
        env = -1
        State().run(start, glass, corner)
    }

    private fun State.run(start: Int, glass: Boolean, corner: (V, Int) -> P) {
        var at = start
        while (true) {
            require(--budget >= 0)
            val cmd = data.getInt(at)
            val arg = data.getInt(at + 4)
            at += 8
            when (cmd ushr 24) {
                0xb8 -> return
                6 -> if (inside(arg)) {
                    if (cmd and 0xff0000 != 0) at = place(arg) else this.run(place(arg), glass, corner)
                }
                3 -> if (inside(arg)) when (cmd ushr 16 and 255) {
                    0x86 -> light = data.getInt(place(arg)) ushr 8 or (255 shl 24)
                    0x88 -> dark = data.getInt(place(arg)) ushr 8 or (255 shl 24)
                }
                0xfc -> rule(cmd, arg)
                0xfa -> prim = arg ushr 8 or (arg shl 24)
                0xfb -> env = arg ushr 8 or (arg shl 24)
                0xb6 -> if (arg and 0x20000 != 0) lit = false
                0xb7 -> if (arg and 0x20000 != 0) lit = true
                0xbb -> {
                    on = cmd and 255 != 0
                    scaleS = (arg ushr 16) / 65536f / 32f
                    scaleT = (arg and 65535) / 65536f / 32f
                }
                0xfd -> { image = if (inside(arg)) place(arg) else -1; size = cmd ushr 19 and 3 }
                0xf0 -> palette = image
                0xf3, 0xf4 -> source = image
                0xf5 -> if (arg ushr 24 and 7 == 0) {
                    format = cmd ushr 21 and 7
                    depthBits = cmd ushr 19 and 3
                    // Mirror, clamp and how many bits of the coordinate repeat.
                    wrapT = arg ushr 14 and 0x3f
                    wrapS = arg ushr 4 and 0x3f
                }
                0xf2 -> if (arg ushr 24 and 7 == 0) {
                    w = ((arg ushr 12 and 0xfff) ushr 2) + 1
                    h = ((arg and 0xfff) ushr 2) + 1
                }
                4 -> if (inside(arg)) {
                    val n = (cmd and 0xffff) / 16
                    val first = cmd ushr 16 and 15
                    repeat(min(n, 16 - first)) {
                        val k = place(arg) + 16 * it
                        val x = data.getShort(k).toFloat(); val y = data.getShort(k + 2).toFloat(); val z = data.getShort(k + 4).toFloat()
                        vertices[first + it] = V(stand(put, x, y, z, 0), stand(put, x, y, z, 1), stand(put, x, y, z, 2),
                            data.getShort(k + 8) * scaleS, data.getShort(k + 10) * scaleT, data.getInt(k + 12))
                    }
                }
                0xbf -> {
                    val corners = intArrayOf(arg ushr 16 and 255, arg ushr 8 and 255, arg and 255)
                    if (corners.any { it / 10 > 15 || vertices[it / 10] == null }) continue
                    if (source >= 0 && leave(source)) continue
                    if (corners.all { requireNotNull(vertices[it / 10]).y < lowest }) continue
                    val texture = if (on && source >= 0) texture(source, palette, format, depthBits, w, h) ?: continue else null
                    val face = corners.map { i ->
                        val v = requireNotNull(vertices[i / 10])
                        corner(v, if (lit) shade(v, light, dark) else v.rgba ushr 8 or (v.rgba shl 24))
                    }
                    triangle(face, texture, wrapS, wrapT, glass)
                }
            }
        }
    }

    private fun shade(v: V, light: Int, dark: Int): Int {
        if (bright) return -1
        val l = (((v.rgba shr 24) * sun[0] + (v.rgba shl 8 shr 24) * sun[1] + (v.rgba shl 16 shr 24) * sun[2]) / 127f).coerceIn(0f, 1f)
        fun sum(part: (Int) -> Int) = min(255, part(dark) + (part(light) * l).toInt())
        return rgb(sum(::redOf), sum(::greenOf), sum(::blueOf))
    }

    private fun texture(at: Int, palette: Int, format: Int, bits: Int, w: Int, h: Int): Texture? =
        textures.getOrPut(listOf(at, palette, format, bits, w, h)) {
            if (w !in 1..256 || h !in 1..256 || at + (w * h * (4 shl bits) + 7) / 8 > data.limit()) return@getOrPut null
            if (format == 2 && (palette < 0 || palette + (if (bits == 0) 32 else 512) > data.limit())) return@getOrPut null
            // Rows start on a whole word.
            val row = ((w * (4 shl bits) + 63) / 64) * 8
            fun grey(i: Int, a: Int) = argb(a, i, i, i)
            val first = IntArray(w * h) { i ->
                val x = i % w
                val line = at + i / w * row
                if (line + row > data.limit()) return@getOrPut null
                when (bits) {
                    0 -> {
                        val v = data.get(line + x / 2).toInt() ushr (if (x % 2 == 0) 4 else 0) and 15
                        when (format) {
                            2 -> PageBanks.rgba(data.getShort(palette + 2 * v).toInt())
                            3 -> grey((v ushr 1) * 255 / 7, (v and 1) * 255)
                            else -> grey(v * 17, v * 17)
                        }
                    }
                    1 -> {
                        val v = data.get(line + x).toInt() and 255
                        when (format) {
                            2 -> PageBanks.rgba(data.getShort(palette + 2 * v).toInt())
                            3 -> grey((v ushr 4) * 17, (v and 15) * 17)
                            else -> grey(v, v)
                        }
                    }
                    2 -> {
                        val v = data.getShort(line + 2 * x).toInt() and 65535
                        if (format == 3) grey(v ushr 8, v and 255) else PageBanks.rgba(v)
                    }
                    else -> data.getInt(line + 4 * x).let { it ushr 8 or (it shl 24) }
                }
            }
            // Smaller copies, so that far ground isn't grains of its texture.
            val levels = mutableListOf(first)
            var lw = w
            var lh = h
            while (lw > 1 && lh > 1 && lw % 2 == 0 && lh % 2 == 0) {
                val big = levels.last()
                val bw = lw
                lw /= 2
                lh /= 2
                levels += IntArray(lw * lh) { i ->
                    val k = i / lw * 2 * bw + i % lw * 2
                    val four = intArrayOf(big[k], big[k + 1], big[k + bw], big[k + bw + 1])
                    val alpha = four.sumOf { alphaOf(it) }
                    fun mean(part: (Int) -> Int) = if (alpha == 0) 0 else four.sumOf { part(it) * alphaOf(it) } / alpha
                    argb(alpha / 4, mean(::redOf), mean(::greenOf), mean(::blueOf))
                }
            }
            Texture(levels, w, h)
        }

    private fun wrap(value: Int, size: Int, how: Int): Int {
        val mask = how and 15
        if (how and 0x20 != 0 || mask == 0) return value.coerceIn(0, size - 1)
        val period = min(1 shl mask, size)
        val turn = Math.floorDiv(value, period)
        val inside = Math.floorMod(value, period)
        return if (how and 0x10 != 0 && turn and 1 != 0) period - 1 - inside else inside
    }

    private fun triangle(face: List<P>, texture: Texture?, wrapS: Int, wrapT: Int, glass: Boolean) {
        if (space) {
            // Seen from an eye: cut at the near plane, then bring the corners onto the picture.
            val cut = mutableListOf<P>()
            for (i in face.indices) {
                val a = face[i]
                val b = face[(i + 1) % 3]
                if (a.w >= NEAR) cut += a
                if (a.w >= NEAR != b.w >= NEAR) {
                    val k = (NEAR - a.w) / (b.w - a.w)
                    fun mix(p: Float, q: Float) = p + (q - p) * k
                    cut += P(mix(a.x, b.x), mix(a.y, b.y), 0f, NEAR, mix(a.s, b.s), mix(a.t, b.t), a.light)
                }
            }
            val flat = cut.map { P(it.x / it.w + width / 2f, it.y / it.w + height / 2f, 1e6f / it.w, 1f / it.w, it.s / it.w, it.t / it.w, it.light) }
            for (i in 2 until flat.size) fill(flat[0], flat[i - 1], flat[i], texture, wrapS, wrapT, glass)
        } else fill(face[0], face[1], face[2], texture, wrapS, wrapT, glass)
    }

    private fun fill(a: P, b: P, c: P, texture: Texture?, wrapS: Int, wrapT: Int, glass: Boolean) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val ex = c.x - a.x; val ey = c.y - a.y
        val den = dy * ex - dx * ey
        if (den <= 1e-6f) return
        val left = max(0, minOf(a.x, b.x, c.x).toInt()); val right = min(width - 1, maxOf(a.x, b.x, c.x).toInt())
        val top = max(0, minOf(a.y, b.y, c.y).toInt()); val bottom = min(height - 1, maxOf(a.y, b.y, c.y).toInt())
        // How many texels one pixel covers decides which copy is read.
        val level = if (texture == null) 0 else {
            val covered = abs((b.s / b.w - a.s / a.w) * (c.t / c.w - a.t / a.w) - (c.s / c.w - a.s / a.w) * (b.t / b.w - a.t / a.w)) / den
            (log2(max(1f, covered)) / 2 + .3f).toInt().coerceIn(0, texture.levels.size - 1)
        }
        for (y in top..bottom) for (x in left..right) {
            val px = x + .5f - a.x
            val py = y + .5f - a.y
            val u = (py * ex - px * ey) / den
            val v = (dy * px - dx * py) / den
            if (u < 0 || v < 0 || u + v > 1f) continue
            val i = y * width + x
            val near = a.near + (b.near - a.near) * u + (c.near - a.near) * v
            if (near < depth[i]) continue
            val k = 1 - u - v
            fun light(shift: Int) = ((a.light ushr shift and 255) * k + (b.light ushr shift and 255) * u + (c.light ushr shift and 255) * v).toInt()
            val shade = argb(light(24), light(16), light(8), light(0))
            var texel = -1
            if (texture != null) {
                val w = a.w + (b.w - a.w) * u + (c.w - a.w) * v
                val s = wrap(floor((a.s + (b.s - a.s) * u + (c.s - a.s) * v) / w).toInt(), texture.width, wrapS) shr level
                val t = wrap(floor((a.t + (b.t - a.t) * u + (c.t - a.t) * v) / w).toInt(), texture.height, wrapT) shr level
                texel = texture.levels[level][t * (texture.width shr level) + s]
            }
            val colour = mixed(texel, shade)
            val alpha = alphaOf(colour)
            val red = redOf(colour)
            val green = greenOf(colour)
            val blue = blueOf(colour)
            if (glass) {
                if (alpha < 8) continue
                val under = pixels[i]
                val rest = alphaOf(under) * (255 - alpha) / 255
                val whole = alpha + rest
                fun over(top: Int, low: Int) = (top * alpha + low * rest) / whole
                pixels[i] = argb(whole, over(red, redOf(under)), over(green, greenOf(under)), over(blue, blueOf(under)))
            } else {
                if (alpha < 128) continue
                pixels[i] = rgb(red, green, blue)
                depth[i] = near
            }
        }
    }

    private companion object {
        fun argb(a: Int, r: Int, g: Int, b: Int) = a shl 24 or (r shl 16) or (g shl 8) or b
        fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b)
        fun alphaOf(c: Int) = c ushr 24
        fun redOf(c: Int) = c ushr 16 and 255
        fun greenOf(c: Int) = c ushr 8 and 255
        fun blueOf(c: Int) = c and 255
        const val NEAR = 40f
        const val THIRD = .57735f
    }
}
