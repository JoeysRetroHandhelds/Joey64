package com.joeysretro.joey64.companion

import android.graphics.*

internal object NightGame {
    // Separate the badge from the sponsors on the start screen. Trace both
    // sides of the star's orbit, keeping the narrow red line and its rim.
    fun pack(layers:Map<String,Bitmap>):Map<String,Bitmap> {
        val src=layers.getValue("logo")
        require(src.width==512 && src.height==438)
        val edge=intArrayOf(
            219,152,222,149,247,158,247,137,260,135,249,121,242,107,242,100,
            248,95,258,93,273,96,305,105,334,96,336,85,341,80,391,71,
            397,72,398,84,427,86,451,92,458,97,459,109,490,104,498,122,
            495,198,498,294,493,337,484,337,482,363,476,378,462,389,440,396,
            393,393,310,397,280,402,250,401,231,396,218,386,213,375,213,361,
            219,350,224,346,218,335,220,325,215,285,217,252,222,215,222,175
        )
        val loop=intArrayOf(250,103,257,101,296,109,289,113,289,130,268,133,255,118)
        val pixels=IntArray(290*337)
        src.getPixels(pixels,0,290,210,68,290,337)
        fun inside(x:Int,y:Int,points:IntArray):Boolean {
            var odd=false
            var j=points.size-2
            for (i in points.indices step 2) {
                val a=points[i+1]
                val b=points[j+1]
                if ((a>y)!=(b>y) && x<points[i]+(y-a)*(points[j]-points[i]).toFloat()/(b-a)) odd=!odd
                j=i
            }
            return odd
        }
        for (i in pixels.indices) {
            val x=210+i%290
            val y=68+i/290
            if (!inside(x,y,edge) || inside(x,y,loop)) pixels[i]=0
        }
        return mapOf("logo" to Bitmap.createBitmap(pixels,290,337,Bitmap.Config.ARGB_8888),
            "@title/city" to layers.getValue("city"))
    }

    private fun centered(c:Canvas,b:Bitmap,x:Float,y:Float,s:Float,p:Paint) {
        val w=b.width*s/2
        val h=b.height*s/2
        c.drawCenteredImage(b,null,x,y-h,w*2,h*2,p)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        centered(c,art.getValue("@title/city"),620f,540f,1080f/115,p)
        centered(c,mark,620f,540f,2.89f,p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        centered(c,art.getValue("city"),620f,540f,1080f/115,p)
        c.drawColor(0xad071223.toInt())
        val gold=0xfffcd779.toInt()
        p.color=gold
        for (y in intArrayOf(180,691)) c.drawRect(100f,y.toFloat(),1140f,y+4f,p)
        fun word(text:String,x:Float,y:Float,s:Float,color:Int=gold) {
            fun width(ch:Char)=if (ch==' ') 4f else art.getValue(ch.toString()).let { 15f*it.width/it.height }
            val row=PageStrip(c,p)
            var left=0f
            p.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            for (ch in text) {
                val w=width(ch)
                if (ch!=' ') {
                    val b=art.getValue("@padded/"+ch)
                    val scale=15f*s/(b.height-2)
                    row.tile(b,left+(w*s-b.width*scale)/2,y-b.height*scale/2,b.width*scale,b.height*scale)
                }
                left+=(w+1.7f)*s
            }
            row.draw(x)
            p.colorFilter=null
        }
        fun digit(key:String,x:Float,y:Float,s:Float) {
            word(values.getValue(key).toChar().toString(),x,y,s,Color.WHITE)
        }
        word("TOP 1ST",620f,98f,6.5f)
        fun club(field:String,x:Float) {
            val badge=art.getValue("@padded/club"+values.getValue(field))
            centered(c,badge,x,323f,215f/(badge.height-2),p)
        }
        club("awayTeam",345f)
        club("homeTeam",895f)
        digit("away",345f,553f,13f)
        digit("home",895f,553f,13f)
        word("BALLS",234f,782f,4.5f)
        word("STRIKES",620f,782f,4.5f)
        word("OUTS",1006f,782f,4.5f)
        digit("balls",234f,928f,10f)
        digit("strikes",620f,928f,10f)
        digit("outs",1006f,928f,10f)
    }
}
