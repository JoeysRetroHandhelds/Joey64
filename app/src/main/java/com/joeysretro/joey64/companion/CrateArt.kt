package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object CrateArt {
    /** Six distance classes and a 629-leaf adaptive prefix tree. */
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(start >= 0 && length in 1..minOf(262144,rom.limit()-start))
        require(size in 1..262144)
        val out = ByteArray(size)
        val child = IntArray(1258) { it }
        val parent = IntArray(1258) { it/2 }
        val weight = IntArray(1258) { 1 }
        fun addPath(node: Int) {
            var n = node
            while (n > 1) {
                n = parent[n]
                weight[n] = weight[child[2*n]]+weight[child[2*n+1]]
            }
            if (weight[1]==2000) for (i in weight.indices) weight[i] = weight[i]/2
        }
        fun promote(leaf: Int) {
            weight[leaf]++
            if (parent[leaf]==1) return
            addPath(leaf)
            var node = leaf
            while (parent[node]!=1) {
                val p = parent[node]
                val grand = parent[p]
                val other = 2*grand + if (child[2*grand]==p) 1 else 0
                val uncle = child[other]
                if (weight[node] > weight[uncle]) {
                    child[other] = node
                    child[2*p + if (child[2*p]==node) 0 else 1] = uncle
                    parent[uncle] = p
                    parent[node] = grand
                    addPath(uncle)
                }
                node = p
            }
        }
        val offsets = intArrayOf(0,16,80,336,1360,5456)
        var pos = 0
        var at = 0
        fun bit(): Int {
            require(pos < length*8)
            val n = pos++
            return (rom.get(start+n/8).toInt() ushr (7-n%8)) and 1
        }
        while (true) {
            var node = 1
            while (node < 629) node = child[2*node+bit()]
            val symbol = node-629
            if (symbol==256) {
                require(at==size && (pos+7)/8==length)
                return ByteBuffer.wrap(out)
            }
            promote(node)
            if (symbol<256) {
                require(at<size)
                out[at++] = symbol.toByte()
            } else {
                val slot = (symbol-257)/62
                val count = (symbol-257)%62+3
                var distance = offsets[slot]+count
                repeat(4+2*slot) { distance += bit() shl it }
                require(distance<=at && count<=size-at)
                repeat(count) {
                    out[at] = out[at-distance]
                    at++
                }
            }
        }
    }

    /** Front view of the two menu meshes. Batches use local triangle indices. */
    fun model(source: ByteBuffer): Bitmap {
        val data = source.duplicate().order(ByteOrder.BIG_ENDIAN)
        val emblem = data.limit()==2464
        require(emblem || data.limit()==7912)
        val base = data.getInt(4)
        require(data.getInt(0)==32 && base==if (emblem) 1504 else 4692)
        val scale = if (emblem) 4 else 6
        val width = (if (emblem) 140 else 198)*scale
        val height = (if (emblem) 198 else 50)*scale
        val pixels = IntArray(width*height)
        val depth = FloatArray(pixels.size) { Float.NEGATIVE_INFINITY }
        data.position(32)
        fun index(): Int {
            require(data.position()<base)
            return data.short.toInt() and 65535
        }
        data class Point(val x:Int,val y:Int,val z:Int,val light:Int)
        while (true) {
            val count = index()
            if (count==65535) break
            require(count in 1..80)
            val points = Array(count) {
                val at = base+index()*10
                require(at <= data.limit()-10)
                val x = data.getShort(at).toInt()
                val z = data.getShort(at+2).toInt()
                val y = data.getShort(at+4).toInt()
                val light = data.get(at+6).toInt()-data.get(at+7)+data.get(at+8)
                Point((x+if(emblem) 69 else 104)*scale,((if(emblem) 80 else 33)-y)*scale,z,light)
            }
            repeat(index()) {
                val a = points[index()]
                val b = points[index()]
                val c = points[index()]
                val ux = b.x-a.x
                val uy = b.y-a.y
                val vx = c.x-a.x
                val vy = c.y-a.y
                val area = ux*vy-uy*vx
                if (area==0) return@repeat
                val left = maxOf(0,minOf(a.x,b.x,c.x))
                val right = minOf(width-1,maxOf(a.x,b.x,c.x))
                for (y in maxOf(0,minOf(a.y,b.y,c.y))..minOf(height-1,maxOf(a.y,b.y,c.y))) {
                    for (x in left..right) {
                        val u = ((x-a.x)*vy-(y-a.y)*vx)/area.toFloat()
                        val v = ((y-a.y)*ux-(x-a.x)*uy)/area.toFloat()
                        if (u<0 || v<0 || u+v>1.00001f) continue
                        val i = y*width+x
                        val t = 1-u-v
                        val z = t*a.z+u*b.z+v*c.z
                        if (z<=depth[i]) continue
                        depth[i] = z
                        val light = a.light*t+b.light*u+c.light*v
                        val tone = (195+light*.74f+z*2-y*35f/height).toInt().coerceIn(78,255)
                        pixels[i] = -0x1000000 or (tone shl 16) or ((tone*84/100) shl 8) or (tone*46/100)
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
    }
}
