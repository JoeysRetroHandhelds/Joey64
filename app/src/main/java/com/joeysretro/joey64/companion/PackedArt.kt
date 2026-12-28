package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.zip.Inflater

/** MSB-first image streams. Decode one base level, never the smaller mipmaps. */
internal class PackedArt(private val rom:ByteBuffer) {
    private var bit=0
    private var end=0
    private fun read(n:Int):Int {
        require(n in 0..16 && bit+n<=end)
        var v=0
        repeat(n) {
            v=v*2+((rom.get(bit/8).toInt() ushr (7-bit%8)) and 1)
            bit++
        }
        return v
    }
    private fun runs(size:Int):IntArray {
        val distanceBits=read(3)
        val lengthBits=read(3)
        val literal=read(4)
        require(literal in 1..8)
        val minimum=1+(distanceBits+lengthBits+literal)/(literal+1)
        val values=IntArray(size)
        var index=0
        while(index<size) {
            if (read(1)!=0) {
                val back=1+read(distanceBits)
                val span=minimum+read(lengthBits)
                require(index>=back && index+span<size)
                repeat(span) {
                    values[index]=values[index-back]
                    index++
                }
            }
            values[index++]=read(literal)
        }
        return values
    }
    // Equal frequencies are resolved by slot order. A new branch occupies
    // a leaf slot if possible, otherwise the lowest free slot.
    private class Node(val weight:Int,val color:Int,val zero:Node?=null,val one:Node?=null)
    private fun indexed(size:Int,palette:IntArray):IntArray {
        val pool=arrayOfNulls<Node>(palette.size)
        val occupied=BooleanArray(pool.size)
        for(i in pool.indices) pool[i]=Node(read(8),i)
        repeat(pool.size-1) {
            val pair=intArrayOf(-1,-1)
            val weights=intArrayOf(Int.MAX_VALUE,Int.MAX_VALUE)
            for(i in pool.indices) {
                val weight=pool[i]?.weight ?: continue
                val side=if(weights[0]>weights[1]) 0 else 1
                if(weight<weights[side]) {
                    pair[side]=i
                    weights[side]=weight
                }
            }
            val first=if (occupied[pair[0]] && !occupied[pair[1]]) 1 else 0
            val a=pair[first]
            val b=pair[1-first]
            val target=if(!occupied[a]) a else pool.indices.first { !occupied[it] && pool[it]==null }
            val parent=Node(maxOf(1,weights.sum()),-1,pool[a],pool[b])
            pool[a]=null
            pool[b]=null
            pool[target]=parent
            occupied[target]=true
        }
        val root=pool.filterNotNull().single()
        return IntArray(size) {
            var node=root
            while(node.color<0) node=if(read(1)==0) node.zero!! else node.one!!
            node.color
        }
    }
    fun image(bank:JSONObject):Bitmap {
        val start=bank.getString("offset").toInt(16)
        val length=bank.getInt("length")
        require(length in 4..65536 && start in 0..rom.limit()-length)
        bit=8*(start+1)
        end=8*(start+length)
        val fmt=read(4)
        val w=read(8)
        val h=read(8)
        val encoding=read(4)
        val n=w*h
        require(n in 1..16384)
        val pixels=if(fmt==0 && encoding==4) {
            val v=runs(n*4)
            IntArray(n) { Color.argb(v[it+3*n],v[it],v[it+n],v[it+2*n]) }
        } else {
            require(fmt==5 || fmt==8)
            val count=read(11)
            require(count in 2..256)
            val palette=IntArray(count) { read(if(fmt==5) 8 else 4) }
            val ids=when(encoding) {
                6 -> indexed(n,palette)
                7 -> runs(n)
                else -> error("palette stream")
            }
            IntArray(n) {
                val v=palette[ids[it]]
                val l=17*(if(fmt==5) v ushr 4 else v)
                Color.argb(if(fmt==5) 17*(v and 15) else 255,l,l,l)
            }
        }
        if(bank.optBoolean("mask")) {
            for (i in pixels.indices) {
                val alpha=minOf(255,(255-Color.red(pixels[i]))*2)
                pixels[i]=Color.argb(alpha,255,255,255)
            }
        }
        if(bank.optBoolean("flip")) for (a in 0 until n/2) {
            val b=(h-1-a/w)*w+a%w
            val t=pixels[a]
            pixels[a]=pixels[b]
            pixels[b]=t
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }
    private fun unpack(offset:Int,length:Int,size:Int):ByteBuffer {
        require(length in 3..65536 && size in 1..65536 && offset in 0..rom.limit()-length)
        require(rom.getShort(offset).toInt()==0x1172)
        val zip=Inflater(true)
        try {
            val dst=ByteArray(size+1)
            zip.setInput(rom.array(),offset+2,length-2)
            var written=0
            while(!zip.finished()) {
                val amount=zip.inflate(dst,written,dst.size-written)
                require(amount>0 && written+amount<=size)
                written+=amount
            }
            require(written==size)
            return ByteBuffer.wrap(dst,0,size)
        } finally { zip.end() }
    }
    fun strings(spec:JSONObject) {
        val banks=spec.optJSONArray("stringBanks") ?: return
        val words=JSONObject()
        for(i in 0 until banks.length()) {
            val row=banks.getJSONArray(i)
            val data=unpack(row.getString(0).toInt(16),row.getInt(1),row.getInt(2))
            val ids=row.getJSONObject(3)
            for(key in ids.keys()) {
                val at=data.getInt(4*ids.getInt(key))
                val stop=(at until minOf(data.limit(),at+96)).first { data.get(it).toInt()==0 }
                val word=String(data.array(),at,stop-at,Charsets.US_ASCII).trim().uppercase().replace(Regex("[ \n]+")," ")
                require(word.isNotEmpty() && word.all { it in 'A'..'Z' || it in '0'..'9' || it in " ():'/?" })
                words.put(key,word)
            }
        }
        spec.put("strings",words)
    }
    // Orthographic side elevation or front view of a cartridge display list.
    fun silhouette(bank:JSONObject):Bitmap {
        val data=unpack(bank.getString("offset").toInt(16),bank.getInt("length"),bank.getInt("size"))
        val front=bank.optBoolean("front")
        val scale=bank.optDouble("scale",1.0).toFloat()
        require(scale.isFinite() && scale>0)
        val width=bank.getInt("width")
        val height=bank.getInt("height")
        require(width in 1..2048 && height in 1..2048)
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val path=Path()
        val list=bank.getJSONArray("lists")
        for(l in 0 until list.length()) {
            var start=-1
            var count=0
            var pos=list.getInt(l)
            while(pos<=data.limit()-8) {
                val cmd=data.getInt(pos)
                val arg=data.getInt(pos+4)
                pos+=8
                when(cmd ushr 24) {
                    0xb8 -> break
                    4 -> {
                        start=arg and 0xffffff
                        count=(cmd and 65535)/16
                        require(count in 1..16 && start+count*16<=data.limit())
                    }
                    0xb1,0xbf -> {
                        val single=cmd ushr 24==0xbf
                        if (single && !front) continue
                        for(t in 0 until (if (single) 1 else 4)) {
                            val a=if (single) ((arg ushr 16) and 255)/10 else (arg ushr (8*t)) and 15
                            val b=if (single) ((arg ushr 8) and 255)/10 else (arg ushr (8*t+4)) and 15
                            val c=if (single) (arg and 255)/10 else (cmd ushr (4*t)) and 15
                            if(a==b || a==c || b==c) continue
                            path.reset()
                            for(i in intArrayOf(a,b,c)) {
                                require(i<count)
                                val v=start+16*i
                                val x=bank.getInt("originX")+data.getShort(v)*scale
                                val y=bank.getInt("originY")-data.getShort(v+if(front) 2 else 4)*scale
                                if(i==a) path.moveTo(x,y) else path.lineTo(x,y)
                            }
                            path.close()
                            val first=start+16*a+12
                            paint.color=if (!front) {
                                val tone=24+(data.get(first).toInt() and 255)/3
                                Color.rgb(tone,tone+3,tone+6)
                            } else if ((data.getInt(first) ushr 8)==0xff0000) {
                                Color.rgb(245,0,0)
                            } else {
                                val sum=data.get(first)+data.get(start+16*b+12)+data.get(start+16*c+12)
                                val tone=(220+Math.floorDiv(sum,3)).coerceIn(110,255)
                                Color.rgb(tone,tone*85/100,12)
                            }
                            paint.style=Paint.Style.FILL_AND_STROKE
                            canvas.drawPath(path,paint)
                        }
                    }
                }
            }
        }
        return bitmap
    }
}

