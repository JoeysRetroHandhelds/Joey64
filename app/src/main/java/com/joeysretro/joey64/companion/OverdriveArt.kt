package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** Top Gear Overdrive stores separate Huffman trees for lengths and backward distances. */
internal object OverdriveArt {
    fun decode(rom: ByteBuffer,start: Int,length: Int,size: Int): ByteBuffer {
        require(size in 1..562336 && length in 6..524288 && start in 0..rom.limit()-length)
        var cursor = 0
        fun bits(n: Int): Int {
            require(cursor+n<=length*8)
            var value = 0
            repeat(n) {
                val byte = rom.get(start+(cursor ushr 3)).toInt()
                value = value*2 + ((byte ushr (7-(cursor and 7))) and 1)
                cursor++
            }
            return value
        }
        require(bits(22)==size)
        fun tree(leaves: Int,width: Int): () -> Int {
            val count = bits(width)
            require(count<=leaves)
            val weight = IntArray(leaves*2)
            val heap = IntArray(leaves)
            val edge = IntArray(leaves*2)
            var nodes = 0
            repeat(count) {
                weight[it] = bits(9)
                if (weight[it]>0) heap[nodes++] = it
            }
            var pad = 0
            while (nodes<2) {
                if (weight[pad]==0) {
                    weight[pad] = 1
                    heap[nodes++] = pad
                }
                pad++
            }
            // Ties keep the parent in place and prefer the left child.
            fun sift(startIndex: Int) {
                var i = startIndex
                val item = heap[i]
                while (2*i+1<nodes) {
                    var child = 2*i+1
                    if (child+1<nodes && weight[heap[child+1]]<weight[heap[child]]) child++
                    if (weight[heap[child]]>=weight[item]) break
                    heap[i] = heap[child]
                    i = child
                }
                heap[i] = item
            }
            for (i in nodes/2 downTo 0) sift(i)
            var merged = 0
            while (nodes>1) {
                val first = heap[0]
                heap[0] = heap[--nodes]
                sift(0)
                val second = heap[0]
                edge[merged*2] = first
                edge[merged*2+1] = second
                val parent = leaves+merged++
                weight[parent] = (weight[first]+weight[second]) and 65535
                heap[0] = parent
                sift(0)
            }
            return {
                var node = heap[0]
                while (node>=leaves) node = edge[2*(node-leaves)+bits(1)]
                node
            }
        }
        val run = tree(514,10)
        val back = tree(2050,12)
        val output = ByteArray(size)
        var at = 0
        while (at<size) {
            val n = run()
            if (n==0) {
                output[at++] = bits(8).toByte()
                continue
            }
            val distance = back()+1
            require(n<=size-at)
            if (distance==2048) {
                at += n
            } else {
                require(distance<=at)
                repeat(n) {
                    output[at] = output[at-distance]
                    at++
                }
            }
        }
        require((cursor+7)/8==length)
        return ByteBuffer.wrap(output)
    }
}
