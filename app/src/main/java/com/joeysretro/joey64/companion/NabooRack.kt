package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer

/** Mission briefing viewer and the secondary weapon rack. */
internal object NabooRack {
    private const val FONT_END = 2816 + 39*136
    private const val TEXT_SIZE = 0xbc4

    // The game puts a variable number of 1 KiB tiles between the HUD and the
    // texture cursor. Extract whole candidates, leaving out the allocator's
    // padding. PageArtwork checks the complete bank before using any of it.
    fun copies(raw: ByteArray): ByteArray {
        require(raw.size == 0x8000 + TEXT_SIZE + 104)
        val out = ByteArray(8*FONT_END + TEXT_SIZE + 104)
        for (slot in 0..7) {
            val start = slot*1024
            val dest = slot*FONT_END
            raw.copyInto(out,dest,start,start+2816)
            fun tile(index: Int, offset: Int, size: Int = 136, top: Int = 0) {
                raw.copyInto(out,dest+2816+136*index+top,start+offset,start+offset+size)
            }
            for (i in 0..9) tile(i,0x4b30+i*144)
            // The Q's descender takes two extra rows.
            for (i in 0..25) tile(10+i,0x5230+i*144+if (i>=17) 16 else 0)
            tile(36,0x4700)
            tile(37,0x4ac0,40)
            tile(38,0x4af0,24,48)
        }
        return raw.copyInto(out,8*FONT_END,0x8000)
    }

    fun prepare(spec: JSONObject, bank: ByteArray) {
        val data = ByteBuffer.wrap(bank)
        val goals = FONT_END+TEXT_SIZE
        val words = JSONObject()
        for (id in (0..17)+(22..31)+(38..54)+59+(92..134)) {
            val first = FONT_END+data.getShort(FONT_END+2*id).toInt()
            require(first in FONT_END until goals)
            var last = first
            while (last<goals && bank[last].toInt()!=0) last++
            require(last>first && last-first<=80)
            words.put(id.toString(),String(bank,first,last-first,Charsets.US_ASCII).trim())
        }
        spec.put("briefingWords",words)
        spec.put("orders",JSONArray().apply {
            for (i in 0..19) put(data.getInt(goals+4*i))
        })
        spec.put("vehicles",JSONArray().apply {
            for (i in 0..11) put(data.getShort(goals+80+2*i).toInt())
        })
    }

    // The two routes through the camp share a title but have separate maps.
    fun titleIndex(mission: Int) = if (mission<=12) mission-1 else mission-2

    fun objective(ids: Int, hidden: Int): Int? {
        for (i in 0..3) {
            val id = (ids ushr (24-8*i)) and 255
            if (id in 92..134 && hidden and (1 shl i)==0) return id
        }
        return null
    }

    fun weapon(type: Int, flags: Int): Int? = when (type) {
        1 -> 38
        2 -> when { flags and 4!=0 -> 41; flags and 2!=0 -> 51; else -> 40 }
        4 -> if (flags and 64!=0) 53 else 42
        5 -> when { flags and 32!=0 -> 46; flags and 16!=0 -> 45; flags and 8!=0 -> 52; else -> 43 }
        10 -> if (flags and 64!=0) 54 else 47
        else -> null
    }

    // The heavy laser has no ammo display. Its reserve slot is an internal value.
    fun ammunition(type: Int, count: Int, capacity: Int): Int? =
        count.takeIf { type!=1 && weapon(type,0)!=null && it in 0..capacity }

    private const val BRASS = 0xffbf9051.toInt()
    private const val LIGHT = 0xffffe4a6.toInt()
    private const val DARK = 0xff30201a.toInt()
    private const val BLACK = 0xff0d0c0d.toInt()

