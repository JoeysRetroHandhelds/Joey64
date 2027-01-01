package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer

/** The mission terminal, with a close view of the camera beside the complete radar. */
internal object CommandDeck {
    // The radar fits in 64 pixels per side. Camera coordinates are in world tiles.
    fun camera(row: Map<String,Int>): Boolean {
        val size = row.getValue("dimensions")
        val scale = row.getValue("radarScale")
        val w = size ushr 16
        val h = size and 65535
        fun side(n: Int) = n == 64 || n == 96 || n == 128 || n == 192
        return size == row["size"] && w <= 64 && h <= 64 &&
            (scale == 1 || scale == 2 || scale == 4) && (scale == 1 || maxOf(w,h) > 32) &&
            side(w*scale) && side(h*scale) &&
            row.getValue("cameraX") in -1..w*scale-19 &&
            row.getValue("cameraY") in -1..h*scale-14
    }

    fun load(rom:ByteBuffer,bank:JSONObject,profile:JSONObject,art:MutableMap<String,Bitmap>) {
        fun resource(ref:JSONArray):ByteBuffer {
            val start=ref.getString(0).toInt(16)
            val length=ref.getInt(1)
            val size=ref.getInt(2)
            if (!ref.getBoolean(3)) return ByteBuffer.wrap(BoltBank.decode(rom,start,length,size))
            require(length==size && start>=0 && size in 1..rom.limit()-start)
            return rom.duplicate().apply { position(start); limit(start+size) }.slice()
        }
        val key=bank.getString("key")
        val palette=resource(bank.getJSONArray("palette"))
        val data=resource(bank.getJSONArray("image"))
        val w=data.getShort(8).toInt()
        val h=data.getShort(10).toInt()
        require(w in 1..640 && h in 1..480 && data.limit()==16+w*h && palette.limit()==518)
        val colors=IntArray(256) { PageBanks.rgba(palette.getShort(6+it*2).toInt() or 1) }
        val pixels=IntArray(w*h) { i ->
            val index=data.get(16+i).toInt() and 255
            when {
                key=="bezel" && index==0 -> 0
                key=="bezel" && index==150 -> 0xff040e12.toInt()
                key=="logo" -> {
                    // The credit lines are part of the picture. Fade those corners into orbit.
                    val x=i%w
                    val y=i/w
                    val edge=minOf(x+1,w-x,y+1,h-y)
                    val cut=when {
                        y<94 -> 166
                        y<109 -> 166+(y-94)
                        y<129 -> 181+(y-109)
                        y<145 -> 201
                        y<166 -> 201-(y-145)
                        else -> 180-(y-166)/2
                    }
                    val upper=maxOf((x-cut)*7,(y-186)*7+(x-92).coerceAtMost(0)/2)
                    val lower=maxOf((x-228)*8,(412-y)*7)
                    // The figures stop above the last scanline. Feather their
                    // silhouette on either side of the metal digits.
                    val foot=maxOf((448-y)*6,minOf(x-228,402-x)*12)
                    val rim=minOf(edge*6,(x+1)*4,foot)
                    val t=minOf(rim,upper,lower).coerceIn(0,255)/255f
                    val alpha=(255*t*t*(3-2*t)).toInt()
                    (colors[index] and 0xffffff) or (alpha shl 24)
                }
                else -> colors[index]
            }
        }
        art[key]=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
        bank.optJSONObject("records")?.let { list ->
            val units=JSONObject()
            for (code in list.keys()) {
                val record=resource(list.getJSONArray(code))
                require(record.limit()==402)
                val name=StringBuilder()
                for (at in 132 until 162) {
                    val ch=record.get(at).toInt()
                    if (ch==0) break
                    require(ch in 32..126)
                    name.append(ch.toChar())
                }
                require(name.length in 1..8)
                units.put(code,JSONObject().put("label",name.toString()).put("cap",record.getShort(8).toInt()))
            }
            profile.put("unitInfo",units)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,spec:JSONObject,map:Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val w=maxOf(720f,c.clipBounds.width()/2f)
        c.drawBitmap(art.getValue("bridge"),null,RectF(620-w,540-w*.75f,620+w,540+w*.75f),p)
        c.drawBitmap(art.getValue("bezel"),null,RectF(68f,34f,1196f,1048f),p)
        val x=v.getValue("cameraX")
        val y=v.getValue("cameraY")
        val scale=v["radarScale"] ?: 1
        val crop=Rect(maxOf(0,x/scale),maxOf(0,y/scale),
            minOf(map.width,(x+19+scale)/scale),minOf(map.height,(y+14+scale)/scale))
        val view=RectF(27f,410f,291f,608f)
        p.color=0xff040e12.toInt()
        c.drawRect(view,p)
        p.isFilterBitmap=false
        val projected=RectF(27f+(crop.left*scale-x)*13.2f,410f+(crop.top*scale-y)*13.2f,
            27f+(crop.right*scale-x)*13.2f,410f+(crop.bottom*scale-y)*13.2f)
        c.save()
        c.clipRect(view.left,view.top,view.right,view.bottom)
        c.drawBitmap(map,crop,projected,p)
        c.restore()
        p.style=Paint.Style.STROKE
        p.strokeWidth=4f
        p.color=0xffa6e7c7.toInt()
        c.drawRect(view,p)
        val selection=v.getValue("unit")
        if (selection==0 || selection!=v["mirror"] || v["nextUnit"]!=0) return
        val units=spec.getJSONArray("units")
        val slot=(0 until units.length()).firstOrNull { units.getInt(it)==selection-Int.MIN_VALUE } ?: return
        if (v["owner$slot"]!=1) return
        val record=spec.optJSONObject("unitInfo")?.optJSONObject(v.getValue("kind$slot").toString()) ?: return
        val cap=record.getInt("cap")
        val raw=v.getValue("health$slot")
        if (raw !in 1..cap*256) return
        val hp=(raw+255)/256
        p.style=Paint.Style.FILL
        p.typeface=Typeface.create(Typeface.MONOSPACE,Typeface.BOLD)
        p.textSize=45f
        p.color=-1
        p.setShadowLayer(5f,1f,3f,0xff000000.toInt())
        c.drawCenteredText(record.getString("label"),159f,692f,p)
        p.clearShadowLayer()
        p.color=0xff0a1a21.toInt()
        c.drawRect(25f,722f,293f,752f,p)
        p.color=if (hp*3>cap) 0xff59fe82.toInt() else 0xffff9a4e.toInt()
        c.drawRect(30f,727f,30f+258f*hp/cap,747f,p)
        p.textSize=40f
        p.color=-1
        p.setShadowLayer(5f,1f,3f,0xff000000.toInt())
        c.drawCenteredText("$hp/$cap",159f,814f,p)
    }
}
