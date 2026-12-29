package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object CoastRally {
    // Orthographic front view of the verified resident title mesh. The lower
    // word is a stencil: its triangles describe the spaces between letters.
    fun compose(mark: Bitmap, address: Int): Bitmap {
        // The Japanese cartridge uses a single indexed picture instead of lists.
        if (mark.width==400 && mark.height==300) return Bitmap.createBitmap(mark,48,30,304,240)
        require(mark.width==256 && mark.height==124)
        val src=IntArray(256*124)
        mark.getPixels(src,0,256,0,0,256,124)
        fun byte(at:Int)=src[at-0xb0900] and 255
        fun short(at:Int)=((byte(at) shl 8) or byte(at+1)).toShort().toInt()
        val out=IntArray(1800*440)
        for (y in 215..412) for (x in 206..1683) {
            out[y*1800+x]=if (((x/290+(y-211)/103) and 1)==0) 0xff9f13e8.toInt() else 0xff49158c.toInt()
        }
        val px=IntArray(32)
        val py=IntArray(32)
        fun triangle(at:Int, layer:Int) {
            val a=byte(at)/2
            val b=byte(at+1)/2
            val d=byte(at+2)/2
            fun edge(i:Int,j:Int,x:Int,y:Int)=(px[j]-px[i])*(y-py[i])-(py[j]-py[i])*(x-px[i])
            val area=edge(a,b,px[d],py[d])
            if (area==0) return
            val x0=minOf(px[a],px[b],px[d]).coerceAtLeast(0)
            val x1=maxOf(px[a],px[b],px[d]).coerceAtMost(1799)
            for (y in minOf(py[a],py[b],py[d]).coerceAtLeast(0)..maxOf(py[a],py[b],py[d]).coerceAtMost(439)) {
                val color=when {
                    layer==0 -> 0
                    layer==2 -> 0xffa76b3d.toInt()
                    y<99 -> 0xffe6ca8f.toInt()
                    y<127 -> 0xff766544.toInt()
                    else -> 0xffffefcb.toInt()
                }
                for (x in x0..x1) {
                    val u=edge(a,b,x,y)
                    val v=edge(b,d,x,y)
                    val w=edge(d,a,x,y)
                    if (minOf(u,v,w)>=0 || maxOf(u,v,w)<=0) out[y*1800+x]=color
                }
            }
        }
        val lists=intArrayOf(0xb09e0,0xb0d48,0xb0e80,0xb0f88,0xb1058,0xb1110,
            0xb11c8,0xb1280,0xb1660,0xb3c90,0xb3dc0,0xb3f30)
        for ((index,start) in lists.withIndex()) {
            val layer=if (index<8) 0 else if (index==8) 1 else 2
            for (at in start until 0xb4a70 step 8) {
                when (byte(at)) {
                    0xb8 -> break
                    4 -> {
                        // List positions are relative to the same bank in both releases.
                        val pointer=(byte(at+5) shl 16) or (short(at+6) and 65535)
                        val base=pointer-address+0xb0900
                        for (i in 0 until (byte(at+2) shr 2)) {
                            val slot=byte(at+1)/2+i
                            px[slot]=900+short(base+16*i+2)
                            py[slot]=240-short(base+16*i+4)
                        }
                    }
                    0xb1 -> { triangle(at+1,layer); triangle(at+5,layer) }
                    0xbf -> triangle(at+5,layer)
                }
            }
        }
        return Bitmap.createBitmap(out,1800,440,Bitmap.Config.ARGB_8888)
    }

    private fun flags(c: Canvas) {
        val p=Paint(1)
        p.color=0xff09081a.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),0f,c.clipBounds.right.toFloat(),1080f,p)
        for (i in -16..15) for (j in 0..16) {
            if ((i+j) and 1==0) {
                p.color=if (j==0 || j==16) 0xff531294.toInt() else 0xff191630.toInt()
                c.drawRect(620f+i*68,4f+j*64,688f+i*68,68f+j*64,p)
            }
        }
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        flags(c)
        val p=Paint(1)
        p.isFilterBitmap=true
        val w=minOf(890f,(c.clipBounds.right-c.clipBounds.left-32)*.5f,500f*mark.width/mark.height)
        val h=w*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(620-w,540-h,620+w,540+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        flags(c)
    }
}

