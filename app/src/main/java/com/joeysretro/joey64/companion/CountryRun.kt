package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object CountryRun {
    private const val scale=12.6f
    internal fun carX(bits:Int)=620+(1-Float.fromBits(bits)*.0115f)*scale
    internal fun carY(bits:Int)=635+(3+Float.fromBits(bits)*.0115f)*scale
    // The sequel's map uses a different origin and the positive world X axis.
    private const val circuitScale=15f
    internal fun circuitX(bits:Int)=620+(18.5f+Float.fromBits(bits)*.0105f)*circuitScale
    internal fun circuitY(bits:Int)=540+(-5.5f+Float.fromBits(bits)*.0105f)*circuitScale
    // Read the terminated course name from the menu table, in the menu's font.
    fun prepare(rom:ByteBuffer,offset:Int,art:MutableMap<String,Bitmap>) {
        val data=rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        val type=art.getValue("type")
        val plate=art.getValue("plate")
        val out=Bitmap.createBitmap(162,36,Bitmap.Config.ARGB_8888)
        val c=Canvas(out)
        fun panel(l:Int,r:Int,x:Int) {
            c.drawBitmap(plate,Rect(l,0,r,32),Rect(x,2,x+r-l,34),null)
        }
        panel(48,64,1)
        for(i in 0..3) panel(0,32,17+i*32)
        panel(32,48,145)
        val ink=Paint().apply {
            colorFilter=PorterDuffColorFilter(0xffffa000.toInt(),PorterDuff.Mode.MULTIPLY)
        }
        val cell=type.width/16
        val count=if (cell==16) 9 else 7
        val step=if (count==9) 16 else 15
        val start=(out.width-(count-1)*step-cell)/2
        for(i in 0 until count) {
            val slot=data.getShort(offset+i*2).toInt()
            require(slot in 0 until type.height/16*16)
            val x=slot%16*cell
            val y=slot/16*16
            val left=start+step*i
            c.drawBitmap(type,Rect(x,y,x+cell,y+16),Rect(left,10,left+cell,26),ink)
        }
        require(data.getShort(offset+2*count).toInt()==-1)
        art["sign"]=out
        for(key in listOf("player","rival")) {
            val dot=Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888)
            Canvas(dot).drawBitmap(art.getValue(key),Rect(2,0,8,6),Rect(1,1,7,7),null)
            art[key]=dot
        }
    }

    private fun box(x:Float,y:Float,w:Float,h:Float)=RectF(x-w/2,y-h/2,x+w/2,y+h/2)
    private fun backdrop(c:Canvas,sky:Bitmap,alpha:Int):Paint {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        val w=maxOf(1440f,c.clipBounds.width().toFloat())
        c.drawBitmap(sky,null,box(620f,540f,w,.75f*w),ink)
        c.drawColor(Color.argb(alpha,6,14,31))
        return ink
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val ink=backdrop(c,art.getValue("@title/stands"),60)
        val w=minOf(1520f,c.clipBounds.width()*.91f)
        c.drawBitmap(mark,null,box(620f,524f,w,w*mark.height/mark.width),ink)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val ink=backdrop(c,art.getValue("stands"),184)
        val circuit="roster" in values
        if(!circuit) c.drawBitmap(art.getValue("sign"),null,box(620f,120f,810f,180f),ink)
        val track=art.getValue("country")
        val side=64*(if(circuit) circuitScale else scale)
        // Shift the markers with the course so they keep their map coordinates.
        val center=PageInk.start(track,620f,side)+side/2
        c.drawBitmap(track,null,box(center,if(circuit) 540f else 635f,side,side),ink)
        // Draw the player's marker last, including when cars share a map pixel.
        for(i in 5 downTo 0) {
            val bx=values.getValue("x$i")
            val bz=values.getValue("z$i")
            val x=if(circuit) circuitX(bx) else carX(bx)
            val y=if(circuit) circuitY(bz) else carY(bz)
            val dot=art.getValue(if(i==0) "player" else "rival")
            val size=if(i==0) 92f else 60f
            c.drawBitmap(dot,null,box(x+(center-620f),y,size,size),ink)
        }
    }
}
