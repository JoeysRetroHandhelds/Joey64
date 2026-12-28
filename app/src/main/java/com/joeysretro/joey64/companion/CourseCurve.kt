package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

/** Reconstruct a closed course from its cartridge control points, at the HUD's resolution. */
internal object CourseCurve {
    private data class Point(val x:Double,val y:Double,val z:Double) {
        operator fun plus(p:Point)=Point(x+p.x,y+p.y,z+p.z)
        operator fun minus(p:Point)=Point(x-p.x,y-p.y,z-p.z)
        operator fun times(s:Double)=Point(x*s,y*s,z*s)
        fun dot(p:Point)=x*p.x+y*p.y+z*p.z
        fun length()=sqrt(dot(this))
    }

    // Match the endpoint speeds of the game's variable-tension cubic.
    private fun tension(chord:Point,span:Point,left:Point,right:Point):Double {
        val w=span+chord
        val k=.75*chord.dot(w)
        val h=9*chord.dot(chord)
        fun root(v:Point):Double {
            val r=w.dot(w)/16-v.dot(v)
            require(abs(r)>.05)
            return ((k+sign(r)*sqrt(k*k-r*h))/(2*r)).also { require(it in 0.0..2.0) }
        }
        return (root(left)+root(right))/2
    }

    fun indices(data:ByteBuffer,start:Int):IntArray {
        require(start in 0..(data.limit()-32))
        val count=data.get(start+1).toInt()
        require(count in 3..64 && data.limit()-start>=32+20*count)
        val points=List(count) {
            // The control point before the start line is stored first.
            val offset=start+32+20*((it+1)%count)
            fun axis(k:Int)=data.getFloat(offset+k).toDouble().also { require(abs(it)<=65536) }
            Point(axis(0),axis(4),axis(8))
        }
        val cx=(points.minOf { it.x }+points.maxOf { it.x })/2
        val cz=(points.minOf { it.z }+points.maxOf { it.z })/2
        fun pixel(v:Double)=(64.5+v/250).toInt()/2
        val tile=IntArray(4096)
        val path=IntArray(4096)
        var used=0
        var finish=0
        var t=0.0
        var speed=0.0
        for (i in points.indices) {
            val a=points[(i+count-1)%count]
            val b=points[i]
            val c=points[(i+1)%count]
            val d=points[(i+2)%count]
            val s=tension(b-c,a-d,c-a,d-b)
            val left=(c-a)*s
            val right=(d-b)*s
            val q=(c-b)*3.0-left*2.0-right
            val r=(b-c)*2.0+left+right
            if (i>0) t*=speed/left.length()
            require(t in 0.0..1.0)
            if (i==count-1) finish=used
            while (t<1) {
                speed=(left+q*(2*t)+r*(3*t*t)).length()
                require(speed>0 && used<path.size)
                val pos=b+(left+(q+r*t)*t)*t
                val x=pixel(pos.x-cx)
                val z=pixel(pos.z-cz)
                if (x in 1..62 && z in 1..62) {
                    val at=z*64+x
                    path[used++]=at
                    tile[at-1]=1
                    tile[at+1]=1
                    tile[at-64]=1
                    tile[at+64]=1
                }
                t+=200/speed
            }
            t-=1
        }
        require(used>0)
        for (i in 0 until used) tile[path[i]]=if (i<finish) 2 else 3
        for (y in -1..1) for (x in -1..1) tile[path[0]+64*y+x]=1
        return tile
    }
}
