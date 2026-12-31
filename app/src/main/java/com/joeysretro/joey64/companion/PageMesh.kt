package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import org.json.JSONArray
import kotlin.math.*

/** Top view of the highest floor at each point. Static triangle colours are
 * sampled from opaque cartridge materials. Actors and animated lists are skipped.
 * Parts the level places somewhere else come with their place; ground that still
 * has no colour (moving sand, invisible floors) takes that of the ground beside it. */
internal object PageMesh {
    private data class V(val x:Float,val h:Float,val y:Float)
    fun draw(data:ByteBuffer,spec:JSONArray,bank:ByteBuffer,parts:JSONArray?=null):Bitmap {
        val N=spec.optInt(4,640)
        val code=DrawCode.of(spec.opt(6))
        require(N in 160..640)
        val start=spec.getString(1).toInt(16)
        data.position(start)
        fun word()=data.short.toInt()
        require(word()==64)
        val count=word()
        require(count in 1..4096)
        val world=List(count) { V(word().toFloat(),word().toFloat(),word().toFloat()) }
        val cx=(world.maxOf { it.x }+world.minOf { it.x })/2
        val cy=(world.maxOf { it.y }+world.minOf { it.y })/2
        val scale=N*.985f/max(world.maxOf { it.x }-world.minOf { it.x },world.maxOf { it.y }-world.minOf { it.y })
        fun project(v:V)=V((v.x-cx)*scale+N/2,v.h,(v.y-cy)*scale+N/2)
        val vertices=world.map { project(it) }
        val depth=FloatArray(N*N) { -1e6f }
        val wet=BooleanArray(N*N)
        val pixels=IntArray(N*N)
        // The colour before its light, 0 while a floor has none, and that light.
        val base=IntArray(N*N)
        val lights=FloatArray(N*N)
        // How far the part that gave a colour is from the floor, for parts of parts.
        val gap=FloatArray(N*N) { 200f }
        fun shade(colour:Int,light:Float):Int {
            fun lit(v:Int)=min(255,(v*(.64f+.52f*light)).toInt())
            return Color.rgb(lit(Color.red(colour)),lit(Color.green(colour)),lit(Color.blue(colour)))
        }
        fun contains(a:JSONArray,n:Int)=(0 until a.length()).any { a.getInt(it)==n }
        val burning=spec.optString(5,"").takeIf { it.isNotEmpty() }?.toInt(16)
        fun face(a:V,b:V,c:V,water:Boolean,tint:Int,lava:Boolean=false,part:Boolean=false) {
            val dx=b.x-a.x
            val dy=b.y-a.y
            val ex=c.x-a.x
            val ey=c.y-a.y
            val den=dy*ex-dx*ey
            if (den<=0f) return
            val dh=b.h-a.h
            val eh=c.h-a.h
            val nx=(dh*ey-dy*eh)*scale
            val nz=(dx*eh-dh*ex)*scale
            val light=((.82f*den-.45f*nx-.34f*nz)/sqrt(nx*nx+nz*nz+den*den)).coerceIn(.05f,1f)
            val rgb=if (tint==0) 0 else shade(tint,light)
            val left=max(0,minOf(a.x,b.x,c.x).toInt())
            val right=min(N-1,maxOf(a.x,b.x,c.x).toInt())
            for(y in max(0,minOf(a.y,b.y,c.y).toInt())..min(N-1,maxOf(a.y,b.y,c.y).toInt())) {
                for(x in left..right) {
                    val u=((y-a.y)*ex-(x-a.x)*ey)/den
                    val v=(dy*(x-a.x)-dx*(y-a.y))/den
                    if(u<0 || v<0 || u+v>1.00001f) continue
                    val index=y*N+x
                    val h=a.h+dh*u+eh*v
                    if(part) {
                        val far=abs(h-depth[index])
                        if(wet[index] || far>=gap[index] || (base[index]!=0 && gap[index]==200f)) continue
                        gap[index]=far
                        base[index]=tint
                        pixels[index]=rgb
                        continue
                    }
                    if(tint==0) {
                        if(h<=depth[index]) continue
                        wet[index]=water
                        lights[index]=light
                    } else if(depth[index]<=-1e6f || h<depth[index]-4) continue
                    depth[index]=h
                    base[index]=if(lava && burning!=null) -1 else tint
                    pixels[index]=when {
                        wet[index] -> 0xff34a6ec.toInt()
                        lava && burning!=null -> PageBanks.rgba(bank.getShort(burning+2*((y%32)*32+x%32)).toInt())
                        else -> rgb
                    }
                }
            }
        }
        while(true) {
            val kind=word()
            if(kind==65) break
            val n=word()
            require(n in 1..4096)
            // Most games give a fourth number to a few kinds of floor only; -1 is a game that gives it to all.
            val extra=contains(spec.getJSONArray(2),kind) || contains(spec.getJSONArray(2),-1)
            val water=contains(spec.getJSONArray(3),kind)
            repeat(n) {
                val a=vertices[word()]
                val b=vertices[word()]
                val c=vertices[word()]
                // A fall trigger spans the void under platforms and rising wind has a face of its own: no floors.
                if (kind != 10 && kind != 56) face(a,b,c,water,0,kind==1)
                if(extra) word()
            }
        }
        var batch=emptyList<V>()
        var tint=0
        // The second generation also has lists after the floors.
        val floors=(start and -8)..data.position()
        val end=if(code.second) data.limit()-7 else start
        for(p in 0 until end step 8) {
            if(code.second && p in floors) continue
            val word=code.read(data.getInt(p),data.getInt(p+4))
            val cmd=(word ushr 32).toInt()
            val arg=word.toInt()
            val off=arg and 0xffffff
            when(cmd ushr 24) {
                253 -> {
                    tint=0
                    val src=when(arg ushr 24) { 7->data; 9->bank; else->continue }
                    if(cmd ushr 16!=0xfd10 || off+2048>src.limit()) continue
                    var red=0; var green=0; var blue=0; var alpha=0
                    repeat(1024) {
                        val pixel=PageBanks.rgba(src.getShort(off+2*it).toInt())
                        red+=Color.red(pixel); green+=Color.green(pixel); blue+=Color.blue(pixel)
                        alpha+=Color.alpha(pixel)
                    }
                    if(alpha>200*1024) tint=Color.rgb(red/1024,green/1024,blue/1024)
                }
                4 -> if(arg ushr 24==7) {
                    val n=code.count(cmd)
                    // The second generation also fills up a set it has begun.
                    val first=if(code.second) code.first(cmd) else 0
                    val kept=if(first in 1..batch.size) batch.take(first) else emptyList()
                    batch=if((code.first(cmd)==0 || kept.isNotEmpty()) && n in (if(kept.isEmpty()) 3 else 1)..code.slots && off+n*16<=(if(code.second) data.limit() else start)) kept+List(n) {
                        val k=off+16*it
                        project(V(data.getShort(k).toFloat(),data.getShort(k+2).toFloat(),data.getShort(k+4).toFloat()))
                    } else emptyList()
                }
                191,177 -> if(tint!=0) code.faces(cmd,arg)?.let { t ->
                    for(i in t.indices step 3) if(maxOf(t[i],t[i+1],t[i+2])<batch.size)
                        face(batch[t[i]],batch[t[i+1]],batch[t[i+2]],false,tint)
                }
                184 -> tint=0
            }
        }
        for (i in 0 until (parts?.length() ?: 0)) {
            val part=requireNotNull(parts).getJSONArray(i)
            val turn=Math.toRadians(part.getDouble(4))
            val co=cos(turn).toFloat()
            val si=sin(turn).toFloat()
            PartFaces(data,bank,code) { x,y,z ->
                project(V(x*co+z*si+part.getInt(1),y+part.getInt(2),z*co-x*si+part.getInt(3)))
            }.run(part.getString(0).toInt(16),0) { a,b,c,colour -> face(a,b,c,false,colour,part=true) }
        }
        spread(N,depth,wet,base) { index,colour ->
            base[index]=colour
            pixels[index]=shade(colour,lights[index])
        }
        return Bitmap.createBitmap(pixels,N,N,Bitmap.Config.ARGB_8888)
    }

