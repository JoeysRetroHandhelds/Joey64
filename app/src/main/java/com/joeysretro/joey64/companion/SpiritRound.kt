package com.joeysretro.joey64.companion

import android.graphics.*

internal object SpiritRound {
    // Top and horizon of each stage's sky.
    private val SKY=intArrayOf(
        0xff448afa.toInt(),0xff8ebffa.toInt(), 0xff07011b.toInt(),0xff08001c.toInt(),
        0xff536363.toInt(),0xff4e6060.toInt(), 0xff6a9cf4.toInt(),0xff9cc4fa.toInt(),
        0xff8a8a8a.toInt(),0xffd0d0d0.toInt(), 0xff3265ff.toInt(),0xffb4d8ff.toInt(),
        0xff0c2038.toInt(),0xff07192f.toInt(), 0xff0c2038.toInt(),0xff07192f.toInt(),
        0xffb04612.toInt(),0xffbd5915.toInt())

    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Texture rectangles use quarter pixels. The two bars drain in opposite directions.
    fun fraction(word:Int,first:Boolean):Float {
        val edge=(word ushr 12) and 4095
        return ((if (first) 576-edge else edge-712)/404f).coerceIn(0f,1f)
    }

    private var joinedFrom:Bitmap?=null
    private var joined:Bitmap?=null

    // The panels are joined before they are scaled, so no seam shows; the last stage's picture is kept.
    private fun panorama(art:Map<String,Bitmap>,stage:Int):Bitmap {
        val first=art.getValue("land${stage}_0_0")
        joined?.let { if (joinedFrom===first) return it }
        val columns=List(3) { x -> generateSequence(0) { it+1 }.map { art["land${stage}_${x}_$it"] }
            .takeWhile { it!=null }.filterNotNull().toList() }
        val rows=columns.maxOf { col -> col.sumOf { it.height } }
        val pixels=IntArray(192*rows)
        columns.forEachIndexed { i,col ->
            var y=rows-col.sumOf { it.height }
            for (tile in col) {
                tile.getPixels(pixels,192*y+64*i,192,0,0,64,tile.height)
                y+=tile.height
            }
        }
        val out=Bitmap.createBitmap(pixels,192,rows,Bitmap.Config.ARGB_8888)
        joinedFrom=first
        joined=out
        return out
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // Stage 9 is stage 6's city again. Three neighbouring panels of its panorama stand on the
        // bottom edge, and the sky behind their clear parts is the game's own two colours.
        val stage=v.getValue("stage").let { if (it==9) 6 else it }
        val land=panorama(art,stage)
        val scale=if (land.height>=96) 1080f/land.height else 330f/32f
        c.drawRect(0f,0f,1240f,1080f,Paint().apply {
            shader=LinearGradient(0f,0f,0f,1080f,SKY[stage*2],SKY[stage*2+1],Shader.TileMode.CLAMP)
        })
        c.drawBitmap(land,null,RectF(0f,1080f-scale*land.height,1240f,1080f),p)
        c.drawColor(0x44041237)
        // Each of the three strips contains both fighter frames and the clock.
        fun frame(start:Int,width:Int,x:Float,y:Float,scale:Float) {
            for (i in 0..2) {
                val top=y+i*10*scale
                c.drawBitmap(art.getValue("rim$i"),Rect(start,0,start+width,10),
                    RectF(x,top,x+width*scale,top+10*scale),p)
            }
        }
        frame(124,32,460f,390f,10f)
        val clock=PageStrip(c,p)
        for (i in 0..1) {
            val ptr=v.getValue(if(i==0) "tens" else "ones")
            val digit=(ptr-0x801e6220.toInt())/144
            clock.tile(art.getValue("digit$digit"),i*120f,479f,112f,132f,Rect(0,0,10,12))
        }
        clock.draw(620f)
        val src=Rect(0,0,101,8)
        fun bar(robot:String,key:String,y:Float,first:Boolean) {
            val x=62f
            frame(if(first) 0 else 156,124,x,y,9f)
            // A plate fills the gap the frame leaves for it: 48 by 8 pixels, 10 from the outer end.
            val name=if(first) 152f else 656f
            // The game points at one of ten name plates, 424 bytes apart.
            val plate=(v.getValue(robot)-0x8033c300.toInt())/424
            c.drawBitmap(art.getValue("name$plate"),Rect(0,0,48,8),RectF(name-1f,y+8f,name+433f,y+82f),p)
            val left=if(first) 251f else 116f
            val dst=RectF(left,y+99f,left+909f,y+171f)
            c.drawBitmap(art.getValue("red"),src,dst,p)
            val w=909f*fraction(v.getValue(key),first)
            c.save()
            c.clipRect(if(first) dst.right-w else left,dst.top,if(first) dst.right else left+w,dst.bottom)
            c.drawBitmap(art.getValue("green"),src,dst,p)
            c.restore()
        }
        bar("first","left",70f,true)
        bar("second","right",740f,false)
    }
}
