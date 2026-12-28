package com.joeysretro.joey64.companion

import org.json.JSONObject
import java.security.MessageDigest

/** All ranges are offsets into RDRAM. The digest covers the raw, word-swapped bytes in request order. */
internal class ResidentTitle(layout: JSONObject) {
    val scene = layout.getString("layout")
    val width = layout.getJSONArray("size").getInt(0)
    val height = layout.getJSONArray("size").getInt(1)
    private val flip = layout.optBoolean("flipEachY")
    private val format = layout.getString("format")
    private val unit = when (format) {
        "RGBA32" -> 4
        "RGBA16" -> 2
        "CI8" -> 1
        else -> error("title format")
    }
    private val digest = layout.getString("artSha256")
    private class Tile(val w:Int,val h:Int,val x:Int,val y:Int,val start:Int)
    private val tiles = mutableListOf<Tile>()
    private var bytes = 0
    val indicator = IntArray(PagePlan.STRIDE)
    val requests: IntArray

    init {
        require(width in 1..512 && height in 1..512)
        require(digest.matches(Regex("[a-f0-9]{64}")))
        val checks = layout.getJSONArray("indicators")
        require(checks.length() in 2..3)
        indicator[1] = 4
        indicator[4] = 5
        indicator[5] = -1
        for (i in 0 until checks.length()) {
            val pair = checks.getJSONArray(i)
            val addr = pair.getInt(0)
            require(addr in 0..0x7ffffc && addr % 4 == 0)
            val index = if (i == 0) 0 else 4 + 2*i
            indicator[index] = addr
            indicator[if (i == 0) 2 else index+1] = pair.getLong(1).also { require(it in 0L..0xffffffffL) }.toInt()
        }
        indicator[10] = checks.length()-2
        require(indicator[0] != indicator[6])
        val parts = layout.getJSONArray("tiles")
        val count = parts.length() + if (unit == 1) 1 else 0
        require(parts.length() > 0 && count <= 96)
        requests = IntArray(count * PagePlan.STRIDE)
        fun range(i:Int, at:Int, length:Int) {
            require(at in 0..0x800000-length && at%4 == 0 && length%4 == 0)
            val k = i*PagePlan.STRIDE
            requests[k] = at
            requests[k+2] = length
            requests[k+4] = 5
            bytes += length
            require(bytes <= 528*1024)
        }
        for (i in 0 until parts.length()) {
            val row = parts.getJSONArray(i)
            val t = Tile(row.getInt(1),row.getInt(2),row.getInt(3),row.getInt(4),bytes)
            require(t.w in 1..width && t.h in 1..height && t.x in 0..width-t.w && t.y in 0..height-t.h)
            tiles.add(t)
            range(i,row.getInt(0),t.w*t.h*unit)
        }
        if (unit == 1) range(parts.length(),layout.getInt("palette"),512)
        when (scene) {
            "scroll" -> require(width == 218 && height == 160 && unit == 2)
            "sky" -> require(width == 320 && height == 512 && unit == 4)
            "jungle" -> require(width == 384 && height == 256 && unit == 1)
            "gate" -> require(width == 416 && height == 260 && unit == 1)
            "islands" -> require(width == 320 && height == 192 && unit == 2)
            else -> error("unknown title layout")
        }
    }

    fun pixels(raw: ByteArray): IntArray {
        require(raw.size == bytes)
        require(MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) } == digest)
        fun byte(i:Int) = raw[i xor 3].toInt() and 255
        fun rgba16(i:Int):Int {
            val v = byte(i)*256 + byte(i+1)
            fun channel(shift:Int):Int {
                val c = (v shr shift) and 31
                return (c shl 3) or (if (unit == 2) 0 else c shr 2)
            }
            return (if (v and 1 == 1) -0x1000000 else 0) or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        val palette = if (unit == 1) IntArray(256) { rgba16(bytes-512+it*2) or -0x1000000 } else null
        val result = IntArray(width*height)
        for (tile in tiles) for (y in 0 until tile.h) {
            var offset = tile.start + (if (flip) tile.h-1-y else y)*tile.w*unit
            var pos = (y+tile.y)*width+tile.x
            repeat(tile.w) {
                result[pos++] = when (unit) {
                    4 -> (byte(offset+3) shl 24) or (byte(offset) shl 16) or (byte(offset+1) shl 8) or byte(offset+2)
                    2 -> rgba16(offset)
                    else -> palette!![byte(offset)]
                }
                offset += unit
            }
        }
        return result
    }
}
