package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor

/** Orthographic view of the all-range fighter. Decoded once per cartridge bank. */
internal object FlightModel {
    private const val W = 640
    private const val H = 420
    private class Vertex(val x: Float, val y: Float, val depth: Float, val u: Float, val v: Float, val light: Float)

    fun render(data: ByteBuffer): Bitmap =
        Bitmap.createBitmap(pixels(data), W, H, Bitmap.Config.ARGB_8888)

    fun pixels(data: ByteBuffer): IntArray {
        val src = data.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(src.limit() == 50448)
        val colors = IntArray(W*H)
        val depth = FloatArray(colors.size) { Float.NEGATIVE_INFINITY }
        var vertices = emptyArray<Vertex>()
        var texture = -1
        var width = 0
        var height = 0
        var faces = 0

        fun vertex(at: Int): Vertex {
            fun s(i: Int) = src.getShort(at+i).toFloat()
            val y = s(2)
            val z = s(4)
            val light = .86f + (src[at+13] - src[at+12]*.65f + src[at+14]*.4f)/430f
            return Vertex(320 + s(0)*3, 218 - 3*(z*.95f+y*.312f),
                y*.95f-z*.312f, s(8)/32, s(10)/32, light)
        }
        fun face(indices: Int) {
            fun point(shift: Int) = vertices[(indices ushr shift and 255)/2]
            val a = point(16)
            val b = point(8)
            val c = point(0)
            faces++
            val det = (b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x)
            if (abs(det) < .001f) return
            val left = minOf(a.x,b.x,c.x).toInt().coerceAtLeast(0)
            val right = maxOf(a.x,b.x,c.x).toInt().coerceAtMost(W-1)
            val top = minOf(a.y,b.y,c.y).toInt().coerceAtLeast(0)
            val bottom = maxOf(a.y,b.y,c.y).toInt().coerceAtMost(H-1)
            require(texture >= 0 && width in 8..64 && height in 8..32)
            for (y in top..bottom) for (x in left..right) {
                val dx = x+.5f-a.x
                val dy = y+.5f-a.y
                val j = (dx*(c.y-a.y)-dy*(c.x-a.x))/det
                val k = (dy*(b.x-a.x)-dx*(b.y-a.y))/det
                val i = 1-j-k
                if (minOf(i,j,k) < -.00001f) continue
                val z = i*a.depth+j*b.depth+k*c.depth
                val index = y*W+x
                if (z <= depth[index]) continue
                val u = floor(i*a.u+j*b.u+k*c.u).toInt() and (width-1)
                val v = floor(i*a.v+j*b.v+k*c.v).toInt() and (height-1)
                val rgba = src.getShort(texture+2*(v*width+u)).toInt()
                val light = (i*a.light+j*b.light+k*c.light)*255/31
                fun channel(n: Int) = (((rgba ushr n) and 31)*light).toInt().coerceIn(0,255)
                colors[index] = (255 shl 24) or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
                depth[index] = z
            }
        }
        // Only the fixed, non-nested display list in segment 4 is needed.
        for (pc in 0x3bd0 until 0x3ea8 step 8) {
            val a = src.getInt(pc)
            val b = src.getInt(pc+4)
            val offset = b and 0xffffff
            when (a ushr 24) {
                0xfd -> { require(b ushr 24 == 4); texture = offset }
                0xf2 -> {
                    width = (b ushr 14 and 1023)+1
                    height = (b ushr 2 and 1023)+1
                }
                0x04 -> {
                    require(b ushr 24 == 4)
                    vertices = Array(a ushr 10 and 63) { vertex(offset+it*16) }
                }
                0xb1 -> { face(a); face(b) }
                0xbf -> face(b)
                0xb8 -> { require(faces == 76); return colors }
                0xf5, 0xe6, 0xe7, 0xf3 -> Unit
                else -> error("Unexpected flight model command")
            }
        }
        error("Missing flight model terminator")
    }
}
