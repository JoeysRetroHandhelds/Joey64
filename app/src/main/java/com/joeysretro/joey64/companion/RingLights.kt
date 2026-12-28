package com.joeysretro.joey64.companion

import android.graphics.*

/** The two spirit bars face inwards, as on the match HUD. */
internal object RingLights {
    fun title(c:Canvas,mark:Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun box(x:Int,y:Int,w:Int,h:Int,r:Int,color:Int) {
            p.color=color or 0xff000000.toInt()
            c.drawRoundRect(x-w/2f,y-h/2f,x+w/2f,y+h/2f,r.toFloat(),r.toFloat(),p)
        }
        c.drawColor(0xff090d15.toInt())
        for(side in -1..1 step 2) {
            val x=620f+side*484
            p.color=if(side<0) 0xff173556.toInt() else 0xff50202c.toInt()
            c.drawPath(Path().apply {
                moveTo(x-62,94f)
                lineTo(x+62,94f)
                lineTo(620f-side*168,1080f)
                lineTo(620f-side*820,1080f)
                close()
            },p)
        }
        for(y in listOf(52,148)) box(620,y,2000,12,0,0x6c7a94)
        val span=c.clipBounds.width()/2
        for(i in -9..9) {
            if(kotlin.math.abs(i)*96+45>span) continue
            fun lamp(r:Int,color:Int) {
                p.color=color or 0xff000000.toInt()
                c.drawCircle(620f+i*96,100f,r.toFloat(),p)
            }
            lamp(44,0x293d53)
            lamp(37,0x8395a4)
            lamp(31,0x212130)
            lamp(26,0xffb639)
            lamp(19,0xfffac9)
        }
        for(x in listOf(88,1152)) box(x,223,22,166,0,0xbec9dc)
        box(620,468,1190,510,42,0x060712)
        box(620,468,1176,498,36,0x6e7a89)
        box(620,468,1166,484,31,0xc5d6dc)
        box(620,468,1150,464,24,0x212332)
        box(620,468,1130,446,15,0)
        val half=540f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(80f,468-half,1160f,468+half),p)
        box(620,1049,2000,62,0,0x626e89)
        for(x in listOf(105,1135)) {
            box(x,910,66,304,12,0x55586c)
            box(x-9,910,21,304,8,0xa6b7c2)
        }
        for(y in listOf(809,897,985)) {
            box(620,y,2000,28,0,0x56040c)
            box(620,y-3,2000,18,0,0xb91723)
            box(620,y-8,2000,4,0,0xf45954)
            for(x in listOf(105,1135)) {
                box(x,y,122,62,18,0x060912)
                box(x,y-4,114,50,14,0x334263)
                box(x,y-13,94,9,5,0x768fa4)
            }
        }
    }

    fun digits(c:Canvas,art:Map<String,Bitmap>,p:Paint,text:String,x:Float,y:Float,k:Float) {
        // The palette includes a dark outline. Use the bright face when centering.
        val spans=text.map { ch ->
            val glyph=art.getValue(ch.toString())
            val pixels=IntArray(256)
            glyph.getPixels(pixels,0,16,0,0,16,16)
            var l=16
            var r=0
            pixels.forEachIndexed { i,v ->
                if(Color.alpha(v)>0 && Color.red(v)>120) {
                    l=minOf(l,i%16)
                    r=maxOf(r,i%16+1)
                }
            }
            l to r
        }
        val gap=4f
        var pen=x-(spans.sumOf { it.second-it.first }+gap*(text.length-1))*k/2
        text.forEachIndexed { i,ch ->
            val im=art.getValue("@padded/"+ch)
            val (l,r)=spans[i]
            val u=pen-(l+1)*k
            p.color=Color.WHITE
            c.drawBitmap(im,null,RectF(u,y-9*k,u+18*k,y+9*k),p)
            pen+=(r-l+gap)*k
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val left=c.clipBounds.left.toFloat()
        val right=c.clipBounds.right.toFloat()
        fun box(x:Float,y:Float,w:Float,h:Float,r:Float,color:Int) {
            p.color=color or 0xff000000.toInt()
            c.drawRoundRect(x-w/2,y-h/2,x+w/2,y+h/2,r,r,p)
        }
        fun light(x:Float,y:Float,size:Float,color:Int) {
            p.color=color or 0xff000000.toInt()
            c.drawCircle(x,y,size,p)
        }
        fun rim(x:Float,y:Float,w:Float,h:Float) {
            box(x,y+8,w+8,h+8,25f,0x030407)
            box(x,y,w,h,22f,0x697782)
            box(x,y-4,w-8,h-10,19f,0xc6d4dc)
            box(x,y,w-20,h-20,14f,0x101721)
        }
        c.drawColor(0xff090d15.toInt())
        for(y in listOf(188f,325f,462f)) {
            box(620f,y,right-left+8,28f,0f,0x56040c)
            box(620f,y-3,right-left+8,18f,0f,0xb91723)
            box(620f,y-8,right-left+8,4f,0f,0xf45954)
        }
        for(x in listOf(320f,920f)) {
            val home=x<620
            val id=values.getValue(if(home) "home" else "away")
            val spirit=values.getValue(if(home) "left" else "right")
            val face=art.getValue("face$id")
            val tone=if(home) 0x489fe4 else 0xea6139
            rim(x,312f,484f,484f)
            box(x,312f,444f,444f,10f,if(home) 0x102c4a else 0x48151c)
            // Seat the flat shoulders inside a circular opening.
            c.save()
            c.clipPath(Path().apply { addCircle(x,312f,208f,Path.Direction.CW) })
            p.color=Color.WHITE
            c.drawBitmap(face,null,RectF(x-210,102f,x+210,522f),p)
            c.restore()
            p.style=Paint.Style.STROKE
            p.strokeWidth=8f
            p.color=tone or 0xff000000.toInt()
            c.drawCircle(x,312f,208f,p)
            p.style=Paint.Style.FILL
            for(dx in listOf(-193f,193f)) for(dy in listOf(-193f,193f)) {
                light(x+dx,312f+dy,14f,tone)
                light(x+dx,312f+dy,8f,0xfff3ca)
            }
            rim(x,673f,544f,158f)
            val color=when {
                spirit<30 -> 0x41c5fe
                spirit<51 -> 0x68ef18
                spirit<76 -> 0xd5dc1f
                else -> 0xff8331
            }
            box(x,638f,488f,40f,0f,0x020306)
            if(spirit>0) {
                val w=4.8f*spirit
                val mid=if(home) x-240+w/2 else x+240-w/2
                box(mid,638f,w,30f,0f,color)
                box(mid,627f,w,4f,0f,0xfff6c9)
            }
            digits(c,art,p,spirit.toString(),x,698f,4.6f)
        }
        val elapsed=values.getValue("frames")/30
        rim(620f,907f,728f,220f)
        for(sign in listOf(-1,1)) for(n in 0..2) {
            val x=620f+sign*(404+52*n)
            light(x,907f,19f,0x6e290b)
            light(x,907f,14f,0xffb838)
            light(x,907f,8f,0xfff7be)
        }
        digits(c,art,p,(elapsed/60).toString().padStart(2,'0')+":"+(elapsed%60).toString().padStart(2,'0'),620f,907f,10f)
    }
}