    /** Give each dry floor without a colour the one of the nearest floor that has one. */
    private fun spread(N:Int,depth:FloatArray,wet:BooleanArray,base:IntArray,put:(Int,Int)->Unit) {
        val near=IntArray(N*N)
        val queue=IntArray(N*N)
        var end=0
        for (i in near.indices) if (base[i]!=0 && base[i]!=-1 && !wet[i]) {
            near[i]=base[i]
            queue[end++]=i
        }
        var next=0
        while (next<end) {
            val i=queue[next++]
            val x=i%N
            for (j in intArrayOf(if(x>0) i-1 else -1,if(x<N-1) i+1 else -1,i-N,i+N)) if (j in near.indices && near[j]==0) {
                near[j]=near[i]
                queue[end++]=j
            }
        }
        for (i in near.indices) if (depth[i]>-1e6f && base[i]==0 && !wet[i])
            put(i,if (near[i]!=0) near[i] else 0xff9a9a9a.toInt())
    }

    /** A display list's triangles with one colour each: the mean of its texture, or its light or vertex colour. */
    private class PartFaces(val data:ByteBuffer,val bank:ByteBuffer,val code:DrawCode,val place:(Float,Float,Float)->V) {
        private val vertices=arrayOfNulls<Pair<V,Int>>(code.slots)
        private var source:ByteBuffer?=null
        private var offset=0
        private var on=false
        private var lit=true
        private var light=Color.rgb(255,255,255)
        private var budget=8192
        private val means=HashMap<Pair<Boolean,Int>,Int>()

