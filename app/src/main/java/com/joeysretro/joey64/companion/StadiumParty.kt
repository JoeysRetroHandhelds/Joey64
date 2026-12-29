package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject

/** The active battler on the central circle, with the remaining party along its near edge. */
internal object StadiumParty {
    fun title(c:Canvas,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // Preserve the whole title and its lightning above the lower lettering.
        val half=760f
        val top=1080f-mark.height*4.75f
        val left=620f-half
        val right=620f+half
        fun panel() {
            c.drawBitmap(mark,null,RectF(left,top,right,1080f),p)
            c.save()
            c.scale(1f,-1f)
            c.drawBitmap(mark,Rect(0,0,mark.width,16),RectF(left,-top,right,0f),p)
            c.restore()
        }
        panel()
        for(edge in listOf(left,right)) {
            c.save()
            c.translate(2*edge,0f)
            c.scale(-1f,1f)
            panel()
            c.restore()
        }
    }

    fun slot(spec: JSONObject, row: Map<String,Int>): Int {
        val addresses = spec.getJSONObject("allowed").getJSONArray("active")
        return (0 until addresses.length()).firstOrNull { addresses.getInt(it) == row["active"] } ?: -1
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, v: Map<String,Int>, spec: JSONObject) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val active = slot(spec,v)
        val tables = spec.getJSONArray("captions")
        fun word(table: Int, id: Int) = tables.getJSONObject(table).getJSONObject("decoded").getString(id.toString())
        fun digits(n: Int) = n.toString().map { (it-'0'+16).toChar() }.joinToString("")
        fun line(tiles: String, x: Float, y: Float, height: Float) {
            val width = height * 1.2f
            val step = height * 1.04f
            val start = x - (tiles.length-1)*step/2 - height/2
            val rect = RectF()
            val src = Rect()
            for ((index,ch) in tiles.withIndex()) {
                val tile = ch.code
                val top = (tile%48)*20
                src.set(0,top,24,top+20)
                val left = start + index*step
                rect.set(left,y-height/2,left+width,y+height/2)
                c.drawBitmap(art.getValue("font"+tile/48),src,rect,p)
            }
        }
        fun bar(i: Int, x: Float, y: Float, w: Float, h: Float) {
            val ratio = v.getValue("hp$i").toFloat()/v.getValue("cap$i")
            p.color = 0xff09091d.toInt()
            c.drawRoundRect(x-w/2-5,y-h/2-5,x+w/2+5,y+h/2+5,h,h,p)
            p.color = when {
                ratio > .5f -> 0xff60ffc3.toInt()
                ratio > .2f -> 0xffffd64a.toInt()
                else -> 0xffff566c.toInt()
            }
            if (ratio > 0) c.drawRoundRect(x-w/2,y-h/2,x-w/2+w*ratio,y+h/2,h,h,p)
        }
        val half = maxOf(1200f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("storm"),null,RectF(620-half,0f,620+half,1080f),p)
        c.drawColor(0x80090830.toInt())
        fun oval(rx: Float, ry: Float, color: Long) {
            p.color = color.toInt()
            c.drawOval(620-rx,400-ry,620+rx,400+ry,p)
        }
        oval(610f,373f,0xffe3deff)
        oval(602f,365f,0xff2b244a)
        p.shader = LinearGradient(0f,57f,0f,743f,
            intArrayOf(0xffff616e.toInt(),0xffa71941.toInt(),0xff9298c1.toInt(),0xfff1eeff.toInt()),
            floatArrayOf(0f,.49f,.51f,1f),Shader.TileMode.CLAMP)
        oval(578f,343f,0xffffffff)
        p.shader = null
        p.color = 0xff141234.toInt()
        c.drawRect(10f,370f,1230f,430f,p)
        oval(112f,94f,0xff141234)
        oval(99f,81f,0xffeee9ff)
        oval(82f,66f,0xff242451)
        line(word(0,v.getValue("current")),620f,148f,88f)
        line(37.toChar()+digits(v.getValue("level")),620f,220f,43f)
        bar(active,620f,274f,650f,26f)
        line(33.toChar().toString()+41.toChar(),620f,400f,47f)
        line(digits(v.getValue("hp$active")),364f,400f,52f)
        line(digits(v.getValue("cap$active")),876f,400f,52f)
        for (j in 0..3) {
            val move = v.getValue("move$j")
            if (move > 0) line(word(1,move),620f+(if (j%2==0) -1 else 1)* (if (j<2) 245f else 197f),
                if (j<2) 527f else 622f,48f)
        }
        var pos = -2
        for (i in 0..5) {
            if (i == active) continue
            val x = 620f + 244*pos
            val y = 890f - 27*pos*pos
            line(word(0,v.getValue("species$i")),x,y,40f)
            bar(i,x,y+56,186f,21f)
            line(digits(v.getValue("hp$i"))+61.toChar()+digits(v.getValue("cap$i")),x,y+111,30f)
            pos++
        }
    }
}
