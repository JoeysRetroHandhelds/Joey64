package com.joeysretro.joey64.companion

import android.graphics.*

internal object GrassCourt {
    private class Court(val c:Canvas) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            p.color=Color.BLACK or rgb
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun grass() {
            box(-360,0,1600,1080,0x375e26)
            for (x in -320..1490 step 188) box(x,0,x+94,1080,0x446d2d)
            for(x in listOf(-212,-116,1356,1452)) box(x-5,0,x+5,1080,0xe2edde)
            for(y in listOf(83,997)) box(-116,y-5,1356,y+5,0xe2edde)
            box(615,83,625,997,0xe2edde)
            for(x in -242..1482 step 16) box(x,516,x+3,637,0x192d29)
            for(y in 516..637 step 12) box(-242,y,1482,y+3,0x192d29)
            box(-246,504,1486,519,0xf7f4ea)
            for (x in listOf(-245,1485)) box(x-10,493,x+10,645,0x15252a)
        }

        fun frame(l:Int,t:Int,r:Int,b:Int) {
            box(l-19,t-19,r+19,b+19,0x091724)
            box(l-11,t-11,r+11,b+11,0xe3e8ea)
            box(l-6,t-6,r+6,b+6,0x586c75)
            box(l,t,r,b,0x10233b)
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Court(c)) {
        grass()
        frame(65,318,1175,762)
        // The game's 480 by 240 raster is displayed at 4:3.
        c.drawBitmap(image,null,RectF(65f,318f,1175f,762f),p)
    }

    // The singles selection stores one ID per halfword. Each player occupies
    // both bytes of the corresponding slot once the match has loaded.
    internal fun matches(values: Map<String,Int>): Boolean {
        val pair = values.getValue("tennisPair")
        return values["singlesSlots"] == pair * 257
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Court(c)) {
        grass()
        // The game indexes these packed decimal bytes by player, even on a change of ends.
        fun player(key:String,x:Int) {
            frame(x-239,157,x+239,923)
            val pair = values.getValue("tennisPair")
            val id = if (key == "first") pair ushr 16 else pair and 65535
            c.drawBitmap(art.getValue("@padded/player$id"),null,
                RectF(x-220f,177f,x+220f,617f),p)
            box(x-213,633,x+213,638,0xcddf50)
            val digits=values.getValue(key).toString(16)
            if(digits !in listOf("0","15","30","40")) return
            for(i in digits.indices) {
                val im=art.getValue("@padded/"+digits[i])
                val center=x+(2*i+1-digits.length)*90
                val half=im.width*6f
                c.drawBitmap(im,null,RectF(center-half,662f,center+half,902f),p)
            }
        }
        player("first",338)
        player("second",902)
    }
}
