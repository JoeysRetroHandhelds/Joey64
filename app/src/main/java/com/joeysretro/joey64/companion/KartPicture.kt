package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** TKMK00 still picture. One control stream and eight independently packed bit streams. */
internal object KartPicture {
    private class Bits(val src:ByteBuffer, val packed:Boolean) {
        var remaining=0
        var literal=true
        var current=0
        var mask=0
        fun bit():Int {
            if (mask==0) {
                if (packed && remaining==0) {
                    val tag=src.get().toInt() and 255
                    literal=tag>=128
                    remaining=if (literal) tag-127 else tag+3
                    if (!literal) current=src.get().toInt()
                }
                if (literal) current=src.get().toInt()
                if (packed) remaining--
                mask=128
            }
            val value=if ((current and mask)==0) 0 else 1
            mask=mask shr 1
            return value
        }
        fun read(n:Int):Int {
            var value=0
            repeat(n) { value=value*2+bit() }
            return value
        }
    }

    private fun channel(average:Int,code:Int):Int = when {
        code>2*average -> code
        code>2*(31-average) -> 31-code
        code%2==0 -> average-code/2
        else -> average+code/2+1
    }

    fun decode(rom:ByteBuffer,start:Int,length:Int):ByteBuffer {
        require(start>=0 && length in 45..(rom.limit()-start))
        val data=rom.duplicate().apply { position(start); limit(start+length) }.slice()
        require(data.getInt(0)==0x544b4d4b && data.getShort(4).toInt()==0x3030)
        val w=data.getShort(8).toInt()
        val h=data.getShort(10).toInt()
        require(w in 4..640 && h in 1..480)
        val flags=data.get(6).toInt()
        val offsets=IntArray(8) { data.getInt(12+4*it) }
        fun stream(pos:Int,packed:Boolean):Bits {
            require(pos in 44..length)
            val end=offsets.filter { it>pos }.minOrNull() ?: length
            return Bits(data.duplicate().apply { position(pos); limit(end) },packed)
        }
        val control=stream(44,false)
        val bits=Array(8) { stream(offsets[it],(flags and (1 shl it))!=0) }
        val children=IntArray(126)
        var node=32
        fun tree():Int {
            if (bits[0].bit()==0) return bits[0].read(5)
            require(node<63)
            val id=node++
            children[2*id]=tree()
            children[2*id+1]=tree()
            return id
        }
        val root=tree()
        fun delta():Int {
            var at=root
            while (at>=32) at=children[2*at+bits[0].bit()]
            return at
        }
        val recent=IntArray(64) { 65535 }
        val context=IntArray(w*h)
        val pixels=IntArray(w*h)
        var last=0
        for (i in pixels.indices) {
            if (pixels[i]!=0) {
                last=pixels[i]
                continue
            }
            if (bits[1+context[i]].bit()==0) {
                pixels[i]=last
                continue
            }
            val index=if (control.bit()==0) control.read(6) else -1
            if (index>=0) last=recent[index]
            else {
                val above=if (i<w) 0 else pixels[i-w]
                val left=if (i==0) 0 else pixels[i-1]
                fun avg(s:Int)=(((above shr s) and 31)+((left shr s) and 31))/2
                val base=avg(6)
                val green=channel(base,delta())
                val red=channel((avg(11)+green-base).coerceIn(0,31),delta())
                val blue=channel((avg(1)+green-base).coerceIn(0,31),delta())
                last=(red shl 11) or (green shl 6) or (blue shl 1) or 1
            }
            recent.copyInto(recent,1,0,if (index<0) 63 else index)
            recent[0]=last
            pixels[i]=last
            val x=i%w
            if (x<w-1) context[i+1]++
            if (x<w-2) context[i+2]++
            if (i+w<pixels.size) {
                if (x>0) context[i+w-1]++
                context[i+w]++
                if (x<w-1) context[i+w+1]++
            }
            if (i+2*w<pixels.size) context[i+2*w]++
            if (control.bit()==1) {
                var at=i
                while (true) {
                    val step=control.read(2)
                    if (step==0 && control.bit()==0) break
                    at+=w+if (step==0) 4*control.bit()-2 else step-2
                    require(at in pixels.indices)
                    pixels[at]=last or 1
                }
            }
        }
        val out=ByteBuffer.allocate(pixels.size*2)
        for (pixel in pixels) out.putShort(pixel.toShort())
        out.rewind()
        return out
    }
}
