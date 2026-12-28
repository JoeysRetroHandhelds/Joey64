package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

/** NB7E title flyby, map 395. Project the visible landscape lists from the cartridge. */
internal object LairView {
    private const val W = 1920
    private const val H = 1080
    private class Vertex(val x: Float, val y: Float, val q: Float,
                         val u: Float, val v: Float, val r: Float, val g: Float, val b: Float)
    private class Texture(val width: Int, val height: Int, val pixels: IntArray)

    // Lists visible from the camera as the logo settles over the bridge.
    private val terrain = intArrayOf(
        0x1fda8, 0x22098, 0x22148, 0x231c8, 0x232c0, 0x24db0, 0x251c8,
        0x25448, 0x255d8, 0x25858, 0x259f8, 0x25af0, 0x25bc0, 0x25cc0,
        0x25db8, 0x2dae8, 0x2dd08, 0x2de78, 0x2e2c8, 0x2e388, 0x2e460,
        0x2e518, 0x2e5f0, 0x2e6b8, 0x2e850, 0x2e918, 0x2ea28, 0x2eaf0,
        0x2eef0, 0x30b90, 0x30d68, 0x30f68, 0x35dd0, 0x35ee0, 0x35f98,
        0x36a50, 0x37008, 0x37168, 0x374a8, 0x37540, 0x375d8
    )

    fun render(data: ByteBuffer): Bitmap {
        require(data.limit() == 535972 && data.getInt(0) == 11)
        val view = View()
        view.project(data)
        return Bitmap.createBitmap(view.pixels,W,H,Bitmap.Config.ARGB_8888)
    }

    private class View {
        val pixels = IntArray(W*H) { i ->
            val t = min(1f, (i/W)/630f)
            -0x1000000 or ((94+148*t).toInt() shl 16) or ((159+72*t).toInt() shl 8) or (225-64*t).toInt()
        }
        private val depth = FloatArray(W*H)
        fun project(data: ByteBuffer) {
            fun word(p: Int) = data.getShort(p).toInt()
            fun byte(p: Int) = data.get(p).toInt() and 255
            val materials = (0 until 73).associate { j ->
                val header = 0x58+j*8
                val offset = data.getInt(header)
                val w = byte(header+6)
                val h = byte(header+7)
                require(w in listOf(32,64) && h in listOf(32,64))
                val base = 0x2a0+offset
                val texels = IntArray(w*h) { i ->
                    val pair = byte(base+32+i/2)
                    val index = if (i%2 == 0) pair ushr 4 else pair and 15
                    val v = word(base+index*2)
                    val rgb = ((v and 0xf800) shl 8) or ((v and 0x7c0) shl 5) or ((v and 62) shl 2)
                    (-(v and 1) shl 24) or rgb or ((rgb ushr 5) and 0x070707)
                }
                offset to Texture(w,h,texels)
            }
            val vertices = Array(7537) { i ->
                val p = 0x5a548+i*16
                val x = word(p).toFloat()
                val y = word(p+2).toFloat()
                val z = word(p+4).toFloat()
                val q = 1f/(.432983f*x-.021759f*y-.249084f*z+536.698f)
                Vertex(W/2f + 960f*q*(.513748f*x+.893066f*z+1929.858f),
                    H/2f - 540f*q*(.068695f*x+1.819275f*y-.03952f*z-3844.063f),q,
                    word(p+8)*q/64f,word(p+10)*q/64f,
                    byte(p+12)/255f,byte(p+13)/255f,byte(p+14)/255f)
            }
            val cache = arrayOfNulls<Vertex>(32)
            var material: Texture? = null
            fun triangle(cmd: Int) {
                val a = cache[cmd ushr 17 and 31] ?: return
                val b = cache[cmd ushr 9 and 31] ?: return
                val c = cache[cmd ushr 1 and 31] ?: return
                raster(a,b,c,material ?: return)
            }
            var budget = 12058
            for (start in terrain) {
                var p = start
                while (true) {
                    require(--budget >= 0 && p < 0x37678)
                    val cmd = data.getInt(p)
                    val arg = data.getInt(p+4)
                    p += 8
                    when (cmd ushr 24) {
                        0xdf -> break
                        0xfd -> materials[arg and 0xffffff]?.let { material = it }
                        1 -> {
                            val count = cmd ushr 12 and 255
                            val first = (cmd ushr 1 and 127)-count
                            require(first >= 0 && first+count <= 32)
                            for (i in 0 until count) cache[first+i] = vertices[(arg and 0xffffff)/16+i]
                        }
                        5 -> triangle(cmd)
                        6 -> { triangle(cmd); triangle(arg) }
                    }
                }
            }
        }

        private fun raster(a: Vertex, b: Vertex, c: Vertex, t: Texture) {
            if (minOf(a.q,b.q,c.q) <= 0 || maxOf(a.q,b.q,c.q) > 1f/40f) return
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

}
