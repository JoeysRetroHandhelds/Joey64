package com.joeysretro.joey64.companion

import android.graphics.*

internal object SoccerBadge {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Both display lists must draw the same foreground badge. The animated
    // carousel uses two command positions depending on the player pose.
    fun club(v:Map<String,Int>):Int? {
        fun selection(list:String):Int? {
            return (0..1).mapNotNull { slot ->
                val k="$list$slot"
                val pixels=v["crest$k"] ?: return@mapNotNull null
                val delta=pixels-0x7a10
                if (v["bank$k"]==0x8038 && v["palette$k"]==pixels-40 &&
                    delta in 0..17*816 && delta%816==0) delta/816 else null
            }.singleOrNull()
        }
        return selection("A")?.takeIf { it==selection("B") }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val id=club(v) ?: return
        c.drawBitmap(art.getValue("team$id"),null,RectF(0f,0f,1240f,1080f),Paint())
    }
}
