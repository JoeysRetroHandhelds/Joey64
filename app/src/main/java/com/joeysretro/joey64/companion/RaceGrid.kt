package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect

@Suppress("UNUSED_PARAMETER")
internal object RaceGrid {
    private fun backdrop(c: Canvas, p: Paint) {
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        p.color = 0xff000000.toInt()
        c.drawRect(left,0f,right,1080f,p)
        for (y in listOf(0f,1008f)) {
            for (i in -28..27) {
                p.color = 0xff353546.toInt()
                val x = 620f+i*36
                val top = y+(i and 1)*36
                c.drawRect(x,top,x+36,top+36,p)
            }
        }
    }

    fun compose(mark:Bitmap):Bitmap {
        require(mark.width==520 && mark.height==25)
        val bytes=IntArray(13000)
        mark.getPixels(bytes,0,520,0,0,520,25)
        fun byte(i:Int)=bytes[i] and 255
        fun color(i:Int):Int {
            val v=byte(i)*256+byte(i+1)
            fun ch(n:Int)=((v shr n) and 31)*255/31
            return 0xff000000.toInt() or (ch(11) shl 16) or (ch(6) shl 8) or ch(1)
        }
        val sheet=IntArray(192*105)
        for(i in 0..6067) sheet[i/148*192+i%148]=if(byte(6752+i)==255) 0 else color(6240+byte(6752+i)*2)
        for(card in 0..2) for(i in 0..4095) {
            val base=2080*card
            val pair=byte(base+32+i/2)
            val index=if(i%2==0) pair shr 4 else pair and 15
            sheet[(41+i/64)*192+64*card+i%64]=color(base+2*index)
        }
        return Bitmap.createBitmap(sheet,192,105,Bitmap.Config.ARGB_8888)
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(1)
        backdrop(c,p)
        p.isFilterBitmap = true
        val left=c.clipBounds.left.toFloat()
        val right=c.clipBounds.right.toFloat()
        // Zoom into the cars, keeping the card lettering below the crop.
        for(i in -1..1) {
            val x=620f+640*i
            c.drawBitmap(mark,Rect(65,45,127,87),RectF(x-320,72f,x+320,508f),p)
        }
        p.color=0xb0000928.toInt()
        c.drawRect(left,72f,right,508f,p)
        c.drawCenteredImage(mark,Rect(0,0,148,41),620f,124f,1156f,320f,p)
        p.color=0xff313dc4.toInt()
        c.drawRect(c.clipBounds.left.toFloat(),508f,c.clipBounds.right.toFloat(),956f,p)
        for(i in 0..2) {
            val x=28f+i*400
            c.drawBitmap(mark,Rect(i*64,41,i*64+64,105),RectF(x,540f,x+384,924f),p)
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(1)
        backdrop(c,p)
        for (rank in 1..4) {
            val y = 220f*rank-10f
            val selected = rank==values.getValue("rank0")
            p.color = if (selected) 0xffee2449.toInt() else 0xff313dc4.toInt()
            c.drawRoundRect(40f,y-93,1200f,y+93,42f,42f,p)
            p.color = 0xff000000.toInt()
            c.drawRoundRect(50f,y-83,1190f,y+83,33f,33f,p)
            p.color = if (selected) 0xffee2449.toInt() else 0xff313dc4.toInt()
            c.drawRect(204f,y-83,214f,y+83,p)
        }
    }
}

