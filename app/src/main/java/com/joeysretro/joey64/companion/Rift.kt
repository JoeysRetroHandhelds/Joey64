package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object Rift {
    // DR_TITLE.TEX uses LZHUF. Its adaptive tree never reaches the rescale threshold.
    private fun titleData(rom:ByteBuffer,start:Int,length:Int):ByteBuffer {
        var bit=0
        fun bits(count:Int):Int {
            var v=0
            repeat(count) {
                require(bit<length*8)
                val b=rom.get(start+bit/8).toInt()
                v=v*2+(b shr (7-bit%8) and 1)
                bit++
            }
            return v
        }
        val leaves=314
        val nodes=2*leaves-1
        val root=nodes-1
        val freq=IntArray(nodes+1) { 1 }
        freq[nodes]=65535
        val child=IntArray(nodes)
        val parent=IntArray(nodes+leaves)
        fun link(i:Int,v:Int) {
            child[i]=v
            parent[v]=i
            if(v<nodes) parent[v+1]=i
        }
        for(i in 0 until leaves) link(i,nodes+i)
        for(i in leaves..root) {
            val l=(i-leaves)*2
            link(i,l)
            freq[i]=freq[l]+freq[l+1]
        }
        fun symbol():Int {
            var c=child[root]
            while(c<nodes) c=child[c+bits(1)]
            val result=c-nodes
            require(freq[root]<32768)
            c=parent[c]
            do {
                freq[c]++
                var j=c
                while(freq[c]>freq[j+1]) j++
                if(j!=c) {
                    val f=freq[c]
                    freq[c]=freq[j]
                    freq[j]=f
                    val v=child[c]
                    link(c,child[j])
                    link(j,v)
                }
                c=parent[j]
            } while(c!=0)
            return result
        }
        val groups=intArrayOf(1,3,8,12,24,16)
        val out=ByteArray(0x12e10)
        var pos=0
        while(pos<out.size) {
            val s=symbol()
            if(s<256) out[pos++]=s.toByte() else {
                var v=bits(3)
                var offset=0
                for(group in groups) {
                    if(v<group) break
                    offset+=group
                    v=(v-group)*2+bits(1)
                }
                val distance=(offset+v)*64+bits(6)+1
                require(pos+s-253<=out.size)
                repeat(s-253) {
                    out[pos]=if(pos<distance) 32 else out[pos-distance]
                    pos++
                }
            }
        }
        return ByteBuffer.wrap(out)
    }

    fun art(rom:ByteBuffer,title:Boolean,japanese:Boolean=false):Map<String,Bitmap> {
        fun tile(b:ByteBuffer,start:Int,stride:Int,pal:Int,x:Int,y:Int,w:Int,h:Int):Bitmap {
            val colors=IntArray(w*h) { i ->
                val idx=b.get(start+(y+i/w)*stride+x+i%w).toInt() and 255
                val v=b.getShort(pal+2*idx).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                // Fade the cropped title into its own rays above, below and beside the horns.
                val alpha=if(w!=320) 255 else {
                    val u=i%w
                    val row=i/w
                    minOf(255,(minOf(u,w-1-u)+1)*8,(row+1)*16,(h-row)*5)
                }
                if(v and 1==0) 0 else (alpha shl 24) or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
            return Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888)
        }
        val (start,length)=if(japanese) 0x5aca4 to 0x9bb8 else {
            // Page selection already checked the whole cartridge. The European
            // DR_TITLE.TEX starts earlier and its shorter stream also moves the HUD.
            val entry=if(rom.getInt(0x579e4)==0x44525f54) 0x579e4 else 0x57e64
            require(rom.getInt(entry)==0x44525f54 && rom.getInt(entry+4)==0x49544c45)
            val length=rom.getInt(entry+28)
            require(length in 1..0x10000 && rom.getInt(entry+32)==0x12e10)
            (entry+0xad4) to length
        }
        val d=titleData(rom,start,length)
        require(d.getInt(0)==320 && d.getInt(4)==240)
        val result=mutableMapOf("logo" to tile(d,16,320,76816,0,0,320,189),
            "rays" to tile(d,16,320,76816,0,110,113,78))
        if(title) return result
        val hudStart=if(japanese) 0x1a9c80 else start+length+(0x1b2a10-0x58938-0x9834)
        fun hud(x:Int,y:Int,w:Int,h:Int)=tile(rom,hudStart,128,hudStart+0x8000,x,y,w,h)
        result["frame"]=hud(0,64,86,15)
        result["left"]=hud(0,121,80,9)
        result["right"]=hud(0,105,80,9)
        val columns=intArrayOf(104,16,26,40,56,72,88,72,88,104)
        for(i in 0..9) {
            val w=if(i==1) 8 else 11
            val y=if(i<=6) 32 else 0
            val pixels=IntArray(16*32)
            for(row in 0 until 32) for(x in 0 until w) {
                val idx=rom.get(hudStart+(y+row)*128+columns[i]+x).toInt() and 255
                if(idx==0) continue
                val v=rom.getShort(hudStart+0x8000+2*idx).toInt()
                fun ch(s:Int)=(v shr s and 31)*255/31
                pixels[row*16+(16-w)/2+x]=-0x1000000 or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
            }
            result[i.toString()]=Bitmap.createBitmap(pixels,16,32,Bitmap.Config.ARGB_8888)
        }
        return result
    }

    private fun backdrop(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        c.drawBitmap(art.getValue("rays"),null,RectF(-340f,-122f,1580f,1203f),p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        c.drawBitmap(mark,null,RectF(0f,174f,1240f,906f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        backdrop(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(0f,0f,1240f,732f),p)
        fun bar(key:String,x:Float) {
            c.drawBitmap(art.getValue("frame"),null,RectF(x,847f,x+430f,922f),p)
            val hp=values.getValue(key)
            if(hp==0) return
            val from=if(key=="left") 80-hp else 0
            val l=x+15+from*5
            c.drawBitmap(art.getValue(key),Rect(from,0,from+hp,9),RectF(l,862f,l+hp*5,907f),p)
        }
        bar("left",42f)
        bar("right",768f)
        val row=PageStrip(c,p)
        fun digit(key:String,x:Float) {
            row.tile(art.getValue(values.getValue(key).toString()),x,755f,132f,264f)
        }
        digit("tens",488f)
        digit("ones",620f)
        row.draw(620f)
    }
}
