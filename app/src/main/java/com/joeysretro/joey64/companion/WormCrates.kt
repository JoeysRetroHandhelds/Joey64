package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Rect
import java.nio.ByteBuffer

@Suppress("UNUSED_PARAMETER")
internal object WormCrates {
    /** The letters of a font file, one byte a pixel, then its 256 colours as the game rounds them. */
    fun font(rom: ByteBuffer, start: Int, colours: Int): ByteArray {
        require(rom.getInt(start)==0x464e541a && colours in 0..rom.limit()-768)
        fun short(at: Int)=(rom.get(at).toInt() and 255) or ((rom.get(at+1).toInt() and 255) shl 8)
        val table=start+512
        val count=short(table-2)
        require(count in 1..255)
        val size=(0 until count).maxOf { i ->
            val at=table+12*i
            short(at+8)+short(at+4)*short(at+6)
        }
        val out=ByteArray(size+512)
        rom.duplicate().apply { position(table+12*count) }.get(out,0,size)
        for (i in 1..255) {
            val (r,g,b)=(0..2).map { minOf(31,((rom.get(colours+3*i+it).toInt() and 255)+4)/8) }
            val color=(r shl 11) or (g shl 6) or (b shl 1) or 1
            out[size+2*i]=(color shr 8).toByte()
            out[size+2*i+1]=color.toByte()
        }
        // The first one is the black around each letter.
        out[size+1]=1
        return out
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(0).apply { isFilterBitmap = true }
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        if (left < -100f) c.drawBitmap(mark,Rect(0,0,1,240),RectF(left,0f,-100f,1080f),p)
        if (right > 1340f) c.drawBitmap(mark,Rect(319,0,320,240),RectF(1340f,0f,right,1080f),p)
        c.drawBitmap(mark,null,RectF(-100f,0f,1340f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(0)
        fun box(x: Float, y: Float, w: Float, h: Float, color: Long) {
            p.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,0f,0f,p)
        }
        box(c.clipBounds.left.toFloat(),0f,(c.clipBounds.right-c.clipBounds.left).toFloat(),1080f,0xff370000)
        for (team in 0..1) {
            val x = 18f+620*team
            val tint = if (team==0) 0xffed4432 else 0xff527aef
            box(x,32f,584f,1016f,0xff000000)
            for (y in listOf(43f,1030f)) {
                for (i in 0..22) box(x+10+i*25,y,14f,7f,0xffefa625)
            }
            box(x+44,296f,496f,48f,0xff292328)
            val amount = values.getValue("bar$team")
            if (amount>0) box(x+44,296f,496f*amount/400,48f,tint)
            for (i in 1..4) {
                val y = 315f+153*i
                box(x+24,y-73,536f,4f,0xff392e29)
                box(x+25,y-29,10f,58f,tint)
            }
        }
    }
}

