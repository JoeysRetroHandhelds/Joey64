package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Color
import java.nio.ByteBuffer
import org.json.JSONArray
import org.json.JSONObject

internal object PageBanks {
    // A replacement refers to the previous definitions, even for a repeated key.
    internal fun soldierPairs(src:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(size in 1..1048576 && length in 8..1048576 && start in 0..src.limit()-length)
        require(src.getInt(start)==size)
        val end=start+length
        var pos=start+4
        fun byte():Int {
            require(pos<end)
            return src.get(pos++).toInt() and 255
        }
        val out=ByteArray(size)
        val table=IntArray(256)
        val left=IntArray(511)
        val right=IntArray(511)
        val lengths=IntArray(511) { 1 }
        val stack=IntArray(256)
        var written=0
        while(written<size) {
            repeat(256) { table[it]=it }
            repeat(byte()) { i ->
                val node=i+256
                val key=byte()
                left[node]=table[byte()]
                right[node]=table[byte()]
                lengths[node]=lengths[left[node]]+lengths[right[node]]
                require(lengths[node]<=size)
                table[key]=node
            }
            val count=byte()*256+byte()
            require(count in 1..end-pos)
            repeat(count) {
                var depth=1
                stack[0]=table[byte()]
                require(lengths[stack[0]]<=size-written)
                while(depth>0) {
                    val node=stack[--depth]
                    if(node<256) out[written++]=node.toByte()
                    else {
                        stack[depth++]=right[node]
                        stack[depth++]=left[node]
                    }
                }
            }
        }
        require(pos==end)
        return ByteBuffer.wrap(out)
    }

