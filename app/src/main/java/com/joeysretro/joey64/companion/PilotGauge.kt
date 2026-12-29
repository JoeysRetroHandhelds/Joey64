package com.joeysretro.joey64.companion

import android.graphics.*

/** The game's segmented gauge, active pilot and five hundred unit special meter. */
internal object PilotGauge {
    fun title(c:Canvas,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Color.BLACK)
        c.drawBitmap(mark,Rect(0,0,512,220),RectF(-360f,0f,2154f,1080f),p)
        c.drawBitmap(mark,Rect(20,220,304,340),RectF(30f,290f,1210f,790f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun image(key:String,x:Float,y:Float,w:Float,h:Float,src:Rect?=null) {
            c.drawBitmap(art.getValue(key),src,RectF(x,y,x+w,y+h),p)
        }
        fun digits(key:String,value:Int,count:Int,x:Float,y:Float,size:Float) {
            var n=value
            for(i in count-1 downTo 0) {
                image(key+(n%10),x+size*i,y,size,size)
                n/=10
            }
        }
        image("sky",-280f,0f,1800f,1080f)
        p.color=0x67001542
        c.drawRect(-360f,0f,1600f,1080f,p)
        image("pilot${v["pilot"]}",100f,112f,240f,240f)
        image("gauge",20f,32f,1280f,350f,Rect(0,0,128,35))
        // The two leftmost cells bend down toward the pilot. Mask empty cells only.
        val hp=v.getValue("hp")
        p.color=0xff141c38.toInt()
        if(hp<10) c.drawRect(20f+(38+8*maxOf(2,hp))*10,187f,1204f,237f,p)
        if(hp<2) c.drawRect(478f,190f,560f,240f,p)
        if(hp==0) c.drawRect(420f,220f,480f,285f,p)
        image("score",382f,71f,230f,72f)
        digits("s",v.getValue("score"),7,624f,64f,82f)
        image("time",208f,452f,408f,136f)
        digits("t",v.getValue("time"),3,636f,448f,144f)
        image("charge",44f,800f,1152f,224f)
        digits("t",v.getValue("special"),3,650f,770f,124f)
        val width=1024f*v.getValue("special")/500f
        if(width>0) image("fill",108f,940f,width,28f,Rect(0,3,16,5))
    }
}
