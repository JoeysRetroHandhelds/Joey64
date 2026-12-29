package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object JetRace {
    // The badge is drawn with a display list. Project only the flat front faces.
    fun badges(source:ByteBuffer,art:MutableMap<String,Bitmap>) {
        val data=source.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(data.limit()>=0x2200)
        fun short(i:Int)=data.getShort(i).toInt()
        fun color(i:Int):Int {
            val v=short(i)
            fun channel(n:Int)=((v shr n) and 31)*255/31
            return Color.rgb(channel(11),channel(6),channel(1))
        }
        val ring=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888)
        val c=Canvas(ring)
        val paint=Paint()
        val face=Path()
        // The first vertex load points to the start of the checked model.
        // Regional releases load the same vertices at different addresses.
        val origin=data.getInt(0xe1c)
        require(data.getInt(0xe18) ushr 24==1 && origin ushr 23==0x100 && origin and 7==0)
        var base=-1
        var count=0
        var triangles=0
        for(i in 0xe18 until 0x11b8 step 8) {
            val op=data.getInt(i)
            when(op ushr 24) {
                1 -> {
                    base=data.getInt(i+4)-origin
                    count=(op ushr 12) and 255
                    require(count in 1..32 && base in 0..(0xbc0-16*count))
                    if(base==0x800) {
                        art["empty"]=ring.copy(Bitmap.Config.ARGB_8888,false)
                        paint.color=color(0xd70+26)
                    } else if(base==0) paint.color=color(0xbc0+18)
                }
                6 -> for(word in intArrayOf(op,data.getInt(i+4))) {
                    triangles++
                    face.rewind()
                    var front=true
                    for(shift in 16 downTo 0 step 8) {
                        val vertex=(word ushr shift) and 255
                        require(vertex%2==0 && vertex/2<count)
                        val v=base+8*vertex
                        if(short(v+4)!=-9) front=false
                        val x=128+2f*short(v)
                        val y=128-2f*short(v+2)
                        if(shift==16) face.moveTo(x,y) else face.lineTo(x,y)
                    }
                    face.close()
                    if(front) c.drawPath(face,paint)
                }
            }
        }
        require(triangles==164 && "empty" in art)
        art["charge"]=ring
    }

    private fun backdrop(c:Canvas):Paint {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        ink.shader=RadialGradient(620f,448f,1020f,0xff263753.toInt(),0xff030512.toInt(),Shader.TileMode.CLAMP)
        c.drawPaint(ink)
        ink.shader=null
        return ink
    }

    private fun box(x:Float,y:Float,w:Float,h:Float)=RectF(x-w/2,y-h/2,x+w/2,y+h/2)

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val ink=backdrop(c)
        val span=maxOf(1440f,c.clipBounds.width().toFloat())
        ink.alpha=198
        c.drawBitmap(art.getValue("course"),null,box(620f,540f,span,span*.75f),ink)
        ink.alpha=255
        val w=minOf(1550f,c.clipBounds.width()*.91f)
        c.drawBitmap(mark,null,box(620f,540f,w,w*mark.height/mark.width),ink)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val ink=backdrop(c)
        val position=values.getValue("position")
        if(position!=values.getValue("rank")) return
        val flare=art.getValue("flare")
        ink.alpha=84
        c.drawBitmap(flare,null,box(620f,427f,1590f,1590f),ink)
        ink.alpha=255
        fun glyph(key:String,y:Float,k:Float) {
            val image=art.getValue("@padded/"+key)
            c.drawBitmap(image,null,box(620f,y,k*image.width,k*image.height),ink)
        }
        glyph("place",143f,14f)
        ink.colorFilter=PorterDuffColorFilter(0xffff8000.toInt(),PorterDuff.Mode.MULTIPLY)
        glyph(position.toString(),454f,20f)
        ink.colorFilter=null
        for(i in 0..2) {
            val full=i<values.getValue("stock")
            ink.alpha=if(full) 255 else 108
            c.drawBitmap(art.getValue(if(full) "charge" else "empty"),null,
                box(310f+310*i,861f,240f,240f),ink)
        }
    }
}
