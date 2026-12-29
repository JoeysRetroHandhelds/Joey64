package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject

internal object StoneGate {
    // Addresses vary by matchup. Only use an observed pair when both live
    // actor pointers agree with the fixed health reads in the plan.
    fun health(slots: JSONObject, row: MutableMap<String,Int>) {
        val id = row.getValue("duelA")
        val match = slots.getJSONArray(id.toString())
        require(row["duelB"] == match.getInt(0))
        val base = Int.MIN_VALUE + match.getInt(1)
        require(row["base$id"] == base && row["next$id"] == base + 0x2c0)
        for (side in listOf("A","B")) {
            val hp = row.getValue("hp$side$id")
            require(hp in 0..4096)
            row["health$side"] = hp
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.BLACK)
        fun tile(key:String,x:Float,y:Float,scale:Float) {
            val im=art.getValue("@padded/"+key)
            val w=im.width*scale/2
            val h=im.height*scale/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),p)
        }
        val wall=art.getValue("arch")
        val size=maxOf(1080f*40/43,c.clipBounds.width().toFloat())
        c.drawBitmap(wall,null,RectF(620-size/2,0f,620+size/2,size*43/40),p)
        c.drawColor(0x60000000)
        val clock=values.getValue("clock").toString().padStart(2,'0')
        val left=clock[0].toString()
        val right=clock[1].toString()
        tile(left,604f-art.getValue(right).width*8.5f,163f,17f)
        tile(right,636f+art.getValue(left).width*8.5f,163f,17f)
        repeat(2) { i ->
            val y=403f+382*i
            val side = if (i == 0) "A" else "B"
            tile("fighter" + values.getValue("duel$side"),620f,y,11f)
            val health=values.getValue("health$side")
            c.save()
            c.translate(620f,y+160)
            if(i==0) c.scale(-1f,1f)
            tile("green",0f,0f,9.5f)
            if (health<4096) {
                c.save()
                c.clipRect(-513f+1026f*health/4096,-68f,558f,68f)
                tile("lost",0f,0f,9.5f)
                c.restore()
            }
            tile("rim",0f,0f,9.5f)
            c.restore()
        }
    }
}
