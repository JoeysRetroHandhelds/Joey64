package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object IvoryBoard {
    // The title uses eighty RGBA16 tiles and seventeen RGBA32 letter sprites.
    // Keep the bytes in an I8 sheet so the two formats can be decoded together.
    fun compose(mark:Bitmap):Bitmap {
        val sheet = IntArray(512*480)
        mark.getPixels(sheet,0,512,0,0,512,480)
        fun byte(i:Int) = sheet[i] and 255
        val pixels = IntArray(320*240) { i ->
            val x=i%320
            val y=i/320
            val p=2*((y/32*10+x/32)*1024+y%32*32+x%32)
            val v=byte(p)*256+byte(p+1)
            fun channel(s:Int) = (v ushr s and 31)*255/31
            0xff000000.toInt() or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        val left=intArrayOf(37,37,66,77,99,120,140,160,183,183,201,218,232,246,232,232,254,254)
        val top=intArrayOf(9,41,26,26,30,30,29,32,14,46,33,28,30,29,50,82,50,82)
        for (i in left.indices) {
            // The two S glyphs share a texture.
            val tile=if (i<13) i else i-1
            for (y in 0..31) for (x in 0..31) {
                val src=(320+tile/4*32+y)*512+tile%4*128+4*x
                val dst=(top[i]+y)*320+left[i]+x
                val a=byte(src+3)
                fun over(c:Int,s:Int)=(byte(src+c)*a+(pixels[dst] ushr s and 255)*(255-a)+127)/255
                pixels[dst]=0xff000000.toInt() or (over(0,16) shl 16) or (over(1,8) shl 8) or over(2,0)
            }
        }
        return Bitmap.createBitmap(pixels,320,240,Bitmap.Config.ARGB_8888)
    }

    private fun board(c:Canvas) {
        c.drawColor(0xff432211.toInt())
        val p = Paint()
        p.color=0xff78401b.toInt()
        for (x in -9..8) for (y in 0..9) if ((x+y)%2==0) {
            val l=620f+x*108
            c.drawRect(l,y*108f,l+108,y*108f+108,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        board(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.color=0xffe3b055.toInt()
        c.drawRect(20f,88f,1220f,992f,p)
        c.drawBitmap(mark,null,RectF(28f,96f,1212f,984f),p)
    }

    private val letters = java.util.WeakHashMap<Bitmap,Pair<Bitmap,Bitmap>>()

    private fun ink(src:Bitmap):Pair<Bitmap,Bitmap> = synchronized(letters) {
        letters.getOrPut(src) {
            val pixels=IntArray(64)
            src.getPixels(pixels,0,8,0,0,8,8)
            fun tint(color:Int) = Bitmap.createBitmap(
                IntArray(64) { if ((pixels[it] and 255)>128) color else 0 },
                8,8,Bitmap.Config.ARGB_8888
            )
            tint(0xff24150d.toInt()) to tint(0xfffff3ce.toInt())
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        board(c)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        p.color=0xffe6b552.toInt()
        c.drawRect(108f,28f,1132f,1052f,p)
        p.color=0xff24150d.toInt()
        c.drawRect(115f,35f,1125f,1045f,p)
        // Display order starts at a8. A piece in the player's hand leaves its square empty.
        for (i in 0..63) {
            val x=186f+124*(i%8)
            val y=106f+124*(i/8)
            if ((i%8+i/8)%2==0) {
                p.color=0xffd7aa70.toInt()
                c.drawRect(x-62,y-62,x+62,y+62,p)
            } else {
                c.drawBitmap(art.getValue("w"),null,RectF(x-62,y-62,x+62,y+62),p)
            }
            val code=values.getValue("s$i")
            if (code==0) continue
            val white=code<128
            val glyph=ink(art.getValue(" PNBRQK"[code and 7].toString()))
            p.color=0xff180e09.toInt()
            c.drawCircle(x,y,54f,p)
            p.color=if (white) 0xffbc8845.toInt() else 0xffdda854.toInt()
            c.drawCircle(x,y,51f,p)
            p.color=if (white) 0xffffefc5.toInt() else 0xff251613.toInt()
            c.drawCircle(x,y,47f,p)
            c.drawBitmap(if (white) glyph.first else glyph.second,null,RectF(x-28,y-28,x+36,y+36),p)
        }
    }
}
