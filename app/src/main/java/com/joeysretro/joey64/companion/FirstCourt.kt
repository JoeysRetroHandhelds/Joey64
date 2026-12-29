package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import kotlin.math.*

internal object FirstCourt {
    private fun rgb(r:Int,g:Int,b:Int)=-0x1000000 or (r shl 16) or (g shl 8) or b

    // STF stores signed transform coefficients as 12-bit run/value pairs.
    private fun screen(rom:ByteBuffer,europe:Boolean):IntArray {
        val data=if(europe) CourtClock.decode(rom,0x50bb88,0x46998,8192*10,32)
            else CourtClock.decode(rom,0x509ff8,0x46a08,8192*10,32)
        require(data.getInt(0x324)==0x53544600)
        var bit=0x334*8
        val zig=(0..63).sortedBy {
            val diag=it/8+it%8
            diag*128+if(diag%2==0) -it else it
        }
        val basis=DoubleArray(64) {
            val f=it/8
            if(f==0) 1.0 else sqrt(2.0)*cos(PI*f*(it%8+0.5)/8)
        }
        val blocks=Array(6) { DoubleArray(64) }
        val tmp=DoubleArray(64)
        val pixels=IntArray(512*240)
        var index=0
        for(tile in 0 until 480) {
            blocks.forEach { it.fill(0.0) }
            while(index<384) {
                val pair=data.getShort(bit/8).toInt() and 65535
                val code=if(bit%8==0) pair ushr 4 else pair and 4095
                bit+=12
                index+=code ushr 8
                if(index<384) blocks[index/64][zig[index%64]]=code.toByte().toDouble()
                else require(code.toByte().toInt()==0)
                index++
            }
            index-=384
            for(block in blocks) {
                for(row in 0..7) for(x in 0..7) {
                    var sum=0.0
                    for(f in 0..7) sum+=block[row*8+f]*basis[f*8+x]
                    tmp[row*8+x]=sum
                }
                for(y in 0..7) for(x in 0..7) {
                    var sum=0.0
                    for(f in 0..7) sum+=tmp[f*8+x]*basis[f*8+y]
                    block[y*8+x]=sum
                }
            }
            for(y in 0..15) for(x in 0..15) {
                val l=128+blocks[y/8*2+x/8][y%8*8+x%8]
                val cr=blocks[4][y/2*8+x/2]
                val cb=blocks[5][y/2*8+x/2]
                fun channel(v:Double)=v.roundToInt().coerceIn(0,255)
                pixels[(tile/32*16+y)*512+tile%32*16+x]=rgb(
                    channel(l+1.402*cr),channel(l-.714*cr-.344*cb),channel(l+1.772*cb))
            }
        }
        return pixels
    }

    fun art(rom:ByteBuffer,title:Boolean):Map<String,Bitmap> {
        val europe=rom.get(0x3e).toInt()=='P'.code
        val px=screen(rom,europe)
        fun image(a:IntArray,w:Int)=Bitmap.createBitmap(a,w,a.size/w,Bitmap.Config.ARGB_8888)
        val wood=IntArray(296*38) { px[(202+it/296)*512+it%296] }
        for(i in px.indices) {
            val x=i%512
            val y=i/512
            if(y in 186..201 && x<316) px[i]=px[i+512*18]
            val fade=minOf(x,511-x,y,239-y)
            px[i]=(px[i] and 0xffffff) or (minOf(255,fade*14) shl 24)
        }
        val result=mutableMapOf("logo" to image(px,512),"wood" to image(wood,296))
        if(title) return result
        fun resource(block:Int)=if(europe) CourtClock.decode(rom,0xe1808,0x1dd2e8,8192,block)
            else CourtClock.decode(rom,0xdfc98,0x1dd2cc,8192,block)
        val dial=resource(208)
        val palette=resource(246)
        fun color(i:Int):Int {
            val n=palette.getShort(0x547+i*2).toInt()
            fun ch(s:Int)=(n shr s and 31)*255/31
            return rgb(ch(11),ch(6),ch(1))
        }
        val masks=intArrayOf(63,6,91,79,102,109,125,7,127,111)
        for(seconds in 0..24) {
            val face=IntArray(1024) { i ->
                val x=if(i%32<16) i%32 else i%32-13
                val y=i/32
                val digit=if(i%32<16) seconds/10 else seconds%10
                val segment=when {
                    x in 6..12 && y<=5 || y==4 -> 0
                    x in 6..12 && y>=26 || y==27 -> 3
                    x in 6..12 && y==15 || y==16 -> 6
                    x>=11 -> if(y<16) 1 else 2
                    else -> if(y<16) 5 else 4
                }
                val idx=dial.get(0xcb6+(31-y)*32+i%32).toInt() and 255
                color(when {
                    idx!=130 -> idx
                    masks[digit] and (1 shl segment)!=0 -> 116
                    else -> 88
                })
            }
            result["t$seconds"]=image(face,32)
        }
        return result
    }
    // The console displays the 512x240 framebuffer at 4:3.
    private fun floor(c:Canvas,art:Map<String,Bitmap>,p:Paint) {
        p.alpha=132
        c.drawBitmap(art.getValue("wood"),null,RectF(-3600f,0f,4812.63f,1080f),p)
        p.alpha=255
    }
    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        floor(c,art,p)
        c.drawBitmap(art.getValue("logo"),null,RectF(160f,0f,1080f,690f),p)
        c.drawBitmap(art.getValue("t${values.getValue("shot")}"),null,RectF(450f,712f,790f,1052f),p)
    }
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        floor(c,art,p)
        c.drawBitmap(mark,null,RectF(20f,90f,1220f,990f),p)
    }
}
