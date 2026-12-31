package com.joeysretro.joey64.companion

import android.graphics.*
import kotlin.math.atan2

internal object ParcelRoute {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(i:Int,h:Int,x:Float,y:Float,w:Float,d:Float,top:Int=0) {
            val l=32*(i%4)
            val t=96+64*(i/4)+top
            c.drawBitmap(image,Rect(l,t,l+32,t+h),RectF(x,y,x+w,y+d),p)
        }
        for (i in 0..3) {
            tile(1,29,310f*i,0f,311f,380f)
            tile(when(i) { 0 -> 3; 3 -> 2; else -> 0 },27,310f*i,378f,311f,250f)
            tile(0,29,310f*i,627f,311f,230f)
            tile(4,32,310f*i,855f,311f,310f)
        }
        tile(5,32,105f,698f,164f,146f)
        tile(6,32,917f,691f,151f,151f)
        tile(7,32,1002f,42f,204f,204f)
        c.drawColor(0x480d1009)
        c.drawCenteredImage(image,Rect(0,0,128,96),620f,65f,1140f,855f,p)
    }

    // The two display buffers alternate. A tutorial message moves the three
    // parcel draws back by 0x268 bytes from their ordinary end positions.
    fun parcelFrame(v:Map<String,Int>):Int? {
        val b=when(v["buffer"]) {
            0x804438c0.toInt() -> 0
            0x80450900.toInt() -> 1
            else -> return null
        }
        for (k in 0..1) {
            val key="box$b$k"
            val address=v[key+"0"] ?: continue
            val offset=address-0x8061cb78.toInt()
            if (offset in 0 until 8192 && offset%1024==0 &&
                v[key+"1"]==address && v[key+"2"]==address) return offset/1024
        }
        return null
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key:String,src:Rect?,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),src,RectF(x,y,x+w,y+h),p)
        }
        for (i in 0..3) {
            val x=i*310f
            put("leaf",Rect(0,0,32,30),x,0f,311f,170f)
            put(if(i==0) "shell" else "shore",Rect(0,0,32,27),x,168f,311f,319f)
            put("sand",Rect(0,0,32,30),x,486f,311f,344f)
            put("water",null,x,829f,311f,310f)
        }
        put("star",null,917f,604f,157f,157f)
        put("flower",null,71f,72f,140f,140f)
        c.drawColor(0x650c181b)
        put("parcel",null,428f,250f,384f,384f)
        parcelFrame(v)?.let { frame ->
            val src=Rect(0,16*frame,16,16*frame+16)
            for (i in 0..2) put("boxes",src,252f+i*254f,832f,228f,228f)
        }
        // The HUD transform is in Y-up coordinates. Keep its bearing as the
        // camera turns, with the red tip facing inwards towards the parcel.
        val x=Float.fromBits(v.getValue("arrowX"))
        val y=Float.fromBits(v.getValue("arrowY"))
        c.save()
        c.translate(620f,435f)
        c.rotate(Math.toDegrees(atan2(x,y).toDouble()).toFloat())
        c.scale(.80f,.80f)
        val marker=art.getValue("chevron")
        c.drawBitmap(marker,Rect(9,0,23,19),RectF(-49f,-511f,49f,-426f),p)
        // Crop the yellow V along its diagonal, leaving the white backing off.
        for (i in 0..15) {
            val half=8f*(16-i)
            val top=-426f+7*i
            c.drawBitmap(marker,Rect(i,24+i,32-i,25+i),RectF(-half,top,half,top+7f),p)
        }
        c.restore()
    }
}
