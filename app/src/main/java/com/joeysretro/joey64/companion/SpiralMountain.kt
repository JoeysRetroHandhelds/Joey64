package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.WeakHashMap
import java.util.zip.Inflater
import kotlin.math.*

/** Cartridge world models. Only Spiral Mountain has the marked path. */
internal object SpiralMountain {
    private const val W = 1920
    private const val H = 1080
    private const val SIDE = (W - 1240) / 2f
    private class Vertex(val x: Float, val y: Float, val q: Float,
                         val u: Float, val v: Float, val r: Float, val g: Float, val b: Float,
                         val clear: Boolean)
    private class Texture(val width: Int, val height: Int, val pixels: IntArray)
    private val trails = WeakHashMap<Bitmap, List<Pair<Float, Float>>>()

    // Build once on the artwork worker. No triangle processing during frame updates.
    fun render(decodedBank: ByteBuffer, rom: ByteBuffer, overlayOffset: Int): Bitmap {
        val packed = ByteArray(28146)
        rom.duplicate().apply { position(overlayOffset); get(packed) }
        val overlay = ByteArray(54804)
        val inflater = Inflater(true)
        try {
            inflater.setInput(packed)
            require(inflater.inflate(overlay) == overlay.size && inflater.finished())
        } finally {
            inflater.end()
        }
        val view = View()
        val vertices = view.model(decodedBank.duplicate().order(ByteOrder.BIG_ENDIAN))
        view.model(ByteBuffer.wrap(overlay))
        // Paired vertices on the inner and outer edges of the rising grass ledge.
        val edges = intArrayOf(1650,1626, 1655,1628, 1656,1629, 1663,1636, 1664,1639,
            1794,1646, 1670,1645, 1675,1652, 1620,1651, 1621,1658, 1625,1625)
        val path = edges.toList().chunked(2).map { (i, j) ->
            val a = vertices[i]
            val b = vertices[j]
            (a.x + b.x) / 2 - SIDE to (a.y + b.y) / 2
        }
        val bitmap = Bitmap.createBitmap(view.pixels, W, H, Bitmap.Config.ARGB_8888)
        synchronized(trails) { trails[bitmap] = path }
        return bitmap
    }

    data class Camera(val yaw: Float, val pitch: Float, val x: Float, val y: Float, val z: Float,
                      val distance: Float, val lens: Float, val horizon: Float, val near: Float,
                      val sky: Int = 0x83c7f5, val skipClear: Boolean = false,
                      val floor: Int = sky)

    fun landscape(camera: Camera, terrain: ByteBuffer, detail: ByteBuffer): Bitmap {
        val view = View(camera)
        view.model(terrain)
        view.model(detail)
        return Bitmap.createBitmap(view.pixels, W, H, Bitmap.Config.ARGB_8888)
    }

    private class View(private val camera: Camera = Camera(.79f,.62f,0f,910f,0f,5000f,1450f,435f,1200f)) {
        val pixels = IntArray(W * H) { (if (it < W * H * 3 / 10) camera.sky else camera.floor) or (255 shl 24) }
        private val depth = FloatArray(W * H)
        private val yaw = camera.yaw
        private val pitch = camera.pitch
        private fun ByteBuffer.byte(p: Int) = get(p).toInt() and 255
        private fun ByteBuffer.short(p: Int) = getShort(p).toInt() and 65535

        private fun texture(d: ByteBuffer, header: Int, data: Int, wide: Boolean): Texture {
            val w = d.byte(header+8)
            val h = d.byte(header+9)
            val format = d.short(header+4).let { if (wide && it == 1) 4 else it }
            val p = data + d.getInt(header)
            require(w in 1..256 && h in 1..256)
            val colors = IntArray(w*h) { i ->
                when (format) {
                    1, 4 -> {
                        val index = if (format == 4) d.byte(p+512+i) else {
                            val pair = d.byte(p+32+i/2)
                            if (i % 2 == 0) pair ushr 4 else pair and 15
                        }
                        val rgba = d.short(p+index*2)
                        val high = ((rgba and 0xf800) shl 8) or ((rgba and 0x7c0) shl 5) or ((rgba and 62) shl 2)
                        (-(rgba and 1) shl 24) or high or ((high ushr 5) and 0x070707)
                    }
                    2 -> PageBanks.rgba(d.short(p+2*i))
                    8 -> Integer.rotateRight(d.getInt(p+i*4), 8)
                    16 -> (d.byte(p+i) * 0x010101) or -0x1000000
                    else -> error("Unknown map texture")
                }
            }
            return Texture(w, h, colors)
        }

