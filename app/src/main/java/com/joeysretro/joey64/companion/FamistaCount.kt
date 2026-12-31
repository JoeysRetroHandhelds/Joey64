package com.joeysretro.joey64.companion

import android.graphics.*

internal object FamistaCount {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun part(x:Int,y:Int,w:Int,h:Int,l:Int,t:Int,r:Int,b:Int) {
            c.drawBitmap(image,Rect(x,y,x+w,y+h),RectF(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat()),p)
        }
        for (x in 0..1240 step 248) {
            part(64,96,64,64,x,0,x+248,248)
            part(192,96,32,32,x,248,x+248,482)
            part(128,96,64,48,x,482,x+248,668)
            for (y in 668..1080 step 62) part(192,128,64,16,x,y,x+248,y+62)
        }
        part(192,144,48,16,500,558,740,638)
        c.save()
        c.translate(620f,825f)
        for (i in 0..3) {
            part(0,96,64,64,-345,-68,0,0)
            if (i%2==0) c.scale(-1f,1f) else c.scale(1f,-1f)
        }
        c.restore()
        part(0,0,256,96,20,60,1220,510)
    }

    fun lit(value:Int,position:Int)=position<value

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val dst=RectF()
        fun put(key:String,x:Float,y:Float,w:Float,h:Float,src:Rect?=null) {
            dst.set(x,y,x+w,y+h)
            c.drawBitmap(art.getValue(key),src,dst,p)
        }
        for (x in 0..1200 step 200) {
            put("crowd",x.toFloat(),0f,200f,200f)
            for (y in 200..1080 step 50) put("grass",x.toFloat(),y.toFloat(),200f,50f)
        }
        put("row2",364f,0f,512f,256f)
        put("row7",364f,256f,512f,120f,Rect(0,0,64,15))
        fun team(key:String,x:Float) {
            put(key,x,110f,308f,308f)
            c.drawCenteredImage(art.getValue("n"+v.getValue(key)),Rect(0,0,12,12),
                x+154f,466f,280f,316f,p)
        }
        team("away",36f)
        team("home",896f)
        // Assemble the four adjoining slices of the count display.
        for (i in 0..3) {
            val x=if (i%2==0) 236 else 256
            val y=if (i<2) 82 else 96
            val right=if (i%2==0) 256 else 294
            val bottom=if (i<2) 96 else 126
            val tile=5*(y/32)+x/64
            put("row$tile",620f+(x-265)*9,420f+(y-82)*9,(right-x)*9f,(bottom-y)*9f,
                Rect(x%64,y%32,right-x+x%64,bottom-y+y%32))
        }
        fun lamps(key:String,y:Int,n:Int,color:Int) {
            for (i in 0 until n) if (lit(v.getValue(key),i)) {
                p.color=color
                c.drawCircle(620f+(i*12-5)*9,420f+(y-82)*9,41f,p)
            }
        }
        lamps("strikes",93,2,0xfffff568.toInt())
        lamps("balls",105,3,0xff77ff55.toInt())
        lamps("outs",117,2,0xffff7040.toInt())
        p.color=Color.WHITE
        c.save()
        c.translate(620f,964f)
        for (i in 0..3) {
            put("mound",-520f,-114f,520f,114f)
            if (i%2==0) c.scale(-1f,1f) else c.scale(1f,-1f)
        }
        c.restore()
        put("base",561f,932f,118f,64f)
    }
}
