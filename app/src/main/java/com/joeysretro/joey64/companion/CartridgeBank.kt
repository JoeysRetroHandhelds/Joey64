package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject

internal object CartridgeBank {
    /** Signed packet counts. Both literals and runs include the first byte. */
    fun packets(src:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(size in 1..1048576 && start>=0 && length in 6..(src.limit()-start))
        require(src.getInt(start)==(0x14000000 or size))
        val input=src.duplicate().apply { position(start+4); limit(start+length) }
        val out=ByteArray(size)
        var at=0
        while (input.hasRemaining()) {
            val code=input.get().toInt()
            val count=kotlin.math.abs(code)+1
            require(count<=size-at)
            if (code<0) out.fill(input.get(),at,at+count)
            else input.get(out,at,count)
            at+=count
        }
        require(at==size)
        return ByteBuffer.wrap(out)
    }

    private const val MAX_SIZE = 8 * 1024 * 1024

    /** Jaguar WAD back-references have a 12-bit distance and a four-bit length. */
    fun jaguar(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(size in 1..MAX_SIZE && length in 1..MAX_SIZE && start in 0..rom.limit()-length)
        val input=rom.duplicate().apply { position(start); limit(start+length) }
        val bytes=ByteArray(size)
        var at=0
        while (at<size) {
            val flags=input.get().toInt()
            for (i in 0..7) {
                if (flags and (1 shl i)==0) bytes[at++]=input.get()
                else {
                    val pair=((input.get().toInt() and 255) shl 8) or (input.get().toInt() and 255)
                    val distance=(pair ushr 4)+1
                    val n=(pair and 15)+1
                    // A length of one terminates a stream. Reject premature ends.
                    require(n in 2..size-at && distance<=at)
                    repeat(n) {
                        bytes[at]=bytes[at-distance]
                        at++
                    }
                }
                if (at==size) break
            }
        }
        return ByteBuffer.wrap(bytes)
    }

    /** Eight flags per group. The low nibble encodes length, or selects an extra byte. */
    fun nibbleLz(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..MAX_SIZE && length in 5..MAX_SIZE && start in 0..rom.limit()-length)
        val input = rom.duplicate().apply { position(start); limit(start+length) }
        require(input.int == 0x01000000 + size)
        fun next() = input.get().toInt() and 255
        val data = ByteArray(size)
        var written = 0
        while (written < size) {
            val flags = next()
            for (bit in 7 downTo 0) {
                if (written == size) break
                if ((flags and (1 shl bit)) == 0) {
                    data[written++] = input.get()
                    continue
                }
                val code = next()
                val distance = ((code and 240) shl 4) or next()
                val nibble = code and 15
                val count = if (nibble == 0) next() + 17 else nibble + 1
                require(distance in 1..written && count <= size-written)
                repeat(count) {
                    data[written] = data[written-distance]
                    written++
                }
            }
        }
        require(!input.hasRemaining())
        return ByteBuffer.wrap(data)
    }

    // In a postfix tree, leaves specify how many bits to take from the stream.
    private class Bits(private val source: ByteBuffer) {
        private var cursor = 0
        fun take(width: Int): Int {
            require(width in 0..24 && cursor + width <= source.limit() * 8)
            var n = 0
            repeat(width) {
                val bit = cursor++
                n = n * 2 + ((source.get(bit / 8).toInt() ushr (7 - bit % 8)) and 1)
            }
            return n
        }

        fun tree(): Node? {
            val stack = mutableListOf<Node>()
            repeat(128) {
                if (take(1) == 0) {
                    val width = take(8)
                    require(width <= 24)
                    stack.add(Node(width))
                } else {
                    if (stack.size < 2) return stack.firstOrNull()
                    val right = stack.removeAt(stack.lastIndex)
                    val left = stack.removeAt(stack.lastIndex)
                    stack.add(Node(0, left, right))
                }
            }
            error("VPK tree too large")
        }

        fun number(root: Node?): Int {
            var node = root ?: return 0
            while (node.left != null) node = requireNotNull(if (take(1) == 0) node.left else node.right)
            return take(node.width)
        }
    }

    private class Node(val width: Int, val left: Node? = null, val right: Node? = null)

    fun vpk(rom: ByteBuffer, offset: Int, length: Int, size: Int): ByteBuffer {
        require(length in 10..MAX_SIZE && size in 1..MAX_SIZE && offset in 0..rom.limit()-length)
        require(rom.getInt(offset) == 0x76706b30 && rom.getInt(offset+4) == size)
        val method = rom.get(offset+8).toInt()
        require(method in 0..1)
        val bits = Bits(rom.duplicate().apply { position(offset+9); limit(offset+length) }.slice())
        val distances = bits.tree()
        val lengths = bits.tree()
        val output = ByteArray(size)
        var next = 0
        while (next < size) {
            if (bits.take(1) == 0) {
                output[next++] = bits.take(8).toByte()
                continue
            }
            val code = bits.number(distances)
            // Method 1 addresses words, optionally preceded by a byte remainder.
            val distance = when {
                method == 0 -> code
                code < 3 -> (bits.number(distances) - 2) * 4 + code + 1
                else -> (code - 2) * 4
            }
            val count = bits.number(lengths)
            require(distance in 1..next && count in 1..size-next)
            repeat(count) {
                output[next] = output[next-distance]
                next++
            }
        }
        return ByteBuffer.wrap(output)
    }

    /** Texture offsets relative to the decoded bank. Raw banks can share ROM
     * storage, so an odd-row swap must never change the next bank's input. */
    fun swizzle(source: ByteBuffer, bank: JSONObject): ByteBuffer {
        val rows = bank.optJSONArray("swizzle") ?: return source
        val length = if (bank.getString("codec") == "raw")
            bank.optInt("length", minOf(source.limit(), MAX_SIZE)) else source.limit()
        require(length in 1..minOf(MAX_SIZE, source.limit()))
        val bytes = ByteArray(length)
        source.duplicate().apply { position(0) }.get(bytes)
        for (i in 0 until rows.length()) {
            val row = rows.getJSONArray(i)
            val base = row.getInt(0)
            val stride = row.getInt(1)
            val height = row.getInt(2)
            val unit = row.getInt(3)
            require(unit == 4 || unit == 8)
            require(base in bytes.indices && stride > 0 && stride % (2*unit) == 0)
            require(height in 1..(length-base)/stride)
            for (y in 1 until height step 2) {
                for (x in 0 until stride step 2*unit) {
                    val start = base + y*stride + x
                    for (j in start until start+unit) {
                        val tmp = bytes[j]
                        bytes[j] = bytes[j+unit]
                        bytes[j+unit] = tmp
                    }
                }
            }
        }
        return ByteBuffer.wrap(bytes)
    }
}