        fun model(d: ByteBuffer): Array<Vertex> {
            val count = d.short(60)
            require(count in 1..180)
            val dl = d.getInt(12)
            val commands = d.getInt(dl)
            require(commands in 1..65000)
            // Edited cartridges list 256-colour textures as 16-colour ones; the tile command has the truth.
            val wide = mutableSetOf<Int>()
            var loaded = -1
            repeat(commands) { i ->
                val word = d.getInt(dl+8+i*8)
                val arg = d.getInt(dl+12+i*8)
                if (word ushr 24 == 0xfd) loaded = arg and 0xffffff
                else if (word ushr 24 == 0xf5 && (arg ushr 24) and 7 == 0 && (word ushr 9) and 511 != 0 &&
                    (word ushr 19) and 31 == 9) wide += loaded - 512 // Its pixels follow its palette.
            }
            val materials = (0 until count).associate { i ->
                val p = 64+i*16
                d.getInt(p) to texture(d, p, 64+count*16, d.getInt(p) in wide)
            }
            val vi = d.getInt(16)
            val size = d.short(50)
            require(size in 1..16000)
            val vertices = Array(size) { i ->
                val p = vi+24+i*16
                val x = d.getShort(p) - camera.x
                val y = d.getShort(p+2) - camera.y
                val z = d.getShort(p+4) - camera.z
                val toward = sin(yaw)*x + cos(yaw)*z
                val q = 1f / (camera.distance - toward*cos(pitch) - y*sin(pitch))
                Vertex(W/2f + camera.lens*q*(cos(yaw)*x - sin(yaw)*z),
                    camera.horizon + camera.lens*q*(toward*sin(pitch) - y*cos(pitch)), q,
                    d.getShort(p+8)*q/64f, d.getShort(p+10)*q/64f,
                    d.byte(p+12)/255f, d.byte(p+13)/255f, d.byte(p+14)/255f, d.byte(p+15) == 0)
            }
            var first = 0
            var material: Texture? = null
            fun triangle(word: Int) {
                val a = vertices[first+((word ushr 17) and 127)]
                val b = vertices[first+((word ushr 9) and 127)]
                val c = vertices[first+((word ushr 1) and 127)]
                // Walls the game keeps invisible.
                if (camera.skipClear && a.clear && b.clear && c.clear) return
                raster(a, b, c, material ?: return)
            }
            repeat(commands) { i ->
                val word = d.getInt(dl+8+i*8)
                val arg = d.getInt(dl+12+i*8)
                when (word ushr 24) {
                    0xfd -> materials[arg and 0xffffff]?.let { material = it }
                    4 -> first = (arg and 0xffffff)/16
                    0xb1 -> { triangle(word); triangle(arg) }
                    0xbf -> triangle(arg)
                }
            }
            return vertices
        }

        private fun raster(a: Vertex, b: Vertex, c: Vertex, t: Texture) {
            if (minOf(a.q,b.q,c.q) <= 0 || maxOf(a.q,b.q,c.q) > 1f/camera.near) return
            val x0 = max(0, minOf(a.x,b.x,c.x).toInt())
            val x1 = min(W-1, maxOf(a.x,b.x,c.x).toInt())
            val y0 = max(0, minOf(a.y,b.y,c.y).toInt())
            val y1 = min(H-1, maxOf(a.y,b.y,c.y).toInt())
            if (x1 < x0 || y1 < y0) return
            val area = (b.y-c.y)*(a.x-c.x) + (c.x-b.x)*(a.y-c.y)
            if (abs(area) < .001f) return
            for (y in y0..y1) for (x in x0..x1) {
                val dx = x+.5f-c.x
                val dy = y+.5f-c.y
                val u = ((b.y-c.y)*dx + (c.x-b.x)*dy)/area
                val v = ((c.y-a.y)*dx + (a.x-c.x)*dy)/area
                val w = 1f-u-v
                if (minOf(u,v,w) < -.00001f) continue
                val i = y*W+x
                val q = u*a.q + v*b.q + w*c.q
                if (q <= depth[i]) continue
                val tx = floor((u*a.u+v*b.u+w*c.u)/q).toInt() and (t.width-1)
                val ty = floor((u*a.v+v*b.v+w*c.v)/q).toInt() and (t.height-1)
                val color = t.pixels[ty*t.width+tx]
                if (color ushr 24 == 0) continue
                val r = ((color ushr 16 and 255)*(u*a.r+v*b.r+w*c.r)).toInt()
                val g = ((color ushr 8 and 255)*(u*a.g+v*b.g+w*c.g)).toInt()
                val blue = ((color and 255)*(u*a.b+v*b.b+w*c.b)).toInt()
                pixels[i] = -0x1000000 or (r shl 16) or (g shl 8) or blue
                depth[i] = q
            }
        }
    }

