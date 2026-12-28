package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer

internal object SpiritAtlas {
    // Read the palette and map samples from the verified cartridge. Only a
    // unique match to the current page can select a map.
    fun prepare(src:ByteBuffer,bank:JSONObject,profile:JSONObject,art:MutableMap<String,Bitmap>) {
        // The two gold abbreviations straddle the wooden gauge. Keep their
        // gold ink and dark outlines without picking up the surrounding frame.
        for (name in listOf("HP","MP")) {
            val im=art.getValue(name)
            val pixels=IntArray(im.width*im.height)
            im.getPixels(pixels,0,im.width,0,0,im.width,im.height)
            for (i in pixels.indices) {
                val red=(pixels[i] ushr 16) and 255
                val blue=pixels[i] and 255
                if (red>=40 && red-blue<90) pixels[i]=0
            }
            art[name]=Bitmap.createBitmap(pixels,im.width,im.height,Bitmap.Config.ARGB_8888)
        }
        val samples=bank.getJSONArray("atlasSamples")
        val images=bank.getJSONArray("images")
        val records=JSONArray()
        for (i in 0 until images.length()) {
            val image=images.getJSONArray(i)
            val at=image.getString(5).toInt(16)
            val row=JSONArray().put(image.getString(0))
            for (j in 0 until samples.length()) {
                val delta=samples.getInt(j)
                require(delta in 0..510+image.getInt(2)*image.getInt(3))
                row.put(src.getShort(at+delta).toInt() and 65535)
            }
            records.put(row)
        }
        profile.put("atlasRecords",records)
    }

    private fun match(spec:JSONObject,v:Map<String,Int>):String? {
        val entries=spec.getJSONArray("atlasRecords")
        return (0 until entries.length()).map { entries.getJSONArray(it) }.singleOrNull { row ->
            (1 until row.length()).all { row.getInt(it)==v["atlas"+(it-1)] }
        }?.getString(0)
    }

    private fun parchment(c:Canvas,art:Map<String,Bitmap>,shade:Int) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val image=art.getValue("dial")
        val half=540f*image.width/image.height
        val box=RectF(620-half,0f,620+half,1080f)
        c.drawBitmap(image,null,box,p)
        for (x in listOf(box.left,box.right)) {
            c.save()
            c.scale(-1f,1f,x,540f)
            c.drawBitmap(image,null,box,p)
            c.restore()
        }
        if (shade>0) c.drawARGB(shade,33,15,8)
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        parchment(c,art,0)
        val h=535f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(85f,540-h,1155f,540+h),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,spec:JSONObject,
             image:(String,Float,Float,Float)->Unit,text:(String,Float,Float,Float,Int)->Unit) {
        val map=match(spec,v)
        parchment(c,art,if (map==null) 112 else 163)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun pool(x:Float,key:String,fill:String) {
            val amount=v.getValue(key)
            val max=v.getValue(key+"Max")
            val count="$amount/$max"
            image(key.uppercase(),x-16-(count.length*49.8f-1)/2,77f,63f)
            text(count,x+68.5f,77f,61f,1)
            p.color=0xff281409.toInt()
            c.drawRect(x-255,129f,x+255,180f,p)
            val track=RectF(x-246.4f,132.5f,x+246.4f,176.5f)
            c.save()
            c.clipRect(track.left,track.top,track.left+track.width()*amount.coerceAtMost(max)/max,track.bottom)
            c.drawBitmap(art.getValue(fill),null,track,p)
            c.restore()
        }
        pool(320f,"hp","red")
        pool(920f,"mp","blue")
        val elements=listOf("fire","earth","wind","water")
        if (map!=null) {
            image(map,620f,542f,660f)
            for ((i,key) in elements.withIndex()) {
                val x=170f+300*i
                val count=v.getValue(key).toString()
                image(key,x-10-(count.length*65f-1)/2,970f,125f)
                text(count,x+72.5f,970f,80f,1)
            }
        } else {
            for ((i,key) in elements.withIndex()) {
                val x=if (i%2==0) 235f else 1005f
                val y=365f+422*(i/2)
                image(key,x,y,210f)
                text(v.getValue(key).toString(),x,y+183,107f,1)
            }
        }
    }
}