    private fun housing(c: Canvas, half: Float): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val edges = c.clipBounds
        p.shader = LinearGradient(0f,0f,0f,1080f,DARK,BLACK,Shader.TileMode.CLAMP)
        c.drawRect(edges.left.toFloat(),0f,edges.right.toFloat(),1080f,p)
        for (side in listOf(-1f,1f)) {
            c.save()
            c.translate(620f+side*half,0f)
            c.scale(side,1f)
            p.shader = LinearGradient(0f,0f,88f,0f,BRASS,DARK,Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,88f,1080f,p)
            p.shader = null
            p.color = LIGHT
            c.drawRect(0f,0f,4f,1080f,p)
            p.color = DARK
            c.drawRect(12f,0f,19f,1080f,p)
            for (y in listOf(77f,540f,1003f)) {
                p.color = BLACK
                c.drawCircle(49f,y,17f,p)
                p.color = BRASS
                c.drawCircle(49f,y,12f,p)
                p.color = DARK
                c.drawRect(41f,y-2f,57f,y+2f,p)
            }
            c.restore()
        }
        return p
    }

    fun title(c: Canvas, mark: Bitmap) {
        val p = housing(c,517.5f)
        c.drawBitmap(mark,null,RectF(102.5f,0f,1137.5f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>, spec: JSONObject,
             text: (String,Float,Float,Float,Int)->Unit) {
        val mission = values.getValue("mission")
        val craft = spec.getJSONArray("vehicles").getInt(values.getValue("craft"))
        val arm = weapon(values.getValue("weaponType"),values.getValue("upgrades"))
        val goal = objective(spec.getJSONArray("orders").getInt(mission),values.getValue("hidden"))
        val words = spec.getJSONObject("briefingWords")
        fun label(id: Int) = words.getString(id.toString())
        val p = housing(c,595f)
        p.color = BLACK
        c.drawRect(25f,0f,1215f,1080f,p)
        for (y in listOf(201f,746f)) {
            p.shader = LinearGradient(0f,y-11f,0f,y+11f,BRASS,DARK,Shader.TileMode.CLAMP)
            c.drawRect(24f,y-11f,1216f,y+11f,p)
            p.shader = null
            p.color = LIGHT
            c.drawRect(24f,y-11f,1216f,y-8f,p)
        }
        c.save()
        c.translate(331f,473f)
        c.scale(1f,.91f)
        for ((r,color) in listOf(270f to DARK,261f to BRASS,255f to LIGHT,248f to DARK)) {
            p.color = color
            c.drawCircle(0f,0f,r,p)
        }
        p.color = Color.WHITE
        val scope = Path()
        scope.addCircle(0f,0f,236f,Path.Direction.CW)
        c.clipPath(scope)
        c.drawBitmap(art.getValue("chart$mission"),null,RectF(-266f,-254f,266f,254f),p)
        c.restore()
        if (craft==22) c.drawBitmap(art.getValue("flash"),null,RectF(851f,228f,955f,300f),p)
        p.color = DARK
        c.drawRect(654f,414f,1152f,418f,p)
        val count = ammunition(values.getValue("weaponType"),values.getValue("reserve"),values.getValue("capacity"))
        if (count!=null) {
            p.color = BRASS
            c.drawRect(1019f,455f,1023f,561f,p)
        }
        fun caption(s: String, x: Float, y: Float, size: Float, gap: Int, room: Float, small: Float,
                    step: Float, twoLineCenter: Float = y) {
            fun width(line: String, h: Float): Float {
                var w = -gap.toFloat()
                for (ch in line) w += gap+if (ch==' ') .55f*h else art.getValue(ch.toString()).let { h*it.width/it.height }
                return w
            }
            if (width(s,size)<=room) return text(s,x,y,size,gap)
            val split = s.indices.filter { s[it]==' ' }.minByOrNull {
                maxOf(width(s.substring(0,it),small),width(s.substring(it+1),small))
            }
            val lines = if (split==null) listOf(s) else listOf(s.substring(0,split),s.substring(split+1))
            val spacing = if (lines.any { width(it,small)>room }) 2 else gap
            for ((i,line) in lines.withIndex()) text(line,x,twoLineCenter+(i-(lines.size-1)/2f)*step,small,spacing)
        }
        caption(label(titleIndex(mission)),620f,105f,108f,7,1130f,61f,78f,96f)
        caption(label(craft),903f,if (craft==22) 355f else 312f,70f,5,466f,51f,65f)
        if (arm!=null && count==null) {
            caption(label(arm),903f,508f,83f,6,466f,45f,52f)
        } else if (arm!=null && count!=null) {
            caption(label(arm),827f,508f,83f,6,358f,45f,52f)
            text(count.toString(),1093f,508f,if (count<100) 114f else 82f,0)
        }
        if (goal!=null) {
            text(label(59),620f,810f,60f,5)
            caption(label(goal),620f,948f,98f,6,1130f,65f,88f,961f)
        }
        repeat(6) { i ->
            val x = 698f+i*82
            p.color = BRASS
            c.drawRect(x-32f,597f,x+32f,704f,p)
            p.color = DARK
            c.drawRect(x-28f,601f,x+28f,700f,p)
            val round = Path()
            round.moveTo(x,608f)
            round.lineTo(x+16f,636f)
            round.lineTo(x+16f,669f)
            round.lineTo(x+22f,690f)
            round.lineTo(x-22f,690f)
            round.lineTo(x-16f,669f)
            round.lineTo(x-16f,636f)
            round.close()
            if (count!=null && i<count) p.shader = LinearGradient(x-10f,0f,x+17f,0f,LIGHT,0xffe99016.toInt(),Shader.TileMode.CLAMP)
            else p.color = BLACK
            c.drawPath(round,p)
            p.shader = null
            p.color = DARK
            c.drawRect(x-16f,641f,x+16f,646f,p)
        }
    }
}
