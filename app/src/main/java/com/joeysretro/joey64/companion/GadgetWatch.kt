package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

internal object GadgetWatch {
    // The briefing buffer contains the current name. The localized text bank
    // contains every assignment, including objectives from other missions.
    fun prepare(spec: JSONObject, data: ByteArray) {
        val table = spec.getJSONObject("watchTable")
        val base = table.getString("address").toInt(16)
        val fields = spec.getJSONObject("fields")
        fun field(key: String, address: Int) {
            fields.put(key, JSONArray().put(address.toString(16)).put(4).put(0).put(0xffffffffL))
        }
        val mission = fields.getJSONArray("mission").getString(0).toInt(16)
        for (i in 1..5) field("titlePart$i", mission + i*4)
        fun string(start: Int): String {
            val end = (start until minOf(data.size, start + 64)).first { data[it].toInt() == 0 }
            return String(data, start, end - start, Charsets.US_ASCII).uppercase(java.util.Locale.ROOT)
                .replace('`', '\'').trim()
        }
        val titles = JSONArray()
        var at = 0
        while (at < table.getInt("titlesEnd")) {
            val name = string(at)
            require(name.isNotEmpty())
            titles.put(name)
            at += (name.length + 4) and -4
        }
        val goals = JSONArray()
        val bytes = java.nio.ByteBuffer.wrap(data)
        for (i in at until table.getInt("goalsEnd") step 4) {
            // A control pair, a letter placeholder and the colon before the text.
            if (bytes.getInt(i) and 0xffff != 0x5820 || bytes.getShort(i+4).toInt() != 0x3a20) continue
            field("goal${goals.length()}", base + i)
            goals.put(string(i+6))
        }
        require(titles.length() == 14 && goals.length() == 94)
        table.put("titles", titles).put("goals", goals).put("label", string(table.getInt("item")))
    }

    fun select(table: JSONObject, values: MutableMap<String, Int>) {
        val title = buildString {
            loop@ for (i in 0..5) {
                val word = values.getValue(if (i == 0) "mission" else "titlePart$i")
                for (shift in 24 downTo 0 step 8) {
                    val ch = word ushr shift and 255
                    if (ch == 0) break@loop
                    append(ch.toChar().uppercaseChar())
                }
            }
        }
        val titles = table.getJSONArray("titles")
        values["briefing"] = (0 until titles.length()).single { titles.getString(it) == title }
        // A letter alone survives in the short form of an objective. The
        // briefing sets both control bytes on its active long forms.
        val count = table.getJSONArray("goals").length()
        for (letter in 'A'..'B') {
            val tag = 0x067d0020 or (letter.code shl 8)
            val matches = (0 until count).filter { values.getValue("goal$it") == tag }
            require(matches.size == 1 || (letter == 'B' && matches.isEmpty()))
            values["task$letter"] = matches.firstOrNull() ?: -1
        }
        val inventory = values.getValue("inventory")
        require(inventory == 0 || inventory == 256)
        if (inventory == 0) values["charge"] = 0 else require(values.getValue("charge") in 0..100)
    }

    internal fun wrap(text: String, width: (String) -> Float, limit: Float): List<String> {
        if (width(text) <= limit) return listOf(text)
        val spaces = text.indices.filter { text[it] == ' ' }
        val pairs = spaces.map { listOf(text.substring(0,it), text.substring(it+1)) }
        val best = pairs.minByOrNull { lines -> lines.maxOf(width) }
        if (best != null && best.maxOf(width) <= limit) return best
        return spaces.flatMap { i -> spaces.filter { it > i }.map { j ->
            listOf(text.substring(0,i), text.substring(i+1,j), text.substring(j+1))
        } }.minByOrNull { lines -> lines.maxOf(width) } ?: best ?: listOf(text)
    }

    // Measure in the cartridge font once at decode time, before any draws.
    fun lettering(spec: JSONObject, pictures: Map<String, Bitmap>) {
        val table = spec.getJSONObject("watchTable")
        fun width(value: String, h: Int, gap: Int): Float = value.fold(-gap.toFloat()) { n, ch ->
            n + gap + if (ch == ' ') h*.55f else pictures.getValue(ch.toString()).let { h.toFloat()*it.width/it.height }
        }
        val titles = table.getJSONArray("titles")
        val headings = JSONArray()
        for (i in 0 until titles.length()) {
            val name = titles.getString(i)
            val wide = width(name, 74, 6) > 480f
            val parts = if (wide) wrap(name, { width(it, 54, 3) }, 480f) else listOf(name)
            require(parts.size <= 2)
            headings.put(JSONObject().put("wide", wide).put("lines", JSONArray(parts)))
        }
        table.put("headings", headings)
        val goals = table.getJSONArray("goals")
        val tasks = JSONArray()
        for (i in 0 until goals.length()) tasks.put(JSONArray(wrap(goals.getString(i), { width(it, 37, 5) }, 732f)))
        table.put("tasks", tasks)
    }

