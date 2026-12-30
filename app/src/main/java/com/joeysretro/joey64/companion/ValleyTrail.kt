package com.joeysretro.joey64.companion

import android.graphics.*

internal object ValleyTrail {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // Sky colour from the title quad, then its clouds and tiled roof.
        c.drawColor(0xffa4bcf7.toInt())
        fun part(x:Int,y:Int,w:Int,h:Int,l:Float,t:Float,k:Float) {
            c.drawBitmap(image,Rect(x,y,x+w,y+h),RectF(l,t,l+w*k,t+h*k),p)
        }
        part(268,0,158,84,688f,-108f,4.8f)
        part(268,84,122,72,-166f,166f,5f)
        part(268,156,166,80,-70f,562f,3.6f)
        for (i in 0..5) part(338,236,64,64,248f*i,923f,3.9f)
        part(268,236,42,57,714f,661f,5f)
        part(310,236,28,36,964f,765f,5f)
        val mark=PageStrip(c,p)
        // The game gives the white silhouette its own palette and texture.
        for (y in intArrayOf(170,0)) mark.tile(image,0f,0f,1264f,788f,Rect(0,y,268,y+170))
        mark.draw(620f)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val water=art.getValue("water")
        for (x in -2..5) for (y in 0..3) {
            c.drawBitmap(water,null,RectF(x*280f,y*280f,x*280f+281,y*280f+281),p)
        }
        p.color=0xba00111c.toInt()
        c.drawRect(-400f,0f,1640f,1080f,p)

        // The low bit in each of the three masks is the leftmost tile.
        // Frame the explored cells only. The dark border is the revealed cliff.
        val seen=IntArray(126){ v.getValue("seen"+(it+18)) }
        val room=IntArray(126){ v.getValue("room"+(it+18)) }
        var left=v.getValue("x")
        var right=left
        var top=v.getValue("y")
        var bottom=top
        fun visit(action:(Int,Int,Boolean)->Unit) {
            for (i in seen.indices) {
                var bits=seen[i]
                while (bits!=0) {
                    val bit=bits.countTrailingZeroBits()
                    action(i%3*30+bit,6+i/3,room[i] and (1 shl bit)!=0)
                    bits=bits and (bits-1)
                }
            }
        }
        visit { x,y,_ ->
            left=minOf(x,left)
            right=maxOf(x,right)
            top=minOf(y,top)
            bottom=maxOf(y,bottom)
        }
        val size=minOf(1120f/(right-left+1),765f/(bottom-top+1))
        fun xAt(x:Int)=620f+(x-(right+left+1)*.5f)*size
        fun yAt(y:Int)=525f+(y-(top+bottom+1)*.5f)*size
        val stone=art.getValue("rock")
        visit { x,y,open ->
            val u=xAt(x)
            val w=yAt(y)
            val cell=RectF(u,w,u+size+.5f,w+size+.5f)
            c.drawBitmap(stone,null,cell,p)
            p.color=if (open) 0x88031b67.toInt() else 0xda031221.toInt()
            c.drawRect(cell.left,cell.top,cell.right,cell.bottom,p)
        }
        // The yellow map cursor follows the same eight directions as the player.
        c.save()
        c.translate(xAt(v.getValue("x"))+size/2,yAt(v.getValue("y"))+size/2)
        c.rotate(-45f*v.getValue("heading"))
        val radius=size*.44f
        p.color=Color.BLACK
        c.drawCircle(0f,0f,radius+2,p)
        p.color=0xffffff00.toInt()
        c.drawCircle(0f,0f,radius,p)
        c.drawRect(0f,-radius*.2f,radius*1.55f,radius*.2f,p)
        c.restore()

        val hud=art.getValue("hud")
        fun PageStrip.glyph(tile:Int,x:Float,y:Float,scale:Float=7f,wide:Boolean=false) {
            val w=if (wide) 16 else 8
            tile(hud,x,y,w*scale,16*scale,Rect(tile*8,0,tile*8+w,16))
        }
        with(PageStrip(c,p)) {
            glyph(15,56f,4f,wide=true)
            glyph(v.getValue("floor"),0f,4f)
            draw(220f)
        }
        with(PageStrip(c,p)) {
            glyph(13,0f,4f,wide=true)
            glyph(v.getValue("level"),112f,4f)
            draw(620f)
        }
        with(PageStrip(c,p)) {
            glyph(v.getValue("gold"),0f,4f)
            glyph(17,56f,4f,wide=true)
            draw(1020f)
        }
        with(PageStrip(c,p)) {
            glyph(11,0f,926f,9f,true)
            listOf("hp1","hp2",null,"cap1","cap2").forEachIndexed { i,key ->
                glyph(if (key==null) 10 else v.getValue(key),144f+i*72,926f,9f)
            }
            draw(620f)
        }
    }
}
