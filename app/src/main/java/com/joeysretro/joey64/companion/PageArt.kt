package com.joeysretro.joey64.companion

import android.graphics.*
import org.json.JSONObject
import java.nio.ByteBuffer
import java.util.zip.Inflater

/** Decodes only the assets referenced by the checked, local cartridge profile. */
internal class PageArt(private val rom: ByteBuffer, private val spec: JSONObject) {
    private val base = spec.getString("offset").toInt(16)
    private val count = rom.getInt(base)
    private fun blob(id: String): ByteBuffer {
        val index = id.toInt(16)
        require(index in 0 until count - 1)
        val pos = base + 8 + index * 8
        val start = rom.getInt(pos)
        val src = ByteArray(rom.getInt(pos + 8) - start)
        rom.position(base + 8 + count * 8 + start)
        rom.get(src)
        if (rom.getShort(pos + 4).toInt() == 0) return ByteBuffer.wrap(src)
        val size = ByteBuffer.wrap(src).getInt(2)
        require(size in 1..4194304)
        val out = ByteArray(size)
        val inflater = Inflater(true)
        try {
            inflater.setInput(src, 6, src.size - 6)
            require(inflater.inflate(out) == size && ended(inflater))
        } finally { inflater.end() }
        return ByteBuffer.wrap(out)
    }

    private fun ByteBuffer.u(p: Int) = getShort(p).toInt() and 65535
    private fun align(x: Int) = (x + 7) and -8
    private fun tile(b: ByteBuffer, offset: Int, w: Int, h: Int, palette: Int, format: Int): Bitmap {
        require(w in 1..1024 && h in 1..1024)
        fun expand(v: Int) = (v and 31) * 255 / 31
        val pixels = IntArray(w * h) { i ->
            if (format == 2048) Integer.rotateRight(b.getInt(offset + i * 4), 8)
            else {
                val c = if (format == 1024) b.u(offset + i * 2) else b.u(palette + 2 * when (format) {
                    1 -> (b[offset + i/2].toInt() ushr (4 - (i and 1)*4)) and 15
                    4 -> b[offset + i].toInt() and 255
                    else -> error("texture format")
                })
                if (c and 1 == 0) 0 else Color.rgb(expand(c shr 11), expand(c shr 6), expand(c shr 1))
            }
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    private fun chunks(id: String): List<Bitmap> {
        val b = blob(id)
        val fmt = b.u(2)
        val frame = 16 + 4*b.u(0) + b.getInt(16)
        val pal = align(frame + 20)
        var p = if (fmt == 2048 || fmt == 1024) frame + 20 else pal + if (fmt == 1) 32 else 512
        return List(b.u(frame + 8)) {
            val w = b.u(p + 4)
            val h = b.u(p + 6)
            p = align(p + 8)
            val part = tile(b,p,w,h,pal,fmt)
            p += when (fmt) { 1 -> (w*h+1)/2; 4 -> w*h; 1024 -> w*h*2; else -> w*h*4 }
            part
        }
    }

    fun decode(): Map<String, Bitmap> {
        val art = mutableMapOf<String,Bitmap>()
        val sprites = spec.getJSONObject("sprites")
        for (name in sprites.keys()) {
            if (name in setOf("face","health","note","egg","red","gold","jiggy","token","mole","bird"))
                art[name] = chunks(sprites.getString(name)).single()
        }
        val fonts = spec.getJSONArray("fonts")
        for (i in 0 until fonts.length()) {
            val row = fonts.getJSONArray(i)
            val parts = chunks(row.getString(0))
            row.getString(2).forEachIndexed { j, ch ->
                val part = parts[row.getInt(1)+j]
                val bounds = Rect()
                for (y in 0 until part.height) for (x in 0 until part.width)
                    if (part.getPixel(x,y) ushr 24 != 0) bounds.union(x,y,x+1,y+1)
                require(!bounds.isEmpty)
                val height=if (ch.code==39) bounds.height()*3 else bounds.height()
                val im = Bitmap.createBitmap(bounds.width(),height,Bitmap.Config.ARGB_8888)
                val canvas = Canvas(im)
                canvas.drawBitmap(part,bounds,Rect(0,0,im.width,bounds.height()),null)
                val ink = Paint().apply {
                    shader = LinearGradient(0f,0f,0f,im.height.toFloat(),0xfffff4b4.toInt(),0xffffa014.toInt(),Shader.TileMode.CLAMP)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                }
                canvas.drawPaint(ink)
                art[ch.toString()] = im
                if (ch.code==39) art["@raisedApostrophe"]=im
            }
        }
        val percent = Bitmap.createBitmap(84,100,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(percent)
        fun add(key: String,x: Int,y: Int,s: Int) = canvas.drawBitmap(art.getValue(key),null,Rect(x,y,x+s,y+s),null)
        add("/",15,14,64)
        add("0",0,0,38)
        add("0",46,62,38)
        art["%"] = percent
        val mat = blob(spec.getString("material"))
        val offset = mat.u(8)
        val pal = offset + 8 + 16*mat.u(offset+4) + mat.getInt(offset+8)
        require(mat.u(offset+12)==1)
        art["bg"] = tile(mat,pal+32,64,64,pal,1)
        return art
    }

    companion object {
        /** An edited cartridge may pack up to 8 bytes of padding past the size it states. */
        fun ended(inflater: Inflater) =
            inflater.finished() || (inflater.inflate(ByteArray(16)) <= 8 && inflater.finished())
    }
}