    // Ordered masks select a terrain class. Its color ramp samples the low elevation bits.
    private fun terrain(src:ByteBuffer, start:Int, w:Int, h:Int, spec:JSONArray):Bitmap {
        require(w in 1..256 && h in 1..256 && spec.length() in 1..16)
        val masks=IntArray(spec.length())
        val colors=Array(spec.length()) { i ->
            val band=spec.getJSONArray(i)
            masks[i]=band.getInt(0)
            require(masks[i] in 0..65535 && band.length() in 2..257)
            IntArray(band.length()-1) { Color.parseColor(band.getString(it+1)) }
        }
        require(masks.last()==0)
        val pixels=IntArray(w*h) { i ->
            val cell=src.getShort(start+2*i).toInt() and 65535
            val ramp=colors[masks.indexOfFirst { (cell and it)==it }]
            ramp[(cell and 63)*ramp.size/64]
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    internal fun mio(src:ByteBuffer, pos:Int):ByteBuffer {
        if (src.getInt(pos)==0x524e4301) return rnc1(src,pos,18+src.getInt(pos+8),src.getInt(pos+4))
        require(src.getInt(pos)==0x4d494f30)
        val len=src.getInt(pos+4)
        require(len in 1..8388608)
        val out=ByteArray(len)
        var links=pos+src.getInt(pos+8)
        var raw=pos+src.getInt(pos+12)
        var flags=0
        var bit=0
        var mask=pos+16
        var p=0
        while (p<len) {
            if (bit==0) { flags=src.get(mask++).toInt(); bit=128 }
            if ((flags and bit)!=0) out[p++]=src.get(raw++)
            else {
                val link=src.getShort(links).toInt() and 65535
                links+=2
                val back=(link and 4095)+1
                val n=(link ushr 12)+3
                require(back<=p && p+n<=len)
                repeat(n) { out[p]=out[p-back]; p++ }
            }
            bit=bit ushr 1
        }
        return ByteBuffer.wrap(out)
    }

    /** A bank of its own, still packed, so the cartridge it came from can go. */
    internal fun packed(src:ByteBuffer,pos:Int):ByteBuffer {
        require(src.getInt(pos)==0x4d494f30)
        val len=src.getInt(pos+4)
        require(len in 1..8388608)
        val links=src.getInt(pos+8)
        val raw=src.getInt(pos+12)
        require(links>=16 && raw>=16)
        var literals=0
        var pairs=0
        var p=0
        var k=0
        while (p<len) {
            if ((src.get(pos+16+k/8).toInt() and (128 ushr (k%8)))!=0) { p++; literals++ }
            else p+=((src.get(pos+links+2*pairs++).toInt() and 255) ushr 4)+3
            k++
        }
        val end=maxOf(16+(k+7)/8,links+2*pairs,raw+literals)
        val bytes=ByteArray(end)
        src.duplicate().apply { position(pos) }.get(bytes)
        return ByteBuffer.wrap(bytes)
    }

    private fun yaz(src:ByteBuffer,pos:Int):ByteBuffer {
        require(src.getInt(pos)==0x59617a30)
        val n=src.getInt(pos+4)
        require(n in 1..8388608)
        val bytes=ByteArray(n)
        var cursor=pos+16
        var dst=0
        while(dst<n) {
            val flags=src.get(cursor++).toInt()
            for(bit in 7 downTo 0) {
                if(dst>=n) break
                if(flags and (1 shl bit)!=0) bytes[dst++]=src.get(cursor++)
                else {
                    val pair=src.getShort(cursor).toInt() and 65535
                    cursor+=2
                    val back=1+(pair and 4095)
                    val count=if(pair<4096) (src.get(cursor++).toInt() and 255)+18 else (pair ushr 12)+2
                    require(back<=dst && count<=n-dst)
                    repeat(count) { bytes[dst]=bytes[dst-back]; dst++ }
                }
            }
        }
        return ByteBuffer.wrap(bytes)
    }

    private fun yay(rom:ByteBuffer,base:Int):ByteBuffer {
        require(rom.getInt(base)==0x59617930)
        val n=rom.getInt(base+4)
        require(n in 1..8388608)
        val dst=ByteArray(n)
        val first=base+rom.getInt(base+8)
        val second=base+rom.getInt(base+12)
        require(first in base+16..second && second<rom.limit())
        var cursor=base+16
        var link=first
        var raw=second
        var pos=0
        while(pos<n) {
            require(cursor<first)
            val flags=rom.get(cursor++).toInt()
            for(bit in 7 downTo 0) {
                if(pos==n) break
                if(flags and (1 shl bit)!=0) dst[pos++]=rom.get(raw++)
                else {
                    require(link+2<=second)
                    val token=rom.getShort(link).toInt() and 65535
                    link+=2
                    val back=(token and 4095)+1
                    var count=(token ushr 12)+2
                    if(count==2) count=18+(rom.get(raw++).toInt() and 255)
                    require(back<=pos && pos+count<=n)
                    repeat(count) { dst[pos]=dst[pos-back]; pos++ }
                }
            }
        }
        return ByteBuffer.wrap(dst)
    }

    fun rgba(v:Int):Int {
        fun channel(shift:Int)=((v ushr shift) and 31)*255/31
        return Color.argb((v and 1)*255,channel(11),channel(6),channel(1))
    }

    internal fun indexed32(src:ByteBuffer, start:Int, count:Int, palette:Int):IntArray {
        require(count in 1..1048576 && start in 0..src.limit()-count && palette in 0..src.limit()-1024)
        return IntArray(count) { i ->
            val index=src.get(start+i).toInt() and 255
            Integer.rotateRight(src.getInt(palette+4*index),8)
        }
    }

    private fun tile(src:ByteBuffer,start:Int,w:Int,h:Int,fmt:Int,palette:Int?=null):Bitmap {
        require(w in 1..1024 && h in 1..1024)
        if (fmt == -1024) require(w%4==0 && start in 0..src.limit()-2*w*h)
        if (fmt == -555) {
            require(start in 0..src.limit()-2*w*h)
            val little=src.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val pixels=IntArray(w*h) { i ->
                val rgb=little.getShort(start+2*i).toInt() and 32767
                if (rgb==0) 0 else rgba((rgb shl 1) or 1)
            }
            return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        if (fmt == -832) {
            val colors=indexed32(src,start,w*h,requireNotNull(palette))
            return Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888)
        }
        if(fmt==-16) {
            // Packed CI4 glyphs. A repeated colour introduces a total run length.
            require(w<=16 && h<=16 && palette!=null)
            var cursor=0
            fun next():Int {
                // A two-pixel run can take three nibbles, even in a 16px tile.
                require(cursor<384)
                val i=cursor++
                return (src.get(start+i/2).toInt() ushr (if(i%2==0) 4 else 0)) and 15
            }
            val pixels=IntArray(w*h)
            var previous=-1
            var at=0
            while(at<pixels.size) {
                val value=next()
                val repeated=value==previous
                val count=if(repeated) (next().let { if(it==0) 16 else it })-1 else 1
                require(at+count<=pixels.size)
                pixels.fill(rgba(src.getShort(palette+2*value).toInt()),at,at+count)
                at+=count
                previous=if(repeated) -1 else value
            }
            return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        }
        val px=IntArray(w*h) { n ->
            when(fmt) {
                -84 -> {
                    // The game uses only RGB from this 256-entry palette.
                    val index=src.get(start+n).toInt() and 255
                    rgba(src.getShort(requireNotNull(palette)+2*index).toInt() or 1)
                }
                -5 -> {
                    // Robotron stores one five-bit glyph sample per byte.
                    val a=src.get(start+n).toInt() and 255
                    require(a<=31)
                    Color.argb(a*255/31,255,255,255)
                }
                -65 -> {
                    // White ink of an IA8 picture that keeps marks where nothing of it shows.
                    val pair=src.get(start+n).toInt() and 255
                    Color.argb((pair ushr 4)*(pair and 15)*17/15,255,255,255)
                }
                -64 -> {
                    // I8 tiles can store paired 32-bit words reversed on odd rows.
                    require(w%8==0)
                    val i=if ((n/w)%2==0) n else n xor 4
                    Color.argb(src.get(start+i).toInt() and 255,255,255,255)
                }
                -2 -> {
                    require(w%4==0 && palette!=null)
                    val p=n/w*w+(w-1-n%w)
                    val index=(src.get(start+p/4).toInt() ushr (2*(p%4))) and 3
                    rgba(src.getShort(palette+2*index).toInt())
                }
                -116 -> {
                    val level=src.get(start+2*n).toInt() and 255
                    Color.argb(src.get(start+2*n+1).toInt() and 255,level,level,level)
                }
                -4,-8 -> {
                    val packed=fmt==-4
                    val v=src.get(start+if(packed) n/2 else n).toInt() and 255
                    val index=if (!packed) v else if(n%2==0) v ushr 4 else v and 15
                    val lum=if(packed) (index ushr 1)*255/7 else (index ushr 4)*17
                    val alpha=if(packed) (index and 1)*255 else (index and 15)*17
                    Color.argb(alpha,lum,lum,lum)
                }
                1,4,32,64,-41 -> {
                    val packed=fmt==1 || fmt==32 || fmt == -41
                    val byte=src.get(start+if(packed) n/2 else n).toInt() and 255
                    val index=if (!packed) byte else if (n%2==0) byte ushr 4 else byte and 15
                    if (fmt == -41) { // CI4 with an IA16 lookup table
                        val entry=src.getShort(requireNotNull(palette)+2*index).toInt()
                        val level=(entry ushr 8) and 255
                        Color.argb(entry and 255,level,level,level)
                    } else if (palette!=null) rgba(src.getShort(palette+2*index).toInt())
                    else (if(packed) index*17 else index)*0x01010101
                }
                // Odd scanlines have the two words of each 64-bit group exchanged.
                -648 -> {
                    require(w%8==0)
                    val i=if ((n/w)%2==0) n else n xor 4
                    rgba(src.getShort(requireNotNull(palette)+2*(src.get(start+i).toInt() and 255)).toInt())
                }
                -1024 -> rgba(src.getShort(start+2*(if ((n/w)%2==1) n xor 2 else n)).toInt())
                1024 -> rgba(src.getShort(start+2*n).toInt())
                -1025 -> rgba(src.getShort(start+2*n).toInt() or 1)
                // Made for a black screen: black itself is the clear part.
                -1026 -> src.getShort(start+2*n).toInt().let { if (it and 0xfffe==0) 0 else rgba(it or 1) }
                2048 -> Integer.rotateRight(src.getInt(start+4*n),8)
                else -> error("unknown texture")
            }
        }
        return Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888)
    }

    internal fun lzo(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(length in 3..8388608 && size in 1..8388608 && start in 0..rom.limit()-length)
        val dst=ByteArray(size)
        var at=start
        var written=0
        fun next():Int {
            require(at<start+length)
            return rom.get(at++).toInt() and 255
        }
        fun span(token:Int,mask:Int):Int {
            val inline=token and mask
            if (inline!=0) return inline
            var count=mask
            while(count<=size) {
                val b=next()
                if(b!=0) return count+b
                count+=255
            }
            error("length overflow")
        }
        fun literal(count:Int) {
            require(written+count<=size)
            repeat(count) { dst[written++]=next().toByte() }
        }
        var state=0
        if((rom.get(at).toInt() and 255)>17) {
            val count=next()-17
            literal(count)
            state=minOf(4,count)
        }
        while(at<start+length) {
            val tag=next()
            var distance:Int
            val count:Int
            when {
                tag<16 && state==0 -> {
                    literal(span(tag,15)+3)
                    state=4
                    continue
                }
                tag<16 -> {
                    distance=1+(tag ushr 2)+4*next()+(if(state==4) 2048 else 0)
                    count=if(state==4) 3 else 2
                }
                tag>=64 -> {
                    distance=1+((tag ushr 2) and 7)+8*next()
                    count=1+(tag ushr 5)
                }
                else -> {
                    count=2+span(tag,if(tag>=32) 31 else 7)
                    distance=(next()+256*next()) ushr 2
                    if (tag>=32) distance++ else {
                        distance+=(tag and 8)*2048
                        if(distance==0) {
                            require(count==3 && at==start+length && written==size)
                            return ByteBuffer.wrap(dst)
                        }
                        distance+=16384
                    }
                }
            }
            require(distance in 1..written && written+count<=size)
            repeat(count) {
                dst[written]=dst[written-distance]
                written++
            }
            state=rom.get(at-2).toInt() and 3
            literal(state)
        }
        error("missing end marker")
    }

    // Hudson's 1 KiB ring stream. Overlap is intentional, including across wrap.
    private fun raceArt(src:ByteBuffer, start:Int, bank:JSONObject):ByteBuffer {
        val length=bank.getInt("length")
        require(start>=0 && length in 8..(src.limit()-start))
        val stream=src.duplicate().apply { position(start); limit(start+length) }
        fun next()=stream.get().toInt() and 255
        val size=stream.int
        val packed=next()
        require(size in 1..2097152 && size==bank.getInt("size") && packed<=1)

        // Equal frequencies favour the newest node, including merged subtrees.
        val weight=IntArray(511)
        val edges=IntArray(1022)
        val pending=java.util.PriorityQueue(compareBy<Int> { weight[it] }.thenByDescending { it })
        var last=-1
        while (true) {
            val low=next()
            if(low==0 && last>=0) break
            val high=next()
            require(low>last && high>=low)
            for(i in low..high) {
                weight[i]=next()
                pending.add(i)
            }
            last=high
        }
        require(pending.size>=2)
        var root=255
        while(pending.size>1) {
            val one=pending.remove()
            val zero=pending.remove()
            root++
            edges[root*2]=zero
            edges[root*2+1]=one
            weight[root]=weight[zero]+weight[one]
            pending.add(root)
        }
        var bits=0
        var left=0
        fun symbol():Int {
            var node=root
            while(node>=256) {
                if(left==0) {
                    bits=next()
                    left=8
                }
                left--
                node=edges[node*2+((bits ushr left) and 1)]
            }
            return node
        }
        val sheet=bank.optJSONArray("sheet")
        val w=sheet?.getInt(1) ?: 0
        val h=sheet?.getInt(2) ?: 0
        require(sheet==null || (w in 1..1024 && h in 1..1024))
        val out=ByteArray(size+w*h)
        var pos=0
        while(pos<size) {
            val cmd=if(packed==1) symbol() else 0
            val v=symbol()
            if(cmd==0) out[pos++]=v.toByte()
            else {
                val distance=(cmd and 15)*256+v
                val n=cmd ushr 4
                require(n in 1..(size-pos) && distance in 1..pos)
                repeat(n) {
                    out[pos]=out[pos-distance]
                    pos++
                }
            }
        }
        // Reassemble the menu's CI8 rectangles, including its narrow edge tiles.
        if(sheet!=null) {
            val base=sheet.getInt(0)
            val tiles=sheet.getJSONArray(3)
            for(i in 0 until tiles.length()) {
                val tile=tiles.getJSONArray(i)
                val offset=base+tile.getInt(0)
                val x=tile.getInt(1)
                val y=tile.getInt(2)
                val tw=tile.getInt(3)
                val th=tile.getInt(4)
                require(tw in 1..w && th in 1..h && x in 0..(w-tw) && y in 0..(h-th))
                require(offset in 0..(size-tw*th))
                repeat(th) { row ->
                    val from=offset+row*tw
                    out.copyInto(out,size+(y+row)*w+x,from,from+tw)
                }
            }
        }
        return ByteBuffer.wrap(out)
    }

    // RNC method 2. Control bits and literal bytes share the input cursor.
    // Zero Hour uses one compressed EDL block per 16x16 intensity glyph.
    private fun edlGlyph(src:ByteBuffer,start:Int,size:Int):ByteBuffer {
        require(size in 16..172 && size%4==0 && start in 0..src.limit()-size)
        require(src.getInt(start)==0x45444c81 && src.getInt(start+4)==size && src.getInt(start+8)==160)
        var bit=0
        fun take(n:Int):Int {
            require(bit+n<=(size-12)*8)
            var value=0
            repeat(n) { k ->
                val word=src.getInt(start+12+(bit/32)*4)
                value=value or (((word ushr (bit%32)) and 1) shl k)
                bit++
            }
            return value
        }
        var previous=0
        fun tree(limit:Int):()->Int {
            val count=take(9)
            require(count<=limit)
            val levels=Array(16) { mutableListOf<Int>() }
            repeat(count) { symbol ->
                if(take(1)!=0) previous=take(4)
                if(previous!=0) levels[previous].add(symbol)
            }
            return fun():Int {
                var path=0
                for(depth in 1..15) {
                    path=path*2+take(1)
                    if(path<levels[depth].size) return levels[depth][path]
                    path-=levels[depth].size
                }
                error("Invalid EDL symbol")
            }
        }
        fun expand(index:Int,span:Int):Int {
            val shift=index/span-1
            return if(shift<=0) index else ((span+index%span) shl shift)+take(shift)
        }
        require(take(1)==1)
        val literal=tree(286)
        val distance=tree(30)
        val pixels=ByteArray(160)
        var at=0
        while(true) {
            val code=literal()
            if(code==256) break
            if(code<256) {
                require(at<pixels.size)
                pixels[at++]=code.toByte()
            } else {
                val length=if(code==285) 258 else 3+expand(code-257,4)
                val back=1+expand(distance(),2)
                require(back<=at && at+length<=pixels.size)
                repeat(length) {
                    pixels[at]=pixels[at-back]
                    at++
                }
            }
        }
        require(at==pixels.size && take(1)==1)
        return ByteBuffer.wrap(pixels.copyOfRange(32,160))
    }

    private fun rnc1(src:ByteBuffer,start:Int,length:Int,size:Int,magic:Int=0x524e4301):ByteBuffer {
        require(size in 1..2097152 && start>=0 && length in 18..(src.limit()-start))
        require(src.getInt(start)==magic && src.getInt(start+4)==size)
        val indexed=magic==0x524e4381
        val entries=if (indexed) src.getShort(start+12).toInt() and 65535 else 0
        // Some Acclaim banks omit the directory from the stored byte count.
        val stored=src.getInt(start+8)
        require(stored>0 && (stored==length-18 || indexed && stored==length-18-2*entries))
        val end=start+length
        var pos=start+18
        var word=0
        var left=0
        // Literal runs share the input cursor with little-endian control words.
        // Only fetch the next word when its bits are actually needed.
        fun bits(n:Int):Int {
            if (left<n) {
                repeat(minOf(2,end-pos)) {
                    word=word or ((src.get(pos++).toInt() and 255) shl left)
                    left+=8
                }
                require(left>=n)
            }
            val value=word and ((1 shl n)-1)
            word=word ushr n
            left-=n
            return value
        }
        fun table():Map<Int,Int> {
            val count=bits(5)
            require(count<=16)
            val lengths=IntArray(count) { bits(4) }
            val codes=mutableMapOf<Int,Int>()
            var k=0
            for (len in 1..15) {
                k*=2
                for (i in lengths.indices) if (lengths[i]==len) {
                    require(k<(1 shl len))
                    codes[(1 shl len)+k]=i
                    k++
                }
            }
            return codes
        }
        fun number(codes:Map<Int,Int>):Int {
            var k=1
            repeat(15) {
                k=k*2+bits(1)
                val i=codes[k]
                if (i!=null) return if (i<2) i else (1 shl (i-1))+bits(i-1)
            }
            error("Invalid RNC symbol")
        }
        // RNC 81 stores one length per block. Blocks start on word
        // boundaries with fresh control streams.
        pos+=2*entries
        require(pos<end)
        var nextBlock=pos
        if (!indexed) require(bits(2)==0)
        val out=ByteArray(size)
        var cursor=0
        repeat(if (indexed) entries else src.get(start+17).toInt() and 255) { block ->
            if (indexed) {
                word=0
                left=0
                require(bits(2)==0)
            }
            val literals=table()
            val distances=table()
            val runs=table()
            val count=bits(16)
            require(count in 1..(1+(size-cursor)/2))
            repeat(count) { i ->
                if (i>0) {
                    val delta=number(distances)+1
                    val run=number(runs)+2
                    require(delta<=cursor && run<=size-cursor)
                    repeat(run) {
                        out[cursor]=out[cursor-delta]
                        cursor++
                    }
                }
                val n=number(literals)
                require(n<=end-pos && n<=size-cursor)
                repeat(n) { out[cursor++]=src.get(pos++) }
            }
            if (indexed && block+1<entries) {
                val packed=src.getShort(start+18+2*block).toInt() and 65535
                nextBlock+=(packed+1) and -2
                require(packed>0 && nextBlock<end)
                pos=nextBlock
            }
        }
        require(cursor==size)
        return ByteBuffer.wrap(out)
    }

    /** A plain deflate stream with no header of its own. */
    internal fun inflate(src:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(start>=0 && length>0 && size in 1..1048576 && start<=src.limit()-length)
        val packed=ByteArray(length) { src.get(start+it) }
        val raw=ByteArray(size)
        val stream=java.util.zip.Inflater(true)
        try {
            stream.setInput(packed)
            require(stream.inflate(raw)==size && PageArt.ended(stream))
        } finally { stream.end() }
        return ByteBuffer.wrap(raw)
    }

    internal fun erz2(src:ByteBuffer,blocks:JSONArray)=readBlocks(src,blocks,false)

    internal fun readBlocks(src:ByteBuffer,blocks:JSONArray,rnx:Boolean):ByteBuffer {
        require(blocks.length() in 1..512)
        val starts=IntArray(blocks.length()) { blocks.getInt(it) }
        var total=0
        for((index,start) in starts.withIndex()) {
            require(start in 0..src.limit()-18)
            if(rnx) require(src.getInt(start)==if(index==starts.lastIndex) 0x524e4301 else 0x524e5801)
            val size=src.getInt(start+4)
            require(size in 1..65536 && total<=8388608-size)
            total+=size
        }
        val out=ByteBuffer.allocate(total)
        for(start in starts) {
            val packed=src.getInt(start+8)
            require(packed in 1..src.limit()-start-18)
            val size=src.getInt(start+4)
            out.put(if(rnx) rnc1(src,start,18+packed,size,src.getInt(start))
                else rnc2(src,start,18+packed,size,0x45525a02))
        }
        out.flip()
        return out
    }

    private fun rnc2(src:ByteBuffer,start:Int,length:Int,size:Int,signature:Int=0x524e4302):ByteBuffer {
        // A standalone full-screen image can exceed the 64 KiB limit for individual archive blocks.
        require(size in 1..262144 && start>=0 && length in 18..(src.limit()-start))
        require(src.getInt(start)==signature && src.getInt(start+4)==size &&
                src.getInt(start+8)==length-18)
        var pos=start+18
        fun take():Int {
            require(pos<start+length)
            return src.get(pos++).toInt() and 255
        }
        var bits=0
        var left=0
        fun bit():Int {
            if(left==0) {
                bits=take()
                left=8
            }
            left--
            return (bits ushr left) and 1
        }
        val out=ByteArray(size)
        var cursor=0
        fun literals(count:Int) {
            require(count<=size-cursor)
            repeat(count) { out[cursor++]=take().toByte() }
        }
        bit()
        bit()
        while(true) {
            while(bit()==0) literals(1)
            var n=2
            if(bit()==0) {
                n=4+bit()
                if(bit()!=0) {
                    n=(n-1)*2+bit()
                    if(n==9) {
                        var run=0
                        repeat(4) { run=run*2+bit() }
                        literals((run+3)*4)
                        continue
                    }
                }
            } else if(bit()!=0) {
                n=3
                if(bit()!=0) {
                    n=take()
                    if(n==0) {
                        if(bit()!=0) continue
                        break
                    }
                    n+=8
                }
            }
            var high=0
            if(n!=2 && bit()!=0) {
                high=bit()
                if(bit()!=0) {
                    high=4+2*high+bit()
                    if(bit()==0) high=2*high+bit()
                } else if(high==0) high=2+bit()
            }
            val distance=high*256+take()+1
            require(distance<=cursor && n<=size-cursor)
            repeat(n) {
                out[cursor]=out[cursor-distance]
                cursor++
            }
        }
        require(cursor==size)
        return ByteBuffer.wrap(out)
    }

    private fun ring(src:ByteBuffer,start:Int,length:Int,size:Int,tagged:Boolean,wide:Boolean,zeroRing:Boolean):ByteBuffer {
        require(start>=0 && length in 4..(src.limit()-start) && size in 1..1048576)
        val input=src.duplicate().apply { position(start); limit(start+length) }
        require(!wide || !tagged)
        if(!wide) require(input.int==size)
        if(tagged) require(input.int==1)
        val bytes=ByteArray(size)
        // Headerless 4 KiB streams reserve four length bits, the 1 KiB variant reserves six.
        val history=if(wide) ByteArray(4096) { if (zeroRing) 0 else 32 } else ByteArray(1024)
        val mask=history.size-1
        val cursor=if(wide) 4078 else 958
        var pos=0
        fun emit(value:Byte) {
            history[(cursor+pos) and mask]=value
            bytes[pos++]=value
        }
        while(pos<size) {
            val flags=input.get().toInt()
            for(bit in 0..7) {
                if(pos==size) break
                if(flags and (1 shl bit)!=0) emit(input.get())
                else {
                    val low=input.get().toInt() and 255
                    val high=input.get().toInt() and 255
                    val offset=low+(if(wide) (high and 240) shl 4 else (high and 192) shl 2)
                    val count=(high and (if(wide) 15 else 63))+3
                    require(count<=size-pos)
                    repeat(count) { emit(history[(offset+it) and mask]) }
                }
            }
        }
        return ByteBuffer.wrap(bytes)
    }

    // Blocks are 8 by 8 cells. Show the top surface of each column.
    private fun cellMap(data:ByteBuffer,colors:org.json.JSONArray):Bitmap {
        fun byte(i:Int)=data.get(i).toInt() and 255
        val n=byte(0)
        val w=byte(5)
        val h=byte(6)
        require(n in 1..6 && byte(1) + w*8 <= 48 && byte(3) + h*8 <= 32 && w > 0 && h > 0)
        val stride=3+130*w*h
        require(data.limit()==5+n*stride && colors.length()==9)
        val palette=IntArray(9) { Color.parseColor(colors.getString(it)) }
        val pixels=IntArray(w*h*64) { palette[0] }
        repeat(n) { level ->
            val base=5+stride*level
            require(byte(base)==w && byte(base+1)==h)
            repeat(w*h) { block ->
                val a=base+3+130*block
                val bx=block%w
                val bz=block/w
                require(byte(a)==bx && byte(a+1)==bz)
                for(i in 0..63) {
                    val color=when(byte(a+3+2*i) and 15) {
                        0 -> continue
                        15 -> 0
                        in 3..6 -> 7
                        9 -> 8
                        else -> level+1
                    }
                    pixels[(bz*8+i/8)*w*8+bx*8+i%8]=palette[color]
                }
            }
        }
        return Bitmap.createBitmap(pixels,w*8,h*8,Bitmap.Config.ARGB_8888)
    }

    // Read takeoff, gates and landing from the course, in world coordinates.
    private fun waypoints(data:ByteBuffer, spec:JSONArray):Bitmap {
        val ox=spec.getInt(0)
        val oy=spec.getInt(1)
        val scale=spec.getDouble(2).toFloat()
        val offsets=spec.getJSONArray(3)
        require(offsets.length() in 2..64)
        val points=List(offsets.length()) { i ->
            val pos=offsets.getInt(i)
            val x=ox+data.getFloat(pos)*scale
            val y=oy+data.getFloat(pos+4)*scale
            require(x>20 && x<620 && y>20 && y<980)
            x to y
        }
        val map=Bitmap.createBitmap(640,1000,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(map)
        val ink=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val water=0xff103657.toInt()
        canvas.drawColor(water)
        ink.color=0xff4a94ac.toInt()
        ink.strokeWidth=5f
        points.zipWithNext().forEach { (a,b) -> canvas.drawLine(a.first,a.second,b.first,b.second,ink) }
        points.forEachIndexed { i,(x,y) ->
            ink.color=when(i) {
                0 -> 0xff59cded.toInt()
                points.lastIndex -> 0xffff625b.toInt()
                else -> 0xff69ff94.toInt()
            }
            canvas.drawCircle(x,y,19f,ink)
            ink.color=water
            canvas.drawCircle(x,y,13f,ink)
        }
        return map
    }

    // A fixed-point vertex table and indexed edges from the loaded level.
    private fun lineMap(source:ByteBuffer, layout:JSONArray):Bitmap {
        val src=source.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val vertices=layout.getString(0).toInt(16)
        val count=layout.getInt(1)
        val edges=layout.getString(2).toInt(16)
        val lines=layout.getInt(3)
        val ox=layout.getInt(4)
        val oy=layout.getInt(5)
        val unit=layout.getDouble(6).toFloat()
        require(count in 1..6144 && lines in 1..3072)
        require(vertices in 0..src.limit()-8*count && edges in 0..src.limit()-16*lines)
        val points=List(count) { i ->
            val x=576+(src.getInt(vertices+i*8)/65536f-ox)*unit
            val y=480-(src.getInt(vertices+i*8+4)/65536f-oy)*unit
            require(x>=0 && x<1152 && y>=0 && y<960)
            android.graphics.PointF(x,y)
        }
        val out=Bitmap.createBitmap(1152,960,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(out)
        canvas.drawColor(0xff120e17.toInt())
        val brush=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        repeat(lines) { i ->
            val at=edges+16*i
            val a=points[src.getShort(at).toInt() and 65535]
            val b=points[src.getShort(at+2).toInt() and 65535]
            val flags=src.getInt(at+4)
            if (flags and 128==0) {
                val wall=src.getShort(at+14).toInt()==-1 || flags and 32!=0
                brush.strokeWidth=if(wall) 4f else 2f
                brush.color=if(wall) 0xfffc8845.toInt() else 0xff733b32.toInt()
                canvas.drawLine(a.x,a.y,b.x,b.y,brush)
            }
        }
        return out
    }

    /** The logo is optional. A missing layer must not disable gameplay. */
    fun logo(rom:ByteBuffer, profile:JSONObject):Bitmap? = titlePictures(rom,profile)["logo"]

    fun titlePictures(rom:ByteBuffer,profile:JSONObject,work:PageWork?=null):Map<String,Bitmap> {
        val layout=profile.optJSONObject("logo") ?: return emptyMap()
        if (layout.has("resident")) return emptyMap()
        return try {
            if (layout.optString("scene")=="ninth")
                return mapOf("logo" to Ninth.compose(NinthTitle.pixels(rom)))
            if (layout.optString("scene")=="templeFight")
                return mapOf("logo" to TempleFight.fromCartridge(
                    rom.duplicate().apply { position(layout.optInt("romOffset", 0)) }.slice()
                ))
            if (layout.optString("scene")=="barrelTitle") {
                val bg=Bitmap.createBitmap(BarrelTitle.backdrop(rom),440,299,Bitmap.Config.ARGB_8888)
                val mark=Bitmap.createBitmap(BarrelTitle.emblem(rom),BarrelTitle.WIDTH,BarrelTitle.HEIGHT,Bitmap.Config.ARGB_8888)
                val figure=Bitmap.createBitmap(BarrelTitle.figure(rom),512,512,Bitmap.Config.ARGB_8888)
                return mapOf("@title/barrel" to bg,"@title/figure" to figure,"logo" to mark)
            }
            val title=work?.let { PageWork(it.cache) }
            val layers=decodeBanks(rom.duplicate(),layout,title)
            title?.later?.forEach { (name,draw) -> work.later["@title/"+name]=draw }
            if (layout.optString("scene")=="jinseiGame")
                return layers.mapKeys { "@title/"+it.key } + ("logo" to JinseiGame.logo(rom))
            if(layout.optString("scene")=="nightGame") return NightGame.pack(layers)
            if(layout.optString("scene")=="grandTour") return GrandTour.pack(layers)
            if(layout.optString("scene")=="showtime") return mapOf("logo" to Showtime.pack(layers))
            if(layout.optString("scene")=="fuseClock") return mapOf("logo" to FuseClock.pack(layers))
            if(layout.optString("scene")=="wreckTour") return mapOf("logo" to WreckTour.pack(layers))
            if(layout.optString("scene")=="harvestAtlas") return mapOf("logo" to HarvestAtlas.pack(layers))
            if(layout.optString("scene")=="villageTalk")
                return mapOf("logo" to VillageTalk.logo(layers),"@title/grass" to layers.getValue("grass"))
            val image=layers.getValue("logo").let { source ->
                // The kart title uses black around the letters, even where
                // the cartridge sets the alpha bit.
                if (!layout.optBoolean("blackKey")) source else {
                    val w=source.width
                    val h=source.height
                    val pixels=IntArray(w*h)
                    source.getPixels(pixels,0,w,0,0,w,h)
                    for (i in pixels.indices) if ((pixels[i] and 0xffffff)==0) pixels[i]=0
                    Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
                }
            }
            // A full-screen picture the scene masks by position: its clear edges stay.
            if(layout.optString("scene") in setOf("runeArch","zone2000")) return mapOf("logo" to image)
            var left=image.width
            var top=image.height
            var right=-1
            var bottom=-1
            val line=IntArray(image.width)
            for (y in 0 until image.height) {
                image.getPixels(line,0,image.width,0,y,image.width,1)
                for (x in line.indices) if ((line[x] ushr 24)!=0) {
                    left=minOf(left,x)
                    right=maxOf(right,x)
                    top=minOf(top,y)
                    bottom=maxOf(bottom,y)
                }
            }
            if (right<left) return emptyMap()
            val crop=Bitmap.createBitmap(image,left,top,right-left+1,bottom-top+1)
            val mark=when {
                layout.optBoolean("padLogo") -> Bitmap.createBitmap(crop.width+2,crop.height+2,Bitmap.Config.ARGB_8888).also {
                    Canvas(it).drawBitmap(crop,1f,1f,null)
                }
                layout.optString("scene")=="dungeonAltar" -> DungeonAltar.soften(crop)
                else -> crop
            }
            if (!layout.has("background") && !layout.has("scene")) return mapOf("logo" to mark)
            val scene=layout.optString("scene")
            val art=when {
                // The logo's two text layers share names with the dial halves.
                // They are already in the composed mark.
                scene=="clock" -> layers - "upper" - "lower"
                (scene=="dashboard" || scene=="targetScope") && profile.has("chunks") -> {
                    val block=profile.getJSONObject("cartridge")
                    val start=block.getInt("base")
                    val size=block.getInt("size")
                    require(start>=0 && size in 1..rom.limit()-start)
                    val slice=rom.duplicate().apply { position(start); limit(start+size) }.slice()
                    decodeBanks(slice,block)+layers
                }
                layout.optBoolean("spread") -> layers+("@spread" to WidePlate.sides(mark))
                else -> layers
            }
            art.filterKeys { it!="logo" }.mapKeys { "@title/"+it.key }+("logo" to mark)
        } catch (e:Exception) { com.joeysretro.joey64.JLog.e("Joey64Page","no title: $e"); emptyMap() }
    }

    /** The background may bleed past the center. Keep the entire mark in the safe area. */
    fun drawTitle(c:Canvas,layout:JSONObject,art:Map<String,Bitmap>,mark:Bitmap) {
        if (layout.optString("scene")=="lace") return LaceCounter.title(c,art,mark)
        if (layout.optString("scene")=="courtroom") return CourtRecords.title(c,art,mark)
        if (layout.optJSONObject("resident")?.optString("layout")=="tackleCard") return TackleCard.title(c,art,mark)
        if (layout.optString("scene")=="jinseiGame") return JinseiGame.title(c,art,mark)
        if (layout.optString("scene")=="cityTerrain") return CityTerrain.title(c,mark)
        if (layout.optString("scene")=="powerMonitor") return PowerMonitor.title(c,art,mark)
        if (layout.optString("scene")=="ninth") return Ninth.title(c,mark)
        if (layout.optString("scene")=="templeFight") return TempleFight.title(c,art,mark)
        if (layout.optJSONObject("resident")?.optString("layout")=="commandPost") return CommandPost.title(c,art,mark)
        layout.optJSONObject("resident")?.let { return ResidentDrawing.draw(c,it.getString("layout"),mark) }
        val brush=Paint(Paint.FILTER_BITMAP_FLAG)
        if (layout.optString("scene")=="barrelTitle") {
            val bounds=c.clipBounds
            // The opening in the middle of the page. The picture ends in black on its right side.
            val scale=maxOf(bounds.width()/528f,1080f/299f)
            val left=bounds.exactCenterX()-264*scale
            val top=maxOf(1080-299*scale,minOf(540f-163*scale,0f))
            c.drawColor(Color.BLACK)
            c.drawBitmap(art.getValue("barrel"),null,RectF(left,top,left+440*scale,top+299*scale),brush)
            c.drawCenteredImage(art.getValue("figure"),null,left+264*scale,top+104*scale,118*scale,118*scale,brush)
            c.drawCenteredImage(mark,null,620f,755f,mark.width.toFloat(),mark.height.toFloat(),brush)
            return
        }
        fun cover(bg:Bitmap) {
            val edges=c.clipBounds
            val scale=maxOf(edges.width().toFloat()/bg.width,1080f/bg.height)
            // Some JPEGs include both the lettering and the crowd. On narrow
            // screens fit the lettering intact and extend only the crowd below.
            layout.optJSONArray("headline")?.let { area ->
                val width=area.getInt(0).also { require(it in 1..bg.width) }
                val bottom=area.getInt(1).also { require(it in 1 until bg.height) }
                val fit=edges.width().toFloat()/width
                if (fit < scale) {
                    val x=edges.left+(edges.width()-bg.width*fit)/2
                    val seam=bottom*fit
                    val fill=(1080f-seam)/(bg.height-bottom)
                    c.drawBitmap(bg,null,RectF(x,0f,x+bg.width*fit,bg.height*fit),brush)
                    c.save()
                    c.clipRect(x,seam,x+bg.width*fit,1080f)
                    c.drawBitmap(bg,null,RectF(x,seam-bottom*fill,x+bg.width*fit,1080f),brush)
                    c.restore()
                    return
                }
            }
            val left=edges.left+(edges.width()-bg.width*scale)*layout.optDouble("anchorX",.5).coerceIn(0.0,1.0).toFloat()
            val top=(1080f-bg.height*scale)*layout.optDouble("anchorY",.5).coerceIn(0.0,1.0).toFloat()
            c.drawBitmap(bg,null,RectF(left,top,left+bg.width*scale,top+bg.height*scale),brush)
        }
        if (layout.optString("scene")=="commandDeck") {
            cover(art.getValue("orbit"))
            c.drawCenteredImage(mark,null,620f,0f,1440f,1080f,brush)
            return
        }
        if (layout.optString("scene")=="clancer") return Clancer.title(c,art,mark)
        if (layout.optString("scene")=="exoticWheel") return ExoticWheel.title(c,art,mark)
        if (layout.optString("scene")=="dungeonAltar") return DungeonAltar.title(c,art,mark)
        if (layout.optString("scene")=="partyPopUp") return PartyPopUp.title(c,art,mark)
        if (layout.optString("scene")=="spiritAtlas") return SpiritAtlas.title(c,art,mark)
        if (layout.optString("scene")=="duckClock") return DuckClock.title(c,art,mark)
        if (layout.optString("scene")=="hydroScope") return HydroScope.title(c,mark)
        if (layout.optString("scene")=="nabooRack") return NabooRack.title(c,mark)
        if (layout.optString("scene")=="gadgetWatch") return GadgetWatch.title(c,mark)
        if (layout.optString("scene")=="flightDeck") return FlightDeck.title(c,art,mark)
        if (layout.optString("scene")=="roadPack") return RoadPack.title(c,art,mark)
        if (layout.optString("scene")=="digScanner") return DigScanner.title(c,art,mark)
        if (layout.optString("scene")=="snowBoards") return SnowBoards.title(c,art,mark)
        if (layout.optString("scene")=="sunsetHighway") return SunsetHighway.title(c,mark)
        if (layout.optString("scene")=="gripTape") return GripTape.title(c,mark)
        if (layout.optString("scene")=="siliconCircuit") return SiliconCircuit.title(c,art,mark)
        if (layout.optString("scene")=="siteSurvey") return SiteSurvey.title(c,art,mark)
        if (layout.optString("scene")=="hunterBow") return HunterBow.title(c,art,mark)
        if (layout.optString("scene")=="pitWall") return PitWall.title(c,art,mark)
        if (layout.optString("scene")=="speedwaySign") return SpeedwaySign.title(c,mark)
        if (layout.optString("scene")=="cornerCards") return CornerCards.title(c,mark)
        if (layout.optString("scene")=="gloveBall") return GloveBall.title(c,art,mark)
        if (layout.optString("scene")=="blitzField") return BlitzField.title(c,mark)
        if (layout.optString("scene")=="toyTrack") return ToyTrack.title(c,mark)
        if (layout.optString("scene")=="deskRace") return DeskRace.title(c,art,mark)
        if (layout.optString("scene")=="vertRamp") return VertRamp.title(c,mark)
        if (layout.optString("scene")=="splitGate") return SplitGate.title(c,art,mark)
        if (layout.optString("scene")=="tonicFizz") return TonicFizz.title(c,mark)
        if (layout.optString("scene")=="ticketBooth") return TicketBooth.title(c,mark)
        if (layout.optString("scene")=="spyTV") return SpyTV.title(c,mark)
        if (layout.optString("scene")=="neonRoute") return NeonRoute.title(c,mark)
        if (layout.optString("scene")=="silkCourt") return SilkCourt.title(c,mark)
        if (layout.optString("scene")=="overdriveTracker") return OverdriveTracker.title(c,mark)
        if (layout.optString("scene")=="trophyWall") return TrophyWall.title(c,art,mark)
        if (layout.optString("scene")=="parkGuide") return ParkGuide.title(c,mark)
        if (layout.optString("scene")=="starOrbit") return StarOrbit.title(c,art,mark)
        if (layout.optString("scene")=="supplyCrate") return SupplyCrate.title(c,art,mark)
        if (layout.optString("scene")=="festivalStall") return FestivalStall.title(c,art,mark)
        if (layout.optString("scene")=="shelterDoor") return ShelterDoor.title(c,art,mark)
        if (layout.optString("scene")=="derbyCircuit") return DerbyCircuit.title(c,mark)
        if (layout.optString("scene")=="gridGantry") return GridGantry.title(c,mark)
        if (layout.optString("scene")=="alleyFight") return AlleyFight.title(c,mark)
        if (layout.optString("scene")=="clayMold") return ClayMold.title(c,art,mark)
        if (layout.optString("scene")=="tongueTrail") return TongueTrail.title(c,art,mark)
        if (layout.optString("scene")=="novaBomb") return NovaBomb.title(c,mark)
        if (layout.optString("scene")=="carrierLaunch") return CarrierLaunch.title(c,art,mark)
        if (layout.optString("scene")=="alpineRun") return AlpineRun.title(c,mark)
        if (layout.optString("scene")=="nitroRing") return NitroRing.title(c,art,mark)
        if (layout.optString("scene")=="sinTarget") return SinTarget.title(c,mark)
        if (layout.optString("scene")=="cryptLid") return CryptLid.title(c,art,mark)
        if (layout.optString("scene")=="puzzleGrid") return PuzzleGrid.title(c,art,mark)
        if (layout.optString("scene")=="capsuleGlass") return CapsuleGlass.title(c,mark)
        if (layout.optString("scene")=="goldBlades") return GoldBlades.title(c,art,mark)
        if (layout.optString("scene")=="pitBoard") return PitBoard.title(c,mark)
        if (layout.optString("scene")=="bullCircuit") return BullCircuit.title(c,art,mark)
        if (layout.optString("scene")=="hiveOrder") return HiveOrder.title(c,mark)
        if (layout.optString("scene")=="skylineWeb") return SkylineWeb.title(c,art,mark)
        if (layout.optString("scene")=="fieldCase") return FieldCase.title(c,art,mark)
        if (layout.optString("scene")=="starFlight") return StarFlight.title(c,mark)
        if (layout.optString("scene")=="wonderWorks") return WonderWorks.title(c,art,mark)
        if (layout.optString("scene")=="convoyRadio") return ConvoyRadio.title(c,mark)
        if (layout.optString("scene")=="mazeTreats") return MazeTreats.title(c,art,mark)
        if (layout.optString("scene")=="aidynJournal") return AidynJournal.title(c,mark)
        if (layout.optString("scene")=="toyBox") return ToyBox.title(c,mark)
        if (layout.optString("scene")=="channelDial") return ChannelDial.title(c,mark)
        if (layout.optString("scene")=="aeroScope") return AeroScope.title(c,art,mark)
        if (layout.optString("scene")=="bikeConsole") return BikeConsole.title(c,art,mark)
        if (layout.optString("scene")=="runeArch") return RuneArch.title(c,art,mark)
        if (layout.optString("scene")=="brickGrid") return BrickGrid.title(c,art,mark)
        if (layout.optString("scene")=="harvestAtlas") return HarvestAtlas.title(c,art,mark)
        if (layout.optString("scene")=="ringLights") return RingLights.title(c,mark)
        if (layout.optString("scene")=="utilityBelt") return UtilityBelt.title(c,mark)
        if (layout.optString("scene")=="lumGrove") return LumGrove.title(c,mark)
        if (layout.optString("scene")=="bubblePress") return BubblePress.title(c,art,mark)
        if (layout.optString("scene")=="waterWorks") return WaterWorks.title(c,art,mark)
        if (layout.optString("scene")=="cityWreck") return CityWreck.title(c,art,mark)
        if (layout.optString("scene")=="cubeArena") return CubeArena.title(c,mark)
        if (layout.optString("scene")=="villageTalk") return VillageTalk.title(c,art,mark)
        if (layout.optString("scene")=="castleVault") return CastleVault.title(c,mark)
        if (layout.optString("scene")=="championBelt") return ChampionBelt.title(c,mark)
        if (layout.optString("scene")=="marineBar") return MarineBar.title(c,art,mark)
        if (layout.optString("scene")=="deedLedger") return DeedLedger.title(c,mark)
        if (layout.optString("scene")=="barrelStack") return BarrelStack.title(c,mark)
        if (layout.optString("scene")=="fuseClock") return FuseClock.title(c,art,mark)
        if (layout.optString("scene")=="cornerPad") return CornerPad.title(c,art,mark)
        if (layout.optString("scene")=="brainCell") return BrainCell.title(c,mark)
        if (layout.optString("scene")=="airRider") return AirRider.title(c,mark)
        if (layout.optString("scene")=="duckConsole") return DuckConsole.title(c,art,mark)
        if (layout.optString("scene")=="wreckTour") return WreckTour.title(c,art,mark)
        if (layout.optString("scene")=="rallyCard") return RallyCard.title(c,mark)
        if (layout.optString("scene")=="sidearm") return Sidearm.title(c,art,mark)
        if (layout.optString("scene")=="adiaDock") return AdiaDock.title(c,art,mark)
        if (layout.optString("scene")=="skyTrial") return SkyTrial.title(c,art,mark)
        if (layout.optString("scene")=="boutClock") return BoutClock.title(c,art,mark)
        if (layout.optString("scene")=="spiderDials") return SpiderDials.title(c,mark)
        if (layout.optString("scene")=="rift") return Rift.title(c,art,mark)
        if (layout.optString("scene")=="blades") return Blades.title(c,art,mark)
        if (layout.optString("scene")=="offRoad") return OffRoad.title(c,art,mark)
        if (layout.optString("scene")=="chicago") return Chicago.title(c,art,mark)
        if (layout.optString("scene")=="pocketBoard") return PocketBoard.title(c,art,mark)
        if (layout.optString("scene")=="quiz") return Quiz.title(c,art,mark)
        if (layout.optString("scene")=="diamondCount") return DiamondCount.title(c,mark)
        if (layout.optString("scene")=="zone2000") return ZoneCourt.fullTitle(c,mark)
        if (layout.optString("scene")=="zoneCourt") return ZoneCourt.title(c,art,mark)
        if (layout.optString("scene")=="lakeCast") return LakeCast.title(c,art,mark)
        if (layout.optString("scene")=="dirtSprint") return DirtSprint.title(c,art,mark)
        if (layout.optString("scene")=="hoops") return Hoops.title(c,art,mark)
        if (layout.optString("scene")=="showtime") return Showtime.title(c,art,mark)
        if (layout.optString("scene")=="partyTable") return PartyTable.title(c,art,mark)
        if (layout.optString("scene")=="nightGame") return NightGame.title(c,art,mark)
        if (layout.optString("scene")=="grandTour") return GrandTour.title(c,art,mark)
        if (layout.optString("scene")=="breachMap") return BreachMap.title(c,art,mark)
        if (layout.optString("scene")=="gridiron") return Gridiron.title(c,mark)
        if (layout.optString("scene")=="marshAltar") return MarshAltar.title(c,art,mark)
        if (layout.optString("scene")=="nightWatch") return NightWatch.title(c,art,mark)
        if (layout.optString("scene")=="palmSign") return PalmSign.title(c,mark)
        if (layout.optString("scene")=="cupBoard") return CupBoard.title(c,art,mark)
        if (layout.optString("scene")=="rinkBoard") return RinkBoard.title(c,art,mark)
        if (layout.optString("scene")=="beastGrid") return BeastGrid.title(c,art,mark)
        if (layout.optString("scene")=="blastIsland") return BlastIsland.title(c,mark)
        if (layout.optString("scene")=="furry") return Furry.title(c,art,mark)
        if (layout.optString("scene")=="circusOrbit") return CircusOrbit.title(c,mark)
        if (layout.optString("scene")=="fairway") return WaialaeBoard.title(c,art,mark)
        if (layout.optString("scene")=="hyper") return Hyper.title(c,art,mark)
        if (layout.optString("scene")=="rescueScope") return RescueScope.title(c,mark,art)
        if (layout.optString("scene")=="pennant") return Pennant.title(c,art,mark)
        if (layout.optString("scene")=="touchline") return Touchline.title(c,mark)
        if (layout.optString("scene")=="salvageGauge") return SalvageGauge.title(c,mark)
        if (layout.optString("scene")=="blackDogs") return BlackDogs.title(c,art,mark)
        if (layout.optString("scene")=="cupPitch") return CupPitch.title(c,mark)
        if (layout.optString("scene")=="goalNet") return GoalNet.title(c,mark)
        if (layout.optString("scene")=="cup98") return Cup98.title(c,mark,layout.optJSONArray("footer"))
        if (layout.optString("scene")=="dirtOrder") return DirtOrder.title(c,mark)
        if (layout.optString("scene")=="bowlRack") return BowlRack.title(c,art,mark)
        if (layout.optString("scene")=="streetBlocks") return StreetBlocks.title(c,art,mark)
        if (layout.optString("scene")=="mudTrack") return MudTrack.title(c,mark)
        if (layout.optString("scene")=="talisman") return Talisman.title(c,art,mark)
        if (layout.optString("scene")=="rallyTime") return RallyTime.title(c,mark)
        if (layout.optString("scene")=="countryRun") return CountryRun.title(c,art,mark)
        if (layout.optString("scene")=="stadiumParty") return StadiumParty.title(c,mark)
        if (layout.optString("scene")=="jetRace") return JetRace.title(c,art,mark)
        if (layout.optString("scene")=="summit") return Summit.title(c,art,mark)
        if (layout.optString("scene")=="mysteryVan") return MysteryVan.title(c,art,mark)
        if (layout.optString("scene")=="monacoPit") return MonacoPit.title(c,mark)
        if (layout.optString("scene")=="runner") return RunnerPage.title(c,art,mark)
        if (layout.optString("scene")=="speedway") return Speedway.title(c,mark)
        if (layout.optString("scene")=="iceTime") return IceTime.title(c,art,mark)
        if (layout.optString("scene")=="poleGrid") return PoleGrid.title(c,mark)
        if (layout.optString("scene")=="huntBook") return HuntBook.title(c,art,mark)
        if (layout.optString("scene")=="courtClock") return CourtClock.title(c,art,mark)
        if (layout.optString("scene")=="rainbowOps") return RainbowOps.title(c,mark)
        if (layout.optString("scene")=="townsville") return Townsville.title(c,art,mark)
        if (layout.optString("scene")=="firstCourt") return FirstCourt.title(c,art,mark)
        if (layout.optString("scene")=="snoCircuit") return SnoCircuit.title(c,art,mark)
        if (layout.optString("scene")=="snowGames") return SnowGames.title(c,art,mark)
        if (layout.optString("scene")=="fifaTime") return FifaTime.title(c,art,mark)
        if (layout.optString("scene")=="tourGuide") return TourGuide.title(c,art,mark)
        if (layout.optString("scene")=="tapCounter") return TapCounter.title(c,mark)
        if (layout.optString("scene")=="wrestle") return Wrestle.title(c,art,mark)
        if (layout.optString("scene")=="breakaway") return Breakaway.title(c,art,mark)
        if (layout.optString("scene")=="breakaway98") return Breakaway.title98(c,art,mark)
        if (layout.optString("scene")=="iceCup") return IceCup.title(c,art,mark)
        if (layout.optString("scene")=="partyTable") return PartyTable.title(c,art,mark)
        if (layout.optString("scene")=="iceVisor") return IceVisor.title(c,mark)
        if (layout.optString("scene")=="tennisBoard") return TennisBoard.title(c,mark)
        if (layout.optString("scene")=="beetleDash") return BeetleDash.title(c,mark)
        if (layout.optBoolean("cover")) return cover(mark)
        c.save()
        when (layout.optString("scene")) {
            "spiral" -> SpiralMountain.background(c,art)
            "worldCard" -> WorldCard.background(c,art)
            "snowTown" -> SnowTown.background(c,art,true)
            "waveRace" -> WaveRace.background(c,art)
            "smashStage" -> SmashStage.background(c,art)
            "perfectFile" -> PerfectFile.background(c,art)
            "dirtTrack" -> DirtTrack.background(c,art)
            "townScroll" -> TownScroll.background(c)
            "heroCheck" -> HeroCheck.background(c,art)
            "forestHelper" -> ForestHelper.background(c,art)
            "geminiChamber" -> GeminiChamber.background(c,art)
            "robotArena" -> RobotArena.background(c)
            "gothicWindow" -> GothicWindow.background(c)
            "rushNeon" -> RushNeon.background(c,art)
            "skiLift" -> SkiLift.background(c,art)
            "visor" -> RacingVisor.background(c,art)
            "kongTree" -> KongTree.background(c,art)
            "balloonCourse" -> BalloonCourse.background(c,art)
            "clock" -> TowerClock.face(c,art,0,false,true)
            "pubBoard" -> PubBoard.background(c,art)
            "formation" -> FlightFormation.background(c,art)
            "dashboard" -> RoadDashboard.background(c,art)
            "targetScope" -> TargetScope.draw(c,art,emptyMap())
            "storybook" -> Storybook.draw(c)
            "arena" -> BattleField.background(c,art)
            else -> art[layout.optString("background")]?.let(::cover)
        }
        c.restore()
        val dim=layout.optDouble("dim",0.0).coerceIn(0.0,1.0)
        if (dim>0) c.drawColor((255*dim).toInt() shl 24)
        val scale=minOf(layout.optInt("width",960).coerceIn(1,1240).toFloat()/mark.width,
            layout.optInt("height",1080).coerceIn(1,1080).toFloat()/mark.height)
        val w=mark.width*scale/2
        val h=mark.height*scale/2
        val x=layout.optInt("x",620).toFloat().coerceIn(w,maxOf(w,1240f-w))
        val y=layout.optInt("y",540).toFloat().coerceIn(h,maxOf(h,1080f-h))
        if (layout.optBoolean("finishFlag")) FinishFlag.draw(c,x,y,2*w)
        val left=PageInk.start(mark,x,2*w)
        val spread=art["@spread"]
        if (layout.optBoolean("spread") && spread!=null) {
            val side=WidePlate.SIDE*scale
            c.drawBitmap(spread,null,RectF(left-side,y-h,left+2*w+side,y+h),brush)
        } else c.drawBitmap(mark,null,RectF(left,y-h,left+2*w,y+h),brush)
        if (layout.optBoolean("cloudRider")) CloudFlight.title(c,art)
    }

    /** With [work], the level maps and the title's castle are not drawn: each waits there under its name. */
    fun decode(rom:ByteBuffer,profile:JSONObject,work:PageWork?=null):Map<String,Bitmap> {
        val art=decodeBanks(rom,profile,work)
        profile.optJSONArray("roomBanks")?.let { banks ->
            val colors = profile.getJSONArray("cellMap")
            for (i in 0 until banks.length()) {
                val entry = banks.getJSONArray(i)
                val at = entry.getString(0).toInt(16)
                val data = ring(rom, at, entry.getInt(1), rom.getInt(at), false, false, false)
                val name = BombBase.cartridge(data)
                require(name !in art)
                art[name] = cellMap(data, colors)
            }
        }
        if (profile.optJSONObject("logo")?.optString("scene")=="grandTour")
            art["course"]=GrandTour.track(art)
        if (profile.optJSONObject("logo")?.optString("scene")=="runner")
            art["coin"]=RunnerPage.coin(art.getValue("coin"))
        if (profile.optJSONObject("logo")?.optString("scene")=="spiderDials")
            SpiderDials.prepare(art)
        if (profile.has("moveBook")) MoveBook.mirror(art)
        if (profile.has("instrument")) {
            // Optional layer. Never discard the ordinary page for a bad prompt or missing label.
            try {
                art.putAll(InstrumentPage.prepare(rom,profile.getString("instrument")=="town",
                    profile.optJSONObject("instrumentOffsets")) {
                        // Some hacks keep the interface bank uncompressed.
                        if (rom.getInt(it)==0x59617a30) yaz(rom,it) else rom.duplicate().apply { position(it) }.slice()
                    })
            } catch (_:Exception) { }
        }
        if (profile.has("podRace")) PodRace.decode(rom.duplicate(),profile,art)
        if (profile.has("campaign")) CampaignChart.prepare(rom, profile, art, work)
        if (!profile.has("chunks") && profile.optJSONObject("logo")?.has("resident")!=true) art.putAll(titlePictures(rom,profile,work))
        return art
    }

    private fun decodeBanks(rom:ByteBuffer,profile:JSONObject,work:PageWork?=null):MutableMap<String,Bitmap> {
        PageCaptions.prepare(rom, profile)
        TattleCard.prepare(rom, profile)
        TeamCard.prepare(rom, profile)
        MoveBook.prepare(rom, profile)
        val banks=profile.getJSONArray("banks")
        val result=mutableMapOf<String,Bitmap>()
        val palettes=mutableMapOf<String,ByteArray>()
        val masks=mutableMapOf<String,ByteBuffer>()
        for (i in 0 until banks.length()) {
            val bank=banks.getJSONObject(i)
            if (bank.optBoolean("riftArt")) {
                result.putAll(Rift.art(rom,bank.optBoolean("riftTitle"),bank.optBoolean("spaceDynamites")))
                continue
            }
            if (bank.optBoolean("offRoadArt")) {
                result.putAll(OffRoad.art(rom,bank.optBoolean("offRoadTitle")))
                continue
            }
            if (bank.optBoolean("chicagoArt")) {
                result.putAll(Chicago.art(rom,bank.optBoolean("chicagoTitle")))
                continue
            }
            if (bank.optBoolean("quizArt")) {
                result.putAll(Quiz.art(rom,bank.optBoolean("quizTitle")))
                continue
            }
            if (bank.optBoolean("ninthArt")) {
                result.putAll(Ninth.art(rom))
                continue
            }
            if (bank.optBoolean("sprintArt")) {
                result.putAll(Sprint.art(rom))
                continue
            }
            if (bank.optBoolean("hoopsArt")) {
                result.putAll(Hoops.art(rom,bank.optBoolean("hoopsTitle")))
                continue
            }
            if (bank.optBoolean("dogsArt")) {
                result.putAll(BlackDogs.art(rom,bank.optBoolean("dogsTitle")))
                continue
            }
            if (bank.optBoolean("hyperArt")) {
                result.putAll(Hyper.art(rom,bank.optBoolean("hyperTitle")))
                continue
            }
            if (bank.optBoolean("talismanArt")) {
                result.putAll(Talisman.art(rom,bank.optBoolean("talismanTitle")))
                continue
            }
            if (bank.optBoolean("iceArt")) {
                result.putAll(IceTime.art(rom,bank.optBoolean("iceTitle"),
                    bank.getInt("menuStart"),bank.getInt("hudStart"),
                    bank.optInt("hudLength",0x23f6b),bank.optInt("hudShift",0),bank.optInt("panelShift",0)))
                continue
            }
            if (bank.optBoolean("courtArt")) {
                result.putAll(CourtClock.art(rom,bank.optBoolean("courtTitle")))
                continue
            }
            if (bank.optBoolean("firstCourtArt")) {
                result.putAll(FirstCourt.art(rom,bank.optBoolean("firstCourtTitle")))
                continue
            }
            if (bank.optBoolean("snowGamesArt")) {
                val group=rom.duplicate().apply { position(bank.getString("offset").toInt(16)) }.slice()
                result.putAll(SnowGames.art(group,bank.optBoolean("snowGamesTitle"),bank.optBoolean("snowGamesJapan")))
                continue
            }
            if (bank.optBoolean("fifaTimeArt")) {
                result.putAll(FifaTime.art(rom,bank.optBoolean("fifaTimeTitle")))
                continue
            }
            if (bank.optBoolean("wrestleArt")) {
                result.putAll(Wrestle.art(rom,bank.optBoolean("wrestleTitle")))
                continue
            }
            if (bank.optBoolean("furryArt")) {
                val source = rom.duplicate()
                source.position(bank.getString("offset").toInt(16))
                result.putAll(Furry.art(source.slice(),bank.optBoolean("furryTitle")))
                continue
            }
            val start=bank.getString("offset").toInt(16)
            val map=bank.optJSONArray("mesh")
            if (work!=null && map!=null) {
                val level=packed(rom,start)
                val materials=packed(rom,bank.getString("materials").toInt(16))
                work.later[map.getString(0)]={ PageMesh.draw(mio(level,0),map,mio(materials,0),bank.optJSONArray("parts")) }
                continue
            }
            // A few areas have two maps. Compare a differing word in the live
            // texture with both cartridge versions, keeping the words in memory.
            bank.optJSONObject("samples")?.let { samples ->
                val maps=profile.getJSONArray("overworld")
                for (index in 0 until maps.length()) {
                    val entry=maps.getJSONArray(index)
                    val delta=samples.optInt(entry.getInt(0).toString(),-1)
                    if (delta<0) continue
                    val image=bank.getJSONArray("images").getJSONArray(index)
                    val offset=image.getString(1).toInt(16)
                    require(delta+4<=image.getInt(2)*image.getInt(3)/2)
                    entry.put(5,"sample$delta").put(6,rom.getInt(start+offset+delta))
                }
            }
            val decoded=when(bank.getString("codec")) {
                "blades" -> Blades.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "driveType" -> DriveTime.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "maddenType" -> MaddenDrive.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "stockPack" -> StockTrack.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "maddenFile" -> ByteBuffer.wrap(MaddenBank.unpack(rom,start,bank.getInt("length"),bank.getInt("size")))
                "driveFile" -> DriveTime.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "maddenLetters" -> MaddenBank.lettering(rom,start,bank.getInt("packed"),bank.getInt("unpacked"),
                    bank.getInt("skip"),bank.getInt("length"),bank.getInt("size"))
                "stadiumBout" -> {
                    StadiumArt.load(rom,result)
                    continue
                }
                "snoTiles" -> SnoCircuit.unpack(lzo(rom,start,bank.getInt("length"),bank.getInt("size")),bank)
                "puffRun" -> Townsville.unpack(rom,start,bank.getInt("width"),bank.getInt("height"),bank.optInt("mask"))
                "razorPack" -> RazorClock.unpack(rom,start)
                "huntPack" -> HuntBook.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "humanExs" -> PoleGrid.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "monacoMbm" -> MonacoPit.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "rallyLz" -> RallyTime.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "racdym" -> RacdymArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "rush-ring" -> RushBank.decode(rom,start,bank)
                "pokeLh" -> ForestHelper.unpack(rom,start)
                "golf-run" -> GolfBank.decode(rom,start,bank)
                "jaguar" -> CartridgeBank.jaguar(rom,start,bank.getInt("length"),bank.getInt("size"))
                "bolt" -> {
                    CommandDeck.load(rom,bank,profile,result)
                    continue
                }
                "treasure" -> TreasureArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "crayonBox" -> CrayonBox.load(rom,bank)
                "edl" -> WorldEdl.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "swd" -> PackedDirt.decode(rom,start,bank)
                "wormFont" -> ByteBuffer.wrap(WormCrates.font(rom,start,bank.getString("colours").toInt(16)))
                "temple" -> ByteBuffer.wrap(TempleTitle.unpack(rom,start,bank.getInt("length"),bank.getInt("size")))
                "smsr" -> Smsr.decode(rom,start,bank.getInt("size"))
                "tkmk" -> KartPicture.decode(rom,start,bank.getInt("length"))
                "jpeg" -> {
                    val n=bank.getInt("length")
                    require(start>=0 && n in 1..minOf(4194304,rom.limit()-start))
                    val bytes=ByteArray(n)
                    rom.duplicate().apply { position(start) }.get(bytes)
                    val info=android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes,0,n,info)
                    require(info.outMimeType=="image/jpeg" && info.outWidth in 1..2048 && info.outHeight in 1..2048)
                    require(info.outWidth==bank.getInt("width") && info.outHeight==bank.getInt("height"))
                    val frame=requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes,0,n))
                    result[bank.getString("key")]=if(bank.optBoolean("mastersMark")) WaialaeBoard.mastersMark(frame)
                    else bank.optJSONArray("crop")?.let {
                        val x=it.getInt(0)
                        val y=it.getInt(1)
                        Bitmap.createBitmap(frame,x,y,it.getInt(2)-x,it.getInt(3)-y)
                    } ?: frame
                    continue
                }
                "inningLz" -> InningLights.unpack(rom,bank)
                "lzhuf" -> Lzhuf.decode(rom,start,bank.getInt("size"),bank.optBoolean("zeroFill"))
                "nibble-lz" -> CartridgeBank.nibbleLz(rom,start,bank.getInt("length"),bank.getInt("size"))
                "vpk0" -> CartridgeBank.vpk(rom,start,bank.getInt("length"),bank.getInt("size"))
                "rle-font" -> {
                    var pos=start
                    val limit=bank.getInt("length")
                    require(limit in 1..(rom.limit()-start))
                    val wanted=bank.getString("letters")
                    val prefix=bank.optString("prefix")
                    for (ch in bank.getString("charset")) {
                        require(pos<=start+limit-8)
                        val width=rom.get(pos).toInt() and 255
                        val height=rom.get(pos+1).toInt() and 255
                        val drop=rom.get(pos+3).toInt()
                        val len=rom.getInt(pos+4)
                        require(width in 1..64 && height in 1..64 && len in 9..(start+limit-pos))
                        val end=pos+len
                        pos+=8
                        val pixels=IntArray(width*height)
                        var cursor=0
                        while(pos<end) {
                            val run=rom.get(pos++).toInt()
                            val count=(run and 15)+1
                            require(cursor+count<=pixels.size)
                            pixels.fill(Color.argb(run and 240,255,255,255),cursor,cursor+count)
                            cursor+=count
                        }
                        require(cursor==pixels.size)
                        if(ch !in wanted) continue
                        if(prefix.isEmpty()) result[ch.toString()]=Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
                        else {
                            // As low as the game draws it, with a clear edge for smooth scaling. An arrow has only the edge.
                            val top=1+drop.coerceAtLeast(0)
                            val framed=IntArray((width+2)*(height+top+1))
                            for(y in 0 until height) pixels.copyInto(framed,(y+top)*(width+2)+1,y*width,(y+1)*width)
                            result[prefix+ch]=Bitmap.createBitmap(framed,width+2,height+top+1,Bitmap.Config.ARGB_8888)
                        }
                    }
                    continue
                }
                "bitstream" -> {
                    result[bank.getString("key")]=PackedArt(rom).image(bank)
                    continue
                }
                "projection" -> {
                    result[bank.getString("key")]=PackedArt(rom).silhouette(bank)
                    continue
                }
                "indexed-deflate" -> { result.putAll(PageArt(rom,bank).decode()); continue }
                "race-huff" -> raceArt(rom,start,bank)
                "mio0" -> mio(rom,start)
                "edl-glyph" -> edlGlyph(rom,start,bank.getInt("length"))
                "wipe-cmp" -> WipeArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "rocketLz" -> RocketArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "signed-packets" -> CartridgeBank.packets(rom,start,bank.getInt("length"),bank.getInt("size"))
                "overdrive" -> OverdriveArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "crateHuff" -> CrateArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "goemon-pic" -> FestivalArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "clayRuns" -> ClayMold.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "clayLzw" -> ClayMold.lzw(rom,start,bank.getInt("length"),bank.getInt("size"))
                "stoneRuns" -> StoneGate.decode(rom,bank) { at,length,size -> rnc1(rom,at,length,size) }
                "ringTextures" -> RingTextures.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "puzzle-bff" -> PuzzleBff.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "crypt-lz" -> CryptLid.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "crypt-font" -> CryptLid.font(rom,start,bank.getInt("length"),bank.getInt("size"))
                "roadLz" -> RoadLz.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "field-ari" -> FieldCase.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "soldierPairs" -> soldierPairs(rom,start,bank.getInt("length"),bank.getInt("size"))
                "maze-bolt" -> MazeTreats.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "aidynNrv" -> AidynJournal.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "brick-jam" -> BrickGrid.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "turboBlocks" -> TurboBlocks.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "fla2" -> GloveArt.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "lzari" -> TankArchive.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "erz1" -> rnc1(rom,start,bank.getInt("length"),bank.getInt("size"),0x45525a01)
                "rnx1" -> readBlocks(rom,bank.getJSONArray("blocks"),true)
                "erz2" -> erz2(rom,bank.getJSONArray("blocks"))
                "rnc1" -> rnc1(rom,start,bank.getInt("length"),bank.getInt("size"))
                "rnc81" -> rnc1(rom,start,bank.getInt("length"),bank.getInt("size"),0x524e4381)
                "rnc2" -> rnc2(rom,start,bank.getInt("length"),bank.getInt("size"))
                "night30" -> NightWatch.unpack(rom,start,bank.getInt("size"),bank.getInt("length"))
                "rinkPack" -> RinkBoard.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "fairway" -> WaialaeBoard.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "rescueLz" -> RescueScope.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "cupTiles" -> CupPitch.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "dirtPack" -> DirtOrder.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "cupPack" -> CupBoard.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "ring-lz" -> ring(rom,start,bank.getInt("length"),bank.getInt("size"),bank.optBoolean("tagged"),bank.optBoolean("wideRing"),bank.optBoolean("zeroRing")).let { outer ->
                    // A picture can be packed once more inside its packed level: offset, length, size.
                    bank.optJSONArray("inside")?.let { ring(outer,it.getInt(0),it.getInt(1),it.getInt(2),false,true,bank.optBoolean("zeroRing")) } ?: outer
                }
                "yay" -> yay(rom,start)
                "cupRun" -> {
                    fun runs(part:JSONObject)=CupPitch.runs(rom,part.getString("offset").toInt(16),part.getInt("length"),part.getInt("size"),bank.optBoolean("longZeros"))
                    val sheet=runs(bank)
                    if (bank.has("screen")) CupPitch.screen(sheet,bank.getInt("screen"))
                    else ByteBuffer.wrap(bank.optJSONObject("colours")?.let { sheet+runs(it) } ?: sheet)
                }
                "deflate" -> inflate(rom,start,bank.getInt("length"),bank.getInt("size"))
                "packed-i4" -> {
                    val length=bank.getInt("length")
                    val size=bank.getInt("size")
                    require(size in 1..65536 && length in 2..65536 && length%2==0)
                    val decoded=ByteArray(size)
                    var dest=0
                    for (offset in 0 until length step 2) {
                        val token=rom.getShort(start+offset).toInt() and 65535
                        if (token>=32768) {
                            val back=(token and 32767) ushr 5
                            val run=(token and 31)*2
                            require(back in 1..dest && dest+run<=size)
                            repeat(run) {
                                decoded[dest]=decoded[dest-back]
                                dest++
                            }
                        } else {
                            require(dest+2<=size)
                            for (shift in 8 downTo 0 step 8) {
                                val v=token ushr shift
                                decoded[dest++]=(((v and 56) shl 2) or ((v and 7) shl 1)).toByte()
                            }
                        }
                    }
                    require(dest==size)
                    ByteBuffer.wrap(decoded)
                }
                "lzo" -> lzo(rom,start,bank.getInt("length"),bank.getInt("size"))
                "barrelLz" -> BarrelStack.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "fusePack" -> FuseClock.unpack(rom,start)
                "wormRun" -> WormRun.decode(rom,start,bank.getInt("length"),bank.getInt("size"))
                "airLh5" -> AirRider.unpack(rom,start,bank.getInt("length"),bank.getInt("size"))
                "yaz" -> yaz(rom,start)
                "gzip","deflate" -> {
                    val length=bank.getInt("length")
                    val size=bank.getInt("size")
                    require(size in 1..8388608 && length in 1..8388608)
                    val source=ByteArray(length)
                    rom.duplicate().apply { position(start) }.get(source)
                    val decoded=ByteArray(size)
                    if(bank.getString("codec")=="gzip") {
                        java.util.zip.GZIPInputStream(source.inputStream()).use { stream ->
                            java.io.DataInputStream(stream).readFully(decoded)
                            require(stream.read()==-1)
                        }
                    } else {
                        val inflater=java.util.zip.Inflater(true)
                        try {
                            inflater.setInput(source)
                            require(inflater.inflate(decoded)==size && inflater.finished())
                        } finally { inflater.end() }
                    }
                    // Alternating texture rows store each pair of 64-bit words reversed.
                    if(bank.has("swap")) {
                        val stride=bank.getInt("swap")
                        require(stride in 16..size && stride%16==0 && size%stride==0)
                        for(row in stride until size step 2*stride)
                            for(x in row until row+stride step 16)
                                for(k in x until x+8) {
                                    val tmp=decoded[k]
                                    decoded[k]=decoded[k+8]
                                    decoded[k+8]=tmp
                                }
                    }
                    ByteBuffer.wrap(decoded)
                }
                "raw" -> rom.duplicate().apply { position(start) }.slice()
                else -> error("unknown bank")
            }
            // PageArtwork already swaps the original resident chunks before slicing.
            val decodedBank=if (profile.has("artSha256")) decoded else CartridgeBank.swizzle(decoded,bank)
            if (bank.optBoolean("jetModel")) JetRace.badges(decodedBank,result)
            if (bank.optBoolean("summitMesh")) result["logo"]=Summit.mesh(decodedBank)
            if (bank.has("saveMask")) masks[bank.getString("saveMask")]=decodedBank.asReadOnlyBuffer()
            if (bank.has("snowSprite")) SnowTown.load(decodedBank,bank.getString("snowSprite"),result)
            bank.optJSONArray("pdText")?.let { PerfectFile.prepare(decodedBank.duplicate(),it,profile) }
            if (bank.optBoolean("pdModel")) result["logo"]=PerfectFile.logo(decodedBank.duplicate())
            if (bank.has("smashStage")) result[bank.getString("smashStage")]=SmashStage.stage(decodedBank.duplicate())
            if (bank.has("crateModel")) result[bank.getString("crateModel")]=CrateArt.model(decodedBank)
            if (bank.optBoolean("lair")) result["lair"]=LairView.render(decodedBank.duplicate())
            if (bank.optBoolean("spiralModel")) result["mountain"]=SpiralMountain.render(
                decodedBank.duplicate(),rom.duplicate(),bank.getString("spiralOverlay").toInt(16))
            if (bank.has("worldModel")) result["mountain"]=LevelPictures.ownWorld(
                profile.getJSONArray("worlds").getJSONArray(bank.getInt("worldModel")),rom.duplicate())
            if (bank.optBoolean("flightModel")) result["ship"]=FlightModel.render(decodedBank.duplicate())
            // Some CI8 tiles carry indices only. Their 256 colours live in another bank.
            bank.optJSONArray("savePalette")?.let { spec ->
                val offset=spec.getInt(1)
                require(offset in 0..(decodedBank.limit()-512))
                val palette=ByteArray(512)
                decodedBank.duplicate().apply { position(offset) }.get(palette)
                if (bank.optBoolean("rgb555Palette")) {
                    val colors=ByteBuffer.wrap(palette)
                    repeat(256) { i ->
                        val rgb=colors.getShort(2*i).toInt() and 65535
                        colors.putShort(2*i,if(i==0) 0 else ((rgb shl 1) or 1).toShort())
                    }
                }
                // Some games make the first RGBA5551 color opaque when loading the palette.
                if (spec.optBoolean(2)) palette[1]=(palette[1].toInt() or 1).toByte()
                palettes[spec.getString(0)]=palette
            }
            val data=if(bank.has("appendPalette")) {
                val n=decodedBank.limit()
                require(n in 1..1048576)
                val bytes=ByteArray(n+512)
                decodedBank.duplicate().apply { position(0) }.get(bytes,0,n)
                palettes.getValue(bank.getString("appendPalette")).copyInto(bytes,n)
                ByteBuffer.wrap(bytes)
            } else decodedBank
            if (bank.optBoolean("cityTitle")) result["logo"]=CityTerrain.logo(data)
            if (bank.has("powerDigit")) PowerMonitor.digits(data,bank.getInt("powerDigit"),result) { h,p ->
                tile(data,16,16,h,1,p)
            }
            bank.optJSONArray("bubbleTiles")?.let { BubblePress.pictures(data,it,result) }
            if (bank.optBoolean("visorLogo")) result["logo"]=RacingVisor.logo(data)
            if (bank.optBoolean("nightLogo")) result["logo"]=NightWatch.logo(rom.duplicate())
            if (bank.optBoolean("poolLogo")) {
                result["logo"]=WaterWorks.logo(data,bank.optString("meshStart","f81b8").toInt(16))
            }
            if (bank.optBoolean("skyLogo")) {
                val length=bank.getInt("length")
                require(length in 21..data.limit())
                result["logo"]=SkyTrial.logo(data.duplicate().apply { limit(length) })
            }
            if (bank.optBoolean("rushLogo")) result["logo"]=RushNeon.logo(data)
            if (bank.has("rushPath")) result[bank.getString("name")]=RushNeon.route(data,bank.getInt("rushPath"))
            if (bank.has("atlasSamples")) SpiritAtlas.prepare(data,bank,profile,result)
            if(bank.optBoolean("alleyLogo")) result["logo"]=AlleyFight.logo(data.duplicate().order(data.order()))
            if(bank.optBoolean("carrierModel")) result["logo"]=CarrierLaunch.model(data.duplicate().order(data.order()))
            if(bank.optBoolean("goldModel")) result["emblem"]=GoldBlades.emblem(data.duplicate().order(data.order()))
            bank.optJSONObject("areaTitle")?.let {
                OwnAreas.title(data, it, result, rom)
            }
            bank.optJSONArray("titleModel")?.let {
                val draw={
                    val image=TitlePixels.model(data,it.getInt(0),DrawCode.of(it.opt(1)))
                    Bitmap.createBitmap(image.pixels,image.width,image.height,Bitmap.Config.ARGB_8888)
                }
                result["logo"]=work?.cache?.picture("logo",draw) ?: draw()
            }
            // Without the scene the logo still stands on the page's background.
            if (bank.optBoolean("castle")) try {
                val sources = bank.optJSONArray("castleBanks")?.let { a ->
                    IntArray(a.length()) { a.getString(it).toInt(16) }
                }
                val place = bank.optJSONObject("castlePlace")?.let { p ->
                    fun all(key: String) = p.getJSONArray(key).let { a -> IntArray(a.length()) { a.getString(it).toInt(16) } }
                    CastleView.Place(all("lists"),p.getString("tower").toInt(16),p.getString("objects").toInt(16),all("trees"),DrawCode.of(p.opt("newer")))
                }
                fun draw(bank:(Int)->ByteBuffer)=
                    Bitmap.createBitmap(CastleView.render(sources,place,bank),CastleView.W,CastleView.H,Bitmap.Config.ARGB_8888)
                if (work==null) result["castle"]=draw { mio(rom,it) }
                else {
                    val kept=CastleView.banks(sources).associateWith { packed(rom,it) }
                    work.later["castle"]={ draw { mio(kept.getValue(it),0) } }
                }
            } catch (_:Exception) { }
            bank.optJSONArray("emblem")?.let {
                fun colours(key:String)=bank.optJSONArray(key)?.let { t -> IntArray(t.length()) { i -> t.getString(i).toInt(16) } }
                val tint=colours("emblemTint")
                // 0 says that this copy has no such part; its own changes put the place in.
                val mark=bank.optJSONArray("emblemMark")?.let { m -> IntArray(m.length()) { i -> m.getInt(i) } }?.takeIf { m -> m[0]>0 }
                val line=bank.optInt("emblemLine",0).takeIf { at -> at>0 } ?: -1
                val image=if (tint==null && it.length()==6) TitlePixels.emblem(data,it.getInt(0),it.getInt(1),it.getInt(2),it.getInt(3),it.getInt(4),disk=it.getInt(5))
                    else if (tint==null) TitlePixels.emblem(data,it.getInt(0),it.getInt(1),it.getInt(2),it.getInt(3),it.getInt(4))
                    else TitlePixels.emblem(data,it.getInt(0),it.getInt(1),it.getInt(2),it.getInt(3),it.getInt(4),tint,
                        mark=mark,line=line,lineTint=colours("emblemLineTint") ?: tint)
                result["logo"]=Bitmap.createBitmap(image.pixels,image.width,image.height,Bitmap.Config.ARGB_8888)
            }
            bank.optJSONArray("lineMap")?.let { result["plan"]=lineMap(data,it) }
            bank.optJSONArray("curves")?.let { curves ->
                val count=curves.getInt(0)
                val stride=curves.getInt(1)
                require(count in 1..32 && stride in 32..65536)
                val colors=intArrayOf(0,Color.BLACK,Color.WHITE,0xff636363.toInt())
                repeat(count) { index ->
                    val pixels=CourseCurve.indices(data,index*stride)
                    for (i in pixels.indices) pixels[i]=colors[pixels[i]]
                    result["track"+index]=Bitmap.createBitmap(pixels,64,64,Bitmap.Config.ARGB_8888)
                }
            }
            if (bank.has("dirtPath")) DirtTrack.route(data,bank.getInt("dirtPath"),result)
            bank.optJSONArray("waypoints")?.let { result["course"]=waypoints(data,it) }
            bank.optJSONArray("atlas")?.let { sheet ->
                val base=sheet.getInt(0)
                val pitch=sheet.getInt(1)
                val w=sheet.getInt(2)
                val h=sheet.getInt(3)
                require(w in 1..128 && h in 1..128 && pitch%w==0)
                for(group in 4 until sheet.length() step 2) {
                    sheet.getString(group).forEachIndexed { i,key ->
                        val cell=(sheet.getInt(group+1)+i)*w
                        val offset=base+cell/pitch*h*pitch+cell%pitch
                        var left=w
                        var right=0
                        var top=h
                        var bottom=0
                        val pixels=IntArray(w*h) { idx ->
                            val x=idx%w
                            val y=idx/w
                            val a=data.get(offset+y*pitch+x).toInt() and 255
                            if (a>0) {
                                left=minOf(left,x)
                                right=maxOf(right,x+1)
                                top=minOf(top,y)
                                bottom=maxOf(bottom,y+1)
                            }
                            Color.argb(a,255,255,255)
                        }
                        result[key.toString()]=Bitmap.createBitmap(pixels,top*w+left,w,right-left,bottom-top,Bitmap.Config.ARGB_8888)
                    }
                }
            }
            bank.optJSONArray("series")?.let { groups ->
                for(j in 0 until groups.length()) {
                    val g=groups.getJSONArray(j)
                    repeat(g.getInt(2)) { n ->
                        result[g.getString(0)+n]=tile(data,g.getString(1).toInt(16)+n*g.getInt(6),g.getInt(3),g.getInt(4),g.getInt(5))
                    }
                }
            }
            bank.optJSONArray("images")?.let { images ->
                for (j in 0 until images.length()) {
                    val row=images.getJSONArray(j)
                    val palette=if(row.isNull(5)) null else row.getString(5).toInt(16)
                    val little=row.getString(4)=="ci4le" || row.getString(4)=="ci8le"
                    val fmt=when(row.getString(4)) {
                        "rgb555le" -> -555
                        "rgb5551-opaque" -> -1025
                        "rgb5551-black" -> -1026
                        "ci4le" -> 1
                        "ci8le" -> 4
                        "i8-swap4" -> -64
                        "ci8-swap4" -> -648
                        "a5" -> -5
                        "ci8-rgb" -> -84
                        "ci8-rgba32" -> -832
                        "ci2le" -> -2
                        "rle-ci4" -> -16
                        "ia4" -> -4
                        "ia8" -> -8
                        "ia16" -> -116
                        else -> row.getInt(4)
                    }
                    val source=if(little) data.duplicate().order(java.nio.ByteOrder.LITTLE_ENDIAN) else data
                    val start=row.getString(1).toInt(16)
                    var im=bank.optJSONArray("terrainBands")?.let {
                        require(fmt==1024)
                        terrain(source,start,row.getInt(2),row.getInt(3),it)
                    } ?: tile(source,start,row.getInt(2),row.getInt(3),fmt,palette)
                    if(bank.optBoolean("rallyInk")) im=RallyCard.ink(im)
                    if(bank.optBoolean("shelterInk")) im=ShelterDoor.ink(im)
                    if(little && bank.has("glyphWidth")) {
                        val width=bank.getInt("glyphWidth")
                        require(width in 1..32 && im.height<=32)
                        im=Bitmap.createScaledBitmap(im,width*4,im.height*4,true)
                    }
                    if(bank.has("alpha")) {
                        val alpha=bank.getInt("alpha")
                        val mask=if (bank.has("alphaMask")) masks.getValue(bank.getString("alphaMask")) else data
                        require(alpha in 0..mask.limit()-(im.width*im.height+1)/2)
                        val px=IntArray(im.width*im.height)
                        im.getPixels(px,0,im.width,0,0,im.width,im.height)
                        // Some I4 masks retain the RDP word swap on odd rows.
                        val swapped=bank.optBoolean("alphaSwap")
                        require(!swapped || im.width%16==0)
                        for(i in px.indices) {
                            val offset=if(swapped && (i/im.width)%2==1) (i/2) xor 4 else i/2
                            val pair=mask.get(alpha+offset).toInt()
                            val value=(pair ushr (if(i%2==0) 4 else 0)) and 15
                            px[i]=(px[i] and 0xffffff) or ((17*value) shl 24)
                        }
                        im=Bitmap.createBitmap(px,im.width,im.height,Bitmap.Config.ARGB_8888)
                    }
                    if (bank.optBoolean("flipY")) {
                        val flip=android.graphics.Matrix().apply { setScale(1f,-1f) }
                        im=Bitmap.createBitmap(im,0,0,im.width,im.height,flip,false)
                    }
                    if (bank.optBoolean("mirrorX")) {
                        // A mirrored texture tile stores just the left half of the image.
                        val output=Bitmap.createBitmap(im.width*2,im.height,Bitmap.Config.ARGB_8888)
                        android.graphics.Canvas(output).apply {
                            drawBitmap(im,0f,0f,null)
                            scale(-1f,1f,im.width.toFloat(),0f)
                            drawBitmap(im,0f,0f,null)
                        }
                        im=output
                    }
                    val base=if(fmt==-8) bank.optJSONObject("ia8Bases")?.optJSONArray(row.optString(0)) else null
                    row.optJSONArray(6)?.takeIf { base==null }?.let { tint ->
                        val rgb=Color.rgb(tint.getInt(0),tint.getInt(1),tint.getInt(2))
                        val output=Bitmap.createBitmap(im.width,im.height,Bitmap.Config.ARGB_8888)
                        val paint=android.graphics.Paint().apply {
                            colorFilter=android.graphics.LightingColorFilter(rgb,0)
                        }
                        android.graphics.Canvas(output).drawBitmap(im,0f,0f,paint)
                        im=output
                    }
                    row.optJSONArray(7)?.let { box ->
                        im=Bitmap.createBitmap(im,box.getInt(0),box.getInt(1),box.getInt(2)-box.getInt(0),box.getInt(3)-box.getInt(1))
                    }
                    // IA8 supplies separate coverage and intensity. Interpolate
                    // from the environment colour to the image's own colour, or white, without changing alpha.
                    if(base!=null) {
                        val top=row.optJSONArray(6)
                        val px=IntArray(im.width*im.height)
                        im.getPixels(px,0,im.width,0,0,im.width,im.height)
                        for (i in px.indices) {
                            val intensity=Color.red(px[i])
                            fun component(c:Int):Int {
                                val low=base.getInt(c)
                                return low+((top?.getInt(c) ?: 255)-low)*intensity/255
                            }
                            px[i]=Color.argb(Color.alpha(px[i]),component(0),component(1),component(2))
                        }
                        im=Bitmap.createBitmap(px,im.width,im.height,Bitmap.Config.ARGB_8888)
                    }
                    // For two-colour I4 sprites, zero is clear and the other
                    // levels mix the primitive colour with the light foreground.
                    bank.optJSONObject("i4Bases")?.optJSONArray(row.optString(0))?.let { base ->
                        require(fmt==32)
                        val px=IntArray(im.width*im.height)
                        im.getPixels(px,0,im.width,0,0,im.width,im.height)
                        for(i in px.indices) {
                            val level=px[i] ushr 24
                            if(level==0) continue
                            fun component(c:Int):Int {
                                val low=base.getInt(c)
                                return low+(248-low)*level/255
                            }
                            px[i]=Color.rgb(component(0),component(1),component(2))
                        }
                        im=Bitmap.createBitmap(px,im.width,im.height,Bitmap.Config.ARGB_8888)
                    }
                    val keys=row.optJSONArray(0)
                    if (bank.optBoolean("goldInk")) {
                        val pixels=IntArray(im.width*im.height)
                        im.getPixels(pixels,0,im.width,0,0,im.width,im.height)
                        for ((i,c) in pixels.withIndex()) {
                            if (Color.green(c)<52) pixels[i]=Color.TRANSPARENT
                        }
                        im=Bitmap.createBitmap(pixels,im.width,im.height,Bitmap.Config.ARGB_8888)
                    }
                    if (bank.optBoolean("padGlyphs")) {
                        val padded=Bitmap.createBitmap(im.width+2,im.height+2,Bitmap.Config.ARGB_8888)
                        Canvas(padded).drawBitmap(im,1f,1f,null)
                        result["@padded/"+row.getString(0)]=padded
                    }
                    if(keys==null) result[row.getString(0)]=im
                    else {
                        val stride=im.width/keys.length()
                        for(k in 0 until keys.length()) result[keys.getString(k)]=Bitmap.createBitmap(im,k*stride,0,stride,im.height)
                    }
                }
            }
            bank.optJSONArray("mirror")?.let { keys ->
                for (k in 0 until keys.length()) {
                    val key=keys.getString(k)
                    val src=result.getValue(key)
                    val flip=android.graphics.Matrix().apply { setScale(-1f,1f) }
                    result[key]=Bitmap.createBitmap(src,0,0,src.width,src.height,flip,false)
                }
            }
            bank.optJSONArray("glyphs")?.let { glyphs ->
                // A font whose letters don't lie in a row says where each one is.
                val places=bank.optJSONArray("glyphAt")
                for (g in 0 until glyphs.length()) if (!glyphs.isNull(g))
                    result[glyphs.getString(g)]=tile(data,places?.getInt(g) ?: (g*512),16,16,1024)
                profile.optJSONObject("levelAreas")?.let { profile.put("areaNames", OwnAreas.names(rom, data, it, result)); OwnAreas.closeUp(result) }
                profile.optJSONObject("courseTable")?.let courses@{ layout ->
                    if (layout.optBoolean("kana")) {
                        CourseStars.prepareKana(rom, data, layout, result, profile)
                        return@courses
                    }
                    val text = if (layout.has("englishBank")) mio(rom, layout.getString("englishBank").toInt(16)) else data
                    profile.put("courseNames", PageCaptions.courses(rom, text, layout))
                    if (layout.has("stars")) profile.put("starNames", CourseStars.prepare(rom, data, layout, result, text))
                    // Letters missing from the HUD alphabet use the cartridge's dialog atlas.
                    val table = layout.getInt("font")
                    // The HUD mark is vertically centred. Course names use
                    // the dialog apostrophe, with its original top bearing and narrow advance.
                    val quote = CourseStars.apostrophe(alpha = CourseStars.alpha(data, table, 62, layout.has("englishBank")))
                    val gold = IntArray(quote.size) { Color.argb(quote[it] * 17, 255, 244, 97) }
                    result["'"] = Bitmap.createBitmap(gold, gold.size / 16, 16, Bitmap.Config.ARGB_8888)
                    for (code in listOf(19,26,31,33,35,111,159)) {
                        val key = when(code) { 111 -> ","; 159 -> "-"; else -> ('A'+(code-10)).toString() }
                        val glyph = CourseStars.alpha(data, table, code, layout.has("englishBank"))
                        val pixels = IntArray(256)
                        for (i in 0 until 128) {
                            val value = glyph[i]
                            val x = 7-i/16
                            val y = 15-i%16
                            for (dx in 0..1) pixels[y*16+2*x+dx] = Color.argb(value*17,255,244,97)
                        }
                        // Expand only the missing capitals. Sample the vertical HUD stroke
                        // for the highlight and shadow, leaving punctuation at its own baseline.
                        if (code < 36) {
                            val mask=pixels.copyOf()
                            val columns=mask.indices.filter { Color.alpha(mask[it])>0 }.map { it%16 }
                            val left=columns.min()
                            val span=columns.max()-left
                            val stroke=result.getValue("T")
                            // The J has no other HUD strokes. The right bevel alone
                            // makes its entire stem and hook dark against a sky.
                            val strokeX = if (code == 19) 6 else 8
                            for (y in 0..15) for (x in 0..15) {
                                var alpha=0
                                for (j in maxOf(2,y-1)..minOf(13,y+1)) for (i in maxOf(2,x-1)..minOf(13,x+1)) {
                                    val u=left+((i-2)*span+5)/11
                                    val v=3+((j-2)*9+5)/11
                                    alpha=maxOf(alpha,Color.alpha(mask[v*16+u]))
                                }
                                pixels[y*16+x]=(stroke.getPixel(strokeX,(y-1).coerceIn(0,13)) and 0xffffff) or (alpha shl 24)
                            }
                        }
                        result[key] = Bitmap.createBitmap(pixels,16,16,Bitmap.Config.ARGB_8888)
                    }
                }
            }
            if(bank.optBoolean("toyTitle")) {
                require(data.limit()==82440)
                val image=Bitmap.createBitmap(320,240,Bitmap.Config.ARGB_8888)
                val canvas=Canvas(image)
                repeat(40) { i ->
                    val piece=tile(data,520+i*2048,64,32,4,8)
                    canvas.drawBitmap(piece,(i%5)*64f,(i/5)*32f,null)
                }
                // Exclude the bright one-pixel rim before reflecting the sky.
                result["logo"]=Bitmap.createBitmap(image,1,1,318,238)
            }
            bank.optJSONArray("bikeWords")?.let { BikeConsole.words(data.duplicate(),it,result) }
            bank.optJSONArray("records")?.let { CourtRecords.lines(rom,data,it,result) }
            bank.optJSONArray("tiles")?.let {
                val n=it.getInt(0)
                val w=it.getInt(1)
                // Validate both the output and its complete RGBA16 source before allocation.
                require(n in 1..32 && w in 1..128)
                val side=n*w
                require(side<=1024 && side*side*2<=data.limit())
                val bg=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
                val canvas=android.graphics.Canvas(bg)
                repeat(n*n) { k -> canvas.drawBitmap(tile(data,k*w*w*2,w,w,1024),(k%n*w).toFloat(),(k/n*w).toFloat(),null) }
                result["bg"]=bg
            }
            bank.optJSONArray("mesh")?.let {
                result[it.getString(0)]=PageMesh.draw(data,it,mio(rom,bank.getString("materials").toInt(16)),bank.optJSONArray("parts"))
            }
        }
        result["smashSeal"]?.let { result["smashSeal"]=SmashStage.titleSeal(it) }
        profile.optJSONObject("combine")?.let { groups ->
            for (key in groups.keys()) {
                val parts=groups.getJSONArray(key)
                val layers=List(parts.length()) { i ->
                    val part=parts.getJSONArray(i)
                    val source=result.getValue(part.getString(0))
                    val image=if (part.length()==3) source else {
                        val w=part.getInt(3)
                        val h=part.getInt(4)
                        require(w in 1..2048 && h in 1..2048)
                        Bitmap.createScaledBitmap(source,w,h,true)
                    }
                    Triple(image,part.getInt(1),part.getInt(2))
                }
                val width=layers.maxOf { it.first.width+it.second }
                val height=layers.maxOf { it.first.height+it.third }
                require(width in 1..2048 && height in 1..2048)
                val target=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                val canvas=android.graphics.Canvas(target)
                for ((im,x,y) in layers) canvas.drawBitmap(im,x.toFloat(),y.toFloat(),null)
                result[key]=target
            }
        }
        if (profile.optJSONObject("logo")?.optString("scene")=="villageTalk") VillageTalk.prepare(result)
        if (profile.optJSONObject("logo")?.optString("scene")=="cityTerrain")
            result["tree"]=CityTerrain.tree(result.getValue("tree"))
        if (profile.has("trainingWalls")) {
            result["floor"]=CubeDuel.floor(rom,profile.getInt("trainingWalls"),result.getValue("tile"))
        }
        if (profile.has("routeName")) {
            CountryRun.prepare(rom,profile.getString("routeName").toInt(16),result)
        }
        if (profile.optBoolean("summitMap")) {
            result["haze"]=Bitmap.createScaledBitmap(result.getValue("world"),24,18,true)
        }
        if (profile.optString("scene")=="summit") {
            val strip=result.getValue("legend")
            result["legend"]=Bitmap.createBitmap(strip.width,strip.height+1,Bitmap.Config.ARGB_8888).also {
                Canvas(it).drawBitmap(strip,0f,1f,null)
            }
        }
        if (profile.optBoolean("battleBook")) BattleBook.prepare(result)
        if (profile.has("tattles")) TattleCard.letters(result)
        return result
    }
}