        private fun mean():Int {
            val src=source ?: return 0
            return means.getOrPut((src===data) to offset) {
                if (offset+2048>src.limit()) return@getOrPut 0
                var red=0; var green=0; var blue=0; var alpha=0
                repeat(1024) {
                    val pixel=PageBanks.rgba(src.getShort(offset+2*it).toInt())
                    red+=Color.red(pixel); green+=Color.green(pixel); blue+=Color.blue(pixel); alpha+=Color.alpha(pixel)
                }
                if (alpha>200*1024) Color.rgb(red/1024,green/1024,blue/1024) else 0
            }
        }

        fun run(start:Int,deep:Int,out:(V,V,V,Int)->Unit) {
            require(deep<8)
            var p=start
            while (true) {
                require(--budget>=0)
                val word=code.read(data.getInt(p),data.getInt(p+4))
                val cmd=(word ushr 32).toInt()
                val arg=word.toInt()
                val off=arg and 0xffffff
                p+=8
                when (cmd ushr 24) {
                    0xb8 -> return
                    6 -> if (!code.second || arg ushr 24==7) {
                        run(off,deep+1,out)
                        if (code.second && cmd and 0xff0000!=0) return
                    }
                    DrawCode.MODES -> {
                        if (cmd and 0x20000!=0) lit=false
                        if (arg and 0x20000!=0) lit=true
                    }
                    DrawCode.LIGHT -> light=(arg ushr 8) or (255 shl 24)
                    0xfd -> {
                        source=if (cmd ushr 16 and 255!=0x10) null else when (arg ushr 24) { 7 -> data; 9 -> bank; else -> null }
                        offset=off
                    }
                    0xbb -> on=cmd and 1!=0
                    0xb6 -> if (arg and 0x20000!=0) lit=false
                    0xb7 -> if (arg and 0x20000!=0) lit=true
                    3 -> if (cmd ushr 16 and 255==0x86 && arg ushr 24==7) light=(data.getInt(off) ushr 8) or (255 shl 24)
                    4 -> if (arg ushr 24==7) repeat(code.count(cmd)) {
                        val k=off+16*it
                        vertices[code.first(cmd)+it]=place(data.getShort(k).toFloat(),data.getShort(k+2).toFloat(),
                            data.getShort(k+4).toFloat()) to data.getInt(k+12)
                    }
                    0xbf,0xb1 -> for (corner in code.faces(cmd,arg)?.toList()?.chunked(3).orEmpty()) {
                        val t=corner.map { requireNotNull(vertices[it]) }
                        val colour=if (on) mean() else if (lit) light else {
                            fun part(shift:Int)=t.sumOf { it.second ushr shift and 255 }/3
                            Color.rgb(part(24),part(16),part(8))
                        }
                        if (colour!=0) out(t[0].first,t[1].first,t[2].first,colour)
                    }
                }
            }
        }
    }
}
