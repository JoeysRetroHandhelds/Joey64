package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** Expand one bounded BOLT resource. Prefix bytes extend length and distance separately. */
internal object BoltBank {
    fun decode(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteArray {
        require(size in 1..4194304 && start>=0 && length in 1..rom.limit()-start)
        val src=rom.duplicate().apply { position(start); limit(start+length) }
        val result=ByteArray(size)
        var at=0
        var run=0
        var distance=0
        var prefixes=0
        while (at<size) {
            val op=src.get().toInt() and 255
            when {
                op<128 -> {
                    val back=distance*16+(op and 15)+1
                    val count=run*8+(op ushr 4)+prefixes+2
                    require(back in 1..at && count<=size-at)
                    repeat(count) {
                        result[at]=result[at-back]
                        at++
                    }
                    distance=0
                }
                op<144 -> {
                    val count=run*16+(op and 15)+1
                    require(count<=size-at)
                    src.get(result,at,count)
                    at+=count
                }
                else -> {
                    when {
                        op<160 -> {
                            run=op and 3
                            distance=(op ushr 2) and 3
                        }
                        op<192 -> run=run*32+(op and 31)
                        else -> distance=distance*64+(op and 63)
                    }
                    require(run<=size && distance<=size && ++prefixes<=12)
                    continue
                }
            }
            run=0
            prefixes=0
        }
        require(!src.hasRemaining())
        return result
    }
}
