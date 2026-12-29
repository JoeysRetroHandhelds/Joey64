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
                         val u: Float, val v: Float, val r: Float, val g: Float, val b: Float)
    private class Texture(val width: Int, val height: Int, val pixels: IntArray)
    private val summit = Camera(.79f,.62f,0f,910f,0f,5000f,1450f,435f,1200f)
    private const val STEP = 4
    private class Trail(val path: List<Pair<Float, Float>>, val distances: ShortArray)
    private val trails = WeakHashMap<Bitmap, Trail>()

    internal data class Pin(val x: Float, val y: Float, val hidden: Boolean)

    // The gold trail measures completion. Only the separate pin follows the player.
    internal fun locate(values: Map<String, Int>, distances: ShortArray): Pin? {
        if (values["map"] != 1) return null
        val x = Float.fromBits(values["bearX"] ?: return null) - summit.x
        val y = Float.fromBits(values["bearY"] ?: return null) - summit.y
        val z = Float.fromBits(values["bearZ"] ?: return null) - summit.z
        val toward = sin(summit.yaw)*x + cos(summit.yaw)*z
        val distance = summit.distance - toward*cos(summit.pitch) - y*sin(summit.pitch)
        if (distance !in summit.near..16000f) return null
        val scale = summit.lens / distance
        val u = 620f + scale*(cos(summit.yaw)*x - sin(summit.yaw)*z)
        val v = summit.horizon + scale*(toward*sin(summit.pitch) - y*cos(summit.pitch))
        // No clamping onto a different place or into the counters outside the view.
        if (u !in 60f..1180f || v !in 158f..806f || (u < 380 && v < 370)) return null
        val at = v.toInt()/STEP * (W/STEP) + (u + SIDE).toInt()/STEP
        val surface = distances[at].toInt()
        return Pin(u, v, surface > 0 && surface + 100 < distance)
    }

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
        synchronized(trails) { trails[bitmap] = Trail(path, view.distances()) }
        return bitmap
    }

    data class Camera(val yaw: Float, val pitch: Float, val x: Float, val y: Float, val z: Float,
                      val distance: Float, val lens: Float, val horizon: Float, val near: Float,
                      val sky: Int = 0x83c7f5)

    fun landscape(camera: Camera, terrain: ByteBuffer, detail: ByteBuffer): Bitmap {
        val view = View(camera)
        view.model(terrain)
        view.model(detail)
        return Bitmap.createBitmap(view.pixels, W, H, Bitmap.Config.ARGB_8888)
    }

    private class View(private val camera: Camera = summit) {
        val pixels = IntArray(W * H) { camera.sky or (255 shl 24) }
        private val depth = FloatArray(W * H)
        // Keep only one depth per 4x4 tile from the existing rasterizer.
        fun distances() = ShortArray((W/STEP)*(H/STEP)) { i ->
            val q = depth[(i/(W/STEP)*STEP + STEP/2)*W + (i%(W/STEP))*STEP + STEP/2]
            if (q == 0f) 0 else (1f/q).roundToInt().coerceIn(1,32767).toShort()
        }

        private val yaw = camera.yaw
        private val pitch = camera.pitch
        private fun ByteBuffer.byte(p: Int) = get(p).toInt() and 255
        private fun ByteBuffer.short(p: Int) = getShort(p).toInt() and 65535

        private fun texture(d: ByteBuffer, header: Int, data: Int): Texture {
            val w = d.byte(header+8)
            val h = d.byte(header+9)
            val format = d.short(header+4)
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
            val materials = (0 until count).associate { i ->
                val p = 64+i*16
                d.getInt(p) to texture(d, p, 64+count*16)
            }
            val vi = d.getInt(16)
            val size = d.short(vi+20)
            require(size in 1..12000)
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
                    d.byte(p+12)/255f, d.byte(p+13)/255f, d.byte(p+14)/255f)
            }
            val dl = d.getInt(12)
            val commands = d.getInt(dl)
            require(commands in 1..65000)
            var first = 0
            var material: Texture? = null
            fun triangle(word: Int) {
                val a = vertices[first+((word ushr 17) and 127)]
                val b = vertices[first+((word ushr 9) and 127)]
                val c = vertices[first+((word ushr 1) and 127)]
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
            c.drawBitmap(im, null, RectF(x-dx, y-height/2, x+dx, y+height/2), ink)
        }
        val spiral = values["map"] == 1
        if (spiral && "@level" !in art) background(c, art)
        LevelPictures.shade(c, course = false)
        if (spiral) {
            val terrain = synchronized(trails) { trails.getValue(art.getValue("mountain")) }
            val trail = terrain.path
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
            locate(values, terrain.distances)?.let { pin ->
                val cy = pin.y - 41f
                if (pin.hidden) {
                    // The face can be seen through the column only as a faint dotted outline.
                    for (n in 0 until 16) {
                        val angle = n * (PI.toFloat()/8)
                        oval(pin.x + cos(angle)*40f, cy + sin(angle)*40f, 3f, 3f, 0xcaffffff)
                    }
                    picture("face", pin.x, cy, 72f, 112)
                } else {
                    oval(pin.x, pin.y, 14f, 6f, 0xcc241302)
                    picture("face", pin.x, cy, 86f)
                }
            }

        }

        // Feather a shadow under the gold percentage where the sandy path crosses the HUD.
        for (i in 0..11) oval(176f, 221f, 171f-i*5f, 76f-i*3f, 0x220f0904)
        val max = values.getValue("max").coerceIn(1, 8)
        val top = (max+1)/2
        for (i in 0 until max) {
            val second = i >= top
            val count = if (second) max-top else top
            val j = if (second) i-top else i
            picture("health", 176f + (j-(count-1)/2f)*78f, if (second) 137f else 63f,
                72f, if (i < values.getValue("health")) 255 else 67)
        }
        for (i in 0..5) oval(105f+i*206f, 937f, 62f, 13f, 0x550a300e)
    }
}
