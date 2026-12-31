package com.joeysretro.joey64.companion

import android.graphics.*

internal object GrandTour {
    private val tiles=intArrayOf(0x3d00,0x4100,0x4500,0x4700,0x4b00,0x4f00,0x5100,0x5480,0x5800)
    private val kyotoTiles=intArrayOf(0x9490,0x9890,0x9c90,0x9f90,0xa390,0xa790,
        0xaa90,0xae90,0xb290,0xb590,0xb690,0xb790)

    private fun mosaic(parts:Map<String,Bitmap>,prefix:String,start:Int,count:Int,columns:Int,w:Int,h:Int):Bitmap {
        val pixels=IntArray(w*h)
        for (i in 0 until count) {
            val b=parts.getValue(prefix+(start+i))
            val pos=(i/columns)*32*w+(i%columns)*64
            b.getPixels(pixels,pos,w,0,0,b.width,b.height)
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    fun track(art:Map<String,Bitmap>)=if ("road11" in art)
        mosaic(art,"road",0,12,3,176,104) else mosaic(art,"road",0,9,3,160,92)

    fun pack(parts:Map<String,Bitmap>):Map<String,Bitmap> {
        val grid=mosaic(parts,"plate",0,35,5,288,208)
        val sign=if ("plate52" in parts) mosaic(parts,"plate",35,18,3,168,168)
            else mosaic(parts,"plate",35,12,4,232,92)
        // Fade the edge of the grid into a wider matte, leaving the sign untouched.
        val pixels=IntArray(288*208)
        grid.getPixels(pixels,0,288,0,0,288,208)
        for (y in 0 until 208) for (x in 0 until 288) {
            val d=minOf(x,287-x,y,207-y)
            val pos=y*288+x
            val rgb=pixels[pos]
            val a=minOf(255,d*18)
            pixels[pos]=Color.argb(a,Color.red(rgb),Color.green(rgb),Color.blue(rgb))
        }
        return mapOf("logo" to sign, "@title/grid" to Bitmap.createBitmap(pixels,288,208,Bitmap.Config.ARGB_8888))
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff1c091a.toInt())
        val scale=minOf(5.4f,c.clipBounds.width()/252f)
        fun box(x:Float,y:Float,w:Float,h:Float)=RectF(620+x*scale,540+y*scale,620+(x+w)*scale,540+(y+h)*scale)
        val gridScale=maxOf(6f,c.clipBounds.width()/256f)
        c.drawBitmap(art.getValue("@title/grid"),null,
            RectF(620-144*gridScale,540-104*gridScale,620+144*gridScale,540+104*gridScale),ink)
        c.drawBitmap(mark,null,box(-mark.width*.5f,-86f,mark.width.toFloat(),mark.height.toFloat()),ink)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val course=art.getValue("course")
        val kyoto=course.width==176
        val index=(if (kyoto) kyotoTiles else tiles).indexOf(values.getValue("tile"))
        if (index<0) return
        // The game translates the course under a fixed red dot, then rotates it.
        // Reverse the translation in quarter pixels on the unrotated full course.
        val u=64*(index%3)-values.getValue("left")*.25f
        val v=32*(index/3)-values.getValue("top")*.25f
        if (u !in 0f..(if (kyoto) 164f else 144f) || v !in 0f..course.height.toFloat()) return
        c.drawColor(0xff110b19.toInt())
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        ink.alpha=60
        c.drawBitmap(art.getValue("@title/grid"),null,RectF(-388f,-188f,1628f,1268f),ink)
        ink.alpha=255
        val mark=art.getValue("logo")
        val half=115f*mark.width/mark.height
        c.drawBitmap(mark,null,RectF(620f-half,36f,620f+half,266f),ink)
        val width=if (kyoto) 1144f else 1200f
        val left=PageInk.start(course,620f,width)
        val box=if (kyoto) RectF(left,317f,left+width,993f) else RectF(left,310f,left+width,1000f)
        ink.colorFilter=PorterDuffColorFilter(0xffaaaac6.toInt(),PorterDuff.Mode.SRC_IN)
        for (dx in -1..1) for (dy in -1..1) {
            if (dx==0 && dy==0) continue
            val rim=RectF(box)
            rim.offset(dx*2f,dy*2f)
            c.drawBitmap(course,null,rim,ink)
        }
        ink.colorFilter=null
        c.drawBitmap(course,null,box,ink)
        val x=box.left+u*box.width()/course.width
        val y=box.top+v*box.height()/course.height
        c.drawBitmap(art.getValue("marker"),Rect(0,0,6,6),RectF(x-32,y-32,x+32,y+32),ink)
    }
}