    fun background(c: Canvas, art: Map<String, Bitmap>) {
        c.drawBitmap(art.getValue("mountain"), null, RectF(-SIDE, 0f, 1240f+SIDE, 1080f), Paint(Paint.FILTER_BITMAP_FLAG))
    }
    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val progress = values.getValue("completion").coerceIn(0, 100)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun solid(color: Long) {
            ink.shader = null
            ink.color = color.toInt()
        }
        fun oval(x: Float, y: Float, w: Float, h: Float, color: Long) {
            solid(color)
            c.drawOval(x-w, y-h, x+w, y+h, ink)
        }
        fun picture(key: String, x: Float, y: Float, height: Float, alpha: Int = 255) {
            val im = art.getValue(key)
            val dx = height * im.width / im.height * .5f
            solid(0xffffffff)
            ink.alpha = alpha
            c.drawCenteredImage(im, null, x, y-height/2, 2*dx, height, ink)
        }
        // A hack's own places have no marked path.
        val trail = art["mountain"]?.let { synchronized(trails) { trails[it] } }
        val spiral = values["map"] == 1 && trail != null
        if (spiral && "@level" !in art) background(c, art)
        LevelPictures.shade(c, course = false)
        if (trail != null && spiral) {
            val step = progress * trail.lastIndex / 100f
            val i = min(step.toInt(), trail.lastIndex-1)
            val (x, y) = trail[i]
            val markerX = x + (trail[i+1].first-x)*(step-i)
            val markerY = y + (trail[i+1].second-y)*(step-i)
            val path = Path()
            path.moveTo(trail.first().first, trail.first().second)
            // The far side is indicated with dots, so the line never becomes a second ledge.
            for (j in 0..i) {
                val (startX, startY) = trail[j]
                val endX = if (i == j) markerX else trail[j+1].first
                val endY = if (i == j) markerY else trail[j+1].second
                if (j in 3..6) {
                    val dots = if (i == j) ((step-i)*5).toInt() else 5
                    for (n in 1..dots) {
                        val f = n / 5f
                        oval(startX+(trail[j+1].first-startX)*f,
                            startY+(trail[j+1].second-startY)*f, 5f, 5f, 0xccffdb58)
                    }
                    path.moveTo(endX, endY)
                } else path.lineTo(endX, endY)
            }
            ink.style = Paint.Style.STROKE
            ink.strokeCap = Paint.Cap.ROUND
            solid(0xaa522c0a)
            ink.strokeWidth = 17f
            c.drawPath(path, ink)
            solid(0xffffcf28)
            ink.strokeWidth = 10f
            c.drawPath(path, ink)
            ink.style = Paint.Style.FILL
            oval(markerX, markerY, 20f, 12f, 0xffffcf28)
            picture("face", markerX, markerY-58f, 119f)

        }

        // Feather a shadow under the gold percentage where the sandy path crosses the HUD.
        if (trail != null) for (i in 0..11) oval(176f, 221f, 171f-i*5f, 76f-i*3f, 0x220f0904)
        val max = values.getValue("max").coerceIn(1, 8)
        val top = 4
        for (i in 0 until max) {
            val second = i >= top
            val j = if (second) i-top else i
            picture("health", 176f + (j-1.5f)*78f, if (second) 137f else 63f,
                72f, if (i < values.getValue("health")) 255 else 67)
        }
        for (i in 0..5) oval(105f+i*206f, 937f, 62f, 13f, 0x550a300e)
    }
}