    fun rows(spec: JSONObject, values: Map<String, Int>): JSONArray {
        val table = spec.getJSONObject("watchTable")
        val template = spec.getJSONArray("page")
        val page = JSONArray().put(template.getJSONArray(0))
        fun line(y: Int, size: Int, content: String, gap: Int) {
            page.put(JSONArray().put("text").put(620).put(y).put(size).put(content).put(gap))
        }
        val heading = table.getJSONArray("headings").getJSONObject(values.getValue("briefing"))
        val title = heading.getJSONArray("lines")
        if (title.length() == 2) {
            for (i in 0..1) line(213 + 63*i, 54, title.getString(i), 3)
        } else if (heading.getBoolean("wide")) line(227, 54, title.getString(0), 4)
        else line(227, 74, title.getString(0), 6)
        for (index in 0..1) {
            val task = values.getValue(if (index == 0) "taskA" else "taskB")
            if (task < 0) continue
            page.put(template.getJSONArray(1 + index))
            val parts = table.getJSONArray("tasks").getJSONArray(task)
            val center = if (index == 0) 439 else 632
            val halfStep = if (parts.length() == 3) 22 else 25
            for (i in 0 until parts.length()) line(center + (2*i+1-parts.length())*halfStep, 37, parts.getString(i), 5)
        }
        if (values.getValue("inventory") != 0) {
            page.put(template.getJSONArray(3))
            page.put(JSONArray().put("text").put(649).put(756).put(42).put(table.getString("label")).put(5))
            page.put(template.getJSONArray(4))
        }
        return page
    }


    fun title(c: Canvas, mark: Bitmap) {
        val edges = c.clipBounds
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        // Keep the lettering at bottom right and the faces at left on screen.
        val left = 620f-720f
        c.drawBitmap(mark,null,RectF(left,0f,left+1440,1080f),ink)
        if (edges.left < left) {
            c.save()
            c.scale(-1f,1f,left,0f)
            c.drawBitmap(mark,Rect(0,0,12,240),RectF(left,0f,edges.right-1240+2*left,1080f),ink)
            c.restore()
        }
        if (edges.right > left+1440) {
            for (i in 0..2) {
                val x = left+1440+i*90
                c.save()
                if (i%2==0) c.scale(-1f,1f,x+45,0f)
                c.drawBitmap(mark,Rect(300,0,320,240),RectF(x,0f,x+90,1080f),ink)
                c.restore()
            }
        }
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        val edges = c.clipBounds
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float, color: Long) {
            ink.color = color.toInt()
            c.drawRoundRect(x,y,x+w,y+h,r,r,ink)
        }
        fun disk(r: Float, color: Long) {
            ink.color = color.toInt()
            c.drawCircle(620f,540f,r,ink)
        }
        box(edges.left.toFloat(),0f,(edges.right-edges.left).toFloat(),1080f,0f,0xff050d18)
        for (y in -60..1080 step 93) {
            box(edges.left.toFloat(),y.toFloat(),(edges.right-edges.left).toFloat(),2f,0f,0xff112334)
        }
        for (sign in intArrayOf(-1,1)) {
            val x = 620f + sign*514f
            for (y in intArrayOf(349,654)) {
                box(x-39,y.toFloat(),78f,77f,13f,0xff76899c)
                box(x-39,y+8f,78f,22f,6f,0xffc5d2dc)
            }
        }
        box(1126f,481f,75f,118f,14f,0xffa5b3bc)
        for (y in 488..590 step 11) box(1134f,y.toFloat(),67f,5f,0f,0xff435468)
        disk(526f,0xff17202b)
        disk(518f,0xff9fb1bf)
        disk(510f,0xff516377)
        disk(499f,0xff142637)
        disk(451f,0xff8b9fac)
        disk(445f,0xff071621)
        disk(436f,0xff12344b)
        disk(432f,0xff061f31)
        // Fixed minute indices surround a separate 100-step stunner gauge.
        for (i in 0 until 60) {
            val angle = i * Math.PI / 30
            val dx = sin(angle).toFloat()
            val dy = -cos(angle).toFloat()
            val major = i%5==0
            val r = if (major) 459f else 475f
            ink.strokeWidth = if (major) 10f else 4f
            ink.color = if (major) 0xffc5eafa.toInt() else 0xff6489a4.toInt()
            c.drawLine(620+dx*r,540+dy*r,620+dx*489,540+dy*489,ink)
        }
        if (values["inventory"] != 0) for (i in 0 until 100) {
            val angle = (139.5 - i)*Math.PI/180
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            ink.strokeWidth = 4f
            ink.color = if (i < values.getValue("charge")) 0xff49f7df.toInt() else 0xff34546b.toInt()
            c.drawLine(620+dx*376,540+dy*376,620+dx*407,540+dy*407,ink)
        }
        for (y in intArrayOf(310,708)) box(346f,y.toFloat(),548f,3f,0f,0xff4188a3)
        for (y in if (values["taskB"] == -1) intArrayOf(345) else intArrayOf(345,539)) box(579f,y-27f,82f,54f,17f,0xff175879)
    }
}
