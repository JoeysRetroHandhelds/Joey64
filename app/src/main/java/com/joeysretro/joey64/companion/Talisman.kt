package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object Talisman {
    // As in PageBanks.rnc1, with a larger limit for the 640-wide menu.
    private fun rnc1(src:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(size in 1..154136 && start>=0 && length in 18..(src.limit()-start))
        require(src.getInt(start)==0x524e4301 && src.getInt(start+4)==size &&
                src.getInt(start+8)==length-18)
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
        require(bits(2)==0)
        val out=ByteArray(size)
        var cursor=0
        repeat(src.get(start+17).toInt() and 255) {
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
        }
        require(cursor==size)
        return ByteBuffer.wrap(out)
    }


    fun art(source:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        val rom=source.duplicate().order(ByteOrder.BIG_ENDIAN)
        val pal=rom.get(0x3e).toInt()=='P'.code
        fun block(start:Int,n:Int)=rnc1(rom,start,18+rom.getInt(start+8),n)
        fun image(data:ByteBuffer,start:Int,w:Int,h:Int,palette:Int,ci8:Boolean=false,pad:Int=0):Bitmap {
            val stride=w+2*pad
            val pixels=IntArray(stride*(h+2*pad))
            for(i in 0 until w*h) {
                val idx=if(ci8)data.get(start+i).toInt() and 255 else
                    (data.get(start+i/2).toInt() shr (4-4*(i%2))) and 15
                val color=data.getShort(palette+idx*2).toInt()
                fun channel(s:Int)=(color shr s and 31)*255/31
                if(color and 1!=0)pixels[(i/w+pad)*stride+i%w+pad]=-0x1000000 or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
            }
            return Bitmap.createBitmap(pixels,stride,h+2*pad,Bitmap.Config.ARGB_8888)
        }
        val mark=image(block(if (pal) 0xaf089a else 0xb032f6,21816),24,304,70,24+304*70,true,1)
        val result=mutableMapOf("stone" to image(block(if (pal) 0xa9a950 else 0xaef376,154136),24,640,240,0x25818,true),"mark" to mark)
        if(title) {
            result["logo"]=mark
            return result
        }
        val font=block(if (pal) 0xb39716 else 0xb36ad0,3048)
        for(i in 0..10) {
            val meta=8+i*7
            val start=if(i==0)120 else font.getInt(meta-4) and 0xffffff
            result[if(i==10)"endless" else i.toString()]=image(font,start,font.get(meta+1).toInt(),font.get(meta+2).toInt(),88,pad=1)
        }
        val hud=block(if (pal) 0xad29d8 else 0xb03010,4280)
        result["left"]=image(hud,24,160,20,0x658)
        result["right"]=image(hud,0x688,160,20,0xcc8)
        result["blue"]=image(hud,0xcf8,16,5,0xf30)
        result["red"]=image(hud,0xd50,16,5,0xe80)
        return result
    }

    private fun scene(c:Canvas,art:Map<String,Bitmap>,p:Paint,center:Float,scale:Float) {
        // The menu stores 640 horizontal samples per 240-line field.
        val w=maxOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("stone"),null,RectF(620-w,540-w*.75f,620+w,540+w*.75f),p)
        c.drawBitmap(art.getValue("mark"),null,RectF(620-153*scale,center-72*scale,620+153*scale,center+72*scale),p)
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        scene(c,art,p,230f,2.6f)
        // Practice, and a round length of INF, have no clock: the game shows its own sign there.
        val seconds=values.getValue("seconds")
        val digits=if(seconds<0) listOf(art.getValue("endless")) else seconds.toString().map { art.getValue(it.toString()) }
        val size=11f
        val gap=32f
        val row=PageStrip(c,p)
        var x=0f
        for(pic in digits) {
            val half=pic.height*7.8f
            row.tile(pic,x,598-half,pic.width*size,2*half)
            x+=(pic.width-2)*size+gap
        }
        row.draw(620f)
        fun blade(key:String,gem:String,left:Float,start:Float,ratio:Float,reverse:Boolean) {
            val scale=3.6f
            val edge=left+start*scale
            val end=edge+101*scale
            p.color=0xff440b12.toInt()
            c.drawRect(edge,875f,end,898f,p)
            val filled=101*ratio*scale
            val a=if(reverse)end-filled else edge
            for(i in 0..2) {
                p.color=intArrayOf(0xffffe789.toInt(),0xffffb526.toInt(),0xffde720a.toInt())[i]
                c.drawRect(a,875f+8*i,a+filled,883f+8*i,p)
            }
            c.drawBitmap(art.getValue(key),null,RectF(left,818f,left+160*scale,962f),p)
            val gx=left+(if(reverse)116 else 29)*scale
            c.drawBitmap(art.getValue(gem),null,RectF(gx,868.4f,gx+16*scale,904.4f),p)
        }
        blade("left","blue",26f,42f,Float.fromBits(values.getValue("left")),false)
        blade("right","red",638f,17f,Float.fromBits(values.getValue("right")),true)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        scene(c,art,Paint(Paint.FILTER_BITMAP_FLAG),540f,3.88f)
    }
}
