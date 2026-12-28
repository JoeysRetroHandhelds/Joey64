package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import java.nio.ByteBuffer
import kotlin.math.*

/** Project the title model's high-detail display lists at the destination resolution. */
internal object CloudRider {
    private data class Vertex(val x: Float, val y: Float, val z: Float,
                              val s: Float, val t: Float, val light: Float)

    fun render(bank: Bitmap, face: Bitmap, size: Int): Bitmap {
        require(size in 32..1536 && bank.width == 128 && bank.height == 128)
        require(face.width == 32 && face.height == 32)
        // The intensity bank carries each byte losslessly in its alpha channel.
        val bytes = IntArray(16384)
        bank.getPixels(bytes, 0, 128, 0, 0, 128, 128)
        val data = ByteBuffer.wrap(ByteArray(bytes.size) { (bytes[it] ushr 24).toByte() })
        val tex = IntArray(1024)
        face.getPixels(tex, 0, 32, 0, 0, 32, 32)
        val pixels = IntArray(size * size)
        val depth = FloatArray(pixels.size) { Float.NEGATIVE_INFINITY }
        fun mix(a: Int, b: Int, f: Float): Int {
            val w = (f * 256).toInt()
            val rb = ((a and 0xff00ff) * (256-w) + (b and 0xff00ff) * w) ushr 8
            val g = ((a and 0xff00) * (256-w) + (b and 0xff00) * w) ushr 8
            return (rb and 0xff00ff) or (g and 0xff00)
        }
        fun texture(s: Float, t: Float): Int {
            val u = s.coerceIn(0f, 30.999f)
            val v = t.coerceIn(0f, 30.999f)
            val i = v.toInt()*32 + u.toInt()
            return mix(mix(tex[i], tex[i+1], u%1f), mix(tex[i+32], tex[i+33], u%1f), v%1f)
        }
        fun triangle(a: Vertex, b: Vertex, c: Vertex, color: Int) {
            val det = (b.y-c.y)*(a.x-c.x) + (c.x-b.x)*(a.y-c.y)
            if (abs(det) < .001f) return
            val x0 = max(0, minOf(a.x,b.x,c.x).toInt())
            val x1 = min(size-1, maxOf(a.x,b.x,c.x).toInt())
            val y0 = max(0, minOf(a.y,b.y,c.y).toInt())
            val y1 = min(size-1, maxOf(a.y,b.y,c.y).toInt())
            for (y in y0..y1) for (x in x0..x1) {
                val u = ((b.y-c.y)*(x-c.x) + (c.x-b.x)*(y-c.y))/det
                val v = ((c.y-a.y)*(x-c.x) + (a.x-c.x)*(y-c.y))/det
                val w = 1f-u-v
                if (minOf(u,v,w) < -.0001f) continue
                val i = y*size+x
                val z = a.z*u + b.z*v + c.z*w
                if (z <= depth[i]) continue
                depth[i] = z
                val base = if (color != 0) color else texture(
                    a.s*u+b.s*v+c.s*w, a.t*u+b.t*v+c.t*w)
                val light = a.light*u+b.light*v+c.light*w
                fun shade(shift: Int) = (((base ushr shift) and 255)*light).toInt().coerceIn(0,255)
                pixels[i] = -0x1000000 or (shade(16) shl 16) or (shade(8) shl 8) or shade(0)
            }
        }
        val cache = arrayOfNulls<Vertex>(32)
        fun part(node: Int, start: Int, end: Int) {
            val joint = 0x3594 + node*44
            val dx = data.getFloat(joint+8)
            val dy = data.getFloat(joint+12)
            val dz = data.getFloat(joint+16)
            var color = 0
            for (pos in start until end step 8) {
                val word = data.getInt(pos)
                val arg = data.getInt(pos+4)
                fun point(k: Int) = requireNotNull(cache[(data.get(pos+k).toInt() and 255)/2])
                when (word ushr 24) {
                    0xfa -> color = arg ushr 8
                    1 -> {
                        val count = (word ushr 12) and 255
                        val first = ((word ushr 1) and 127) - count
                        repeat(count) { i ->
                            val p = (arg and 0xffffff) + 16*i
                            val x = data.getShort(p)+dx
                            val y = data.getShort(p+2)+dy
                            val z = data.getShort(p+4)+dz
                            val light = .88f + (-.32f*data[p+12] + .68f*data[p+13] + .52f*data[p+14])*.0026f
                            cache[first+i] = Vertex(
                                size*(.5f + (.98877f*x+.14944f*z)/262f),
                                size*(.5f - y/262f), .98877f*z-.14944f*x,
                                data.getShort(p+8)*0xadbe/2097152f - 0x266/4f - .5f,
                                data.getShort(p+10)*0x224a/2097152f - 0x49/4f - .5f, light)
                        }
                    }
                    5, 6 -> {
                        triangle(point(1),point(2),point(3),color)
                        if (word ushr 24 == 6) triangle(point(5),point(6),point(7),color)
                    }
                }
            }
        }
        part(5, 0x1fd8, 0x2190)
        part(7, 0x22e0, 0x2498)
        part(9, 0x25e0, 0x29f8)
        part(11, 0x2db0, 0x2f18)
        part(13, 0x3068, 0x31d8)
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
