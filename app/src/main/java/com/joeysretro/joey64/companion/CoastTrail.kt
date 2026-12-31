package com.joeysretro.joey64.companion

import android.graphics.*

internal object CoastTrail {
    private const val scale=13.6f
    internal fun bikeX(bits:Int)=640+Float.fromBits(bits)*scale/256
    internal fun bikeY(bits:Int)=562+Float.fromBits(bits)*scale/256
    // Four IA8 strips and all 36 RGBA16 panorama tiles, checked together.
    fun compose(sheet:Bitmap):Bitmap {
        val raw=IntArray(384*424)
        sheet.getPixels(raw,0,384,0,0,384,424)
        fun byte(i:Int)=raw[i] and 255
        fun layer(offset:Int):Bitmap {
            val pixels=IntArray(320*48) { i ->
                val a=byte(offset+if(i/320%2==1) i xor 4 else i)
                val light=(a ushr 4)*17
                Color.argb((a and 15)*17,light,light,light)
            }
            return Bitmap.createBitmap(pixels,320,48,Bitmap.Config.ARGB_8888)
        }
        val sky=IntArray(384*192) { i ->
            val x=i%384
            val y=i/384
            // Column-major, bottom-up inside each tile, word swap on odd lines.
            val tile=x/64*6+y/32
            val row=31-y%32
            val col=if (row%2==1) (x%64) xor 2 else x%64
            val pos=15360+4096*tile+128*row+2*col
            val word=byte(pos)*256+byte(pos+1)
            fun channel(n:Int)=((word shr n) and 31)*255/31
            Color.rgb(channel(11),channel(6),channel(1))
        }
        val result=Bitmap.createBitmap(384,240,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(result)
        canvas.drawBitmap(Bitmap.createBitmap(sky,384,192,Bitmap.Config.ARGB_8888),0f,48f,null)
        canvas.drawBitmap(layer(0),0f,0f,null)
        return result
    }

    private fun sky(c:Canvas,b:Bitmap,src:Rect,alpha:Int):Paint {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        val w=maxOf(2160f,c.clipBounds.width().toFloat())
        c.drawBitmap(b,src,RectF(620-w/2,540-w/4,620+w/2,540+w/4),ink)
        c.drawColor(Color.argb(alpha,3,9,20))
        return ink
    }

    @Suppress("UNUSED_PARAMETER")
    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val ink=sky(c,mark,Rect(0,48,384,240),72)
        val k=minOf(c.clipBounds.width()*.91f,1720f)/274
        val src=Rect(18,0,292,48)
        val left=PageInk.start(mark,620f,274*k,src)
        val box=RectF(left,232-24*k,left+274*k,232+24*k)
        ink.colorFilter=PorterDuffColorFilter(0xd009101c.toInt(),PorterDuff.Mode.SRC_IN)
        box.offset(3f,8f)
        c.drawBitmap(mark,src,box,ink)
        ink.colorFilter=null
        box.offset(-3f,-8f)
        c.drawBitmap(mark,src,box,ink)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val ink=sky(c,art.getValue("cloud"),Rect(0,0,64,32),134)
        val half=48*scale
        c.drawBitmap(art.getValue("course"),null,RectF(640-half,562-half,640+half,562+half),ink)
        ink.isAntiAlias=true
        for(i in 11 downTo 0) {
            val x=bikeX(values.getValue("x$i"))
            val y=bikeY(values.getValue("z$i"))
            val radius=if(i==0) 29f else 18f
            ink.color=0xff070b12.toInt()
            c.drawCircle(x,y,radius+5,ink)
            ink.color=if(i==0) 0xffffd343.toInt() else 0xff92d7ff.toInt()
            c.drawCircle(x,y,radius,ink)
        }
    }
}
