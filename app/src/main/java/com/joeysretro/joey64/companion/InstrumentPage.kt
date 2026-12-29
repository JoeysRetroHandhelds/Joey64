package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.nio.ByteBuffer

/** Only the button prompts present on this exact cartridge. No audio or timing data. */
internal object InstrumentPage {
    // Slots are in quest order. The first cartridge exchanges two name and prompt indices.
    private val forest = intArrayOf(0,1,2,3,4,5,8,7,6,9,10,11)
    private val town = intArrayOf(0,1,2,3,4,6,7,8,9,10)
    private val townNames = intArrayOf(0x97cb94,0x97cdf4,0x97cf94,0x97d204,0x97d414,
        0x97d804,0x97d994,0x97db84,0x97dd44,0x97df34)

    fun selected(second:Boolean,quest:Int):List<Int> {
        val slots=if(second) town else forest
        return slots.indices.filter { i ->
            val bit=if(second) town[i]+6 else i+6
            quest and (1 shl bit)!=0
        }
    }

    // Both games hide the HUD while playing. Keep the real pause, film and transition checks.
    fun active(second:Boolean,v:Map<String,Int>):Boolean {
        if(v["paused"]!=0 || v["mode"]!=0 || v["transition"]!=0 || v["fade"]!=0) return false
        val state=v["instrumentMode"] ?: return false
        return if(second) v["film"]==0 && v["hud"]==2 && state==13
        else v["movie"]==0 && v["scripted"]==1 && (state==9 || state in 12..17)
    }

    fun prompts(data:ByteBuffer,start:Int,index:Int):IntArray {
        require(index in 0..11 && start in 0..data.limit()-9*(index+1))
        val offset=start+9*index
        val count=data.get(offset).toInt()
        require(count in 1..8)
        return IntArray(count) { j ->
            data.get(offset+1+j).toInt().also { require(it in 0..4) }
        }
    }

    private fun image(data:ByteBuffer,pos:Int,w:Int,h:Int,packed:Boolean,color:Int):Bitmap {
        val pixels=IntArray(w*h) { i ->
            val byte=data.get(pos+if(packed) i/2 else i).toInt() and 255
            val l=if(!packed || i%2==0) byte ushr 4 else byte and 15
            val a=if(packed) l else byte and 15
            (a*17 shl 24) or (((color shr 16)*l/15) shl 16) or
                ((((color shr 8) and 255)*l/15) shl 8) or ((color and 255)*l/15)
        }
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888)
    }

    private fun label(data:ByteBuffer,pos:Int):Bitmap {
        val src=image(data,pos,128,16,true,0xffffff)
        var l=128; var t=16; var r=-1; var b=-1
        for(y in 0..15) for(x in 0..127) if(src.getPixel(x,y) ushr 24!=0) {
            l=minOf(l,x); t=minOf(t,y); r=maxOf(r,x); b=maxOf(b,y)
        }
        require(r>=l)
        return Bitmap.createBitmap(r-l+3,b-t+3,Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(src,1f-l,1f-t,null)
        }
    }

    fun prepare(rom:ByteBuffer,second:Boolean,offsets:org.json.JSONObject?,unpack:(Int)->ByteBuffer):Map<String,Bitmap> {
        fun offset(name:String):Int = requireNotNull(offsets).getString(name).toInt(16)
        val originalTown=second && offsets==null
        val data=unpack(if(originalTown) 0xa684d0 else offset("data"))
        // The Japanese town cartridges store the interface bank uncompressed.
        val bank=when {
            originalTown -> unpack(0x163ffc0)
            second -> rom.duplicate().apply { position(offset("icons")) }.slice()
            else -> unpack(offset("icons"))
        }
        val base=if(second) 0x24a0 else 0x2940
        val keys=Array(5) { i -> image(bank,base+i*256,16,16,false,if(i==0) 0x5fa5ff else 0xffe232) }
        val result=mutableMapOf<String,Bitmap>()
        val staff=if(originalTown) 0x9f4b00 else offset("staff")
        val lines=IntArray(176*23) { i ->
            val x=i%176
            val col=40+minOf(x,175-x)
            val value=rom.get(staff+(30+i/176)*64+col/2).toInt()
            val ink=if(col%2==0) (value ushr 4) and 15 else value and 15
            if(ink>7) 0xd0f1251b.toInt() else 0
        }
        result["@lines"]=Bitmap.createBitmap(lines,176,23,Bitmap.Config.ARGB_8888)
        result["@clef"]=image(bank,base+5*256,16,32,true,0xff6400)
        val slots=if(second) town else forest
        slots.forEachIndexed { i,index ->
            result["@name/$i"]=when {
                originalTown -> label(unpack(townNames[i]),0)
                second -> label(unpack(offset("label$i")),0)
                else -> label(rom,offset("labels")+(213+i)*1024)
            }
            prompts(data,if(originalTown) 0x132f88 else offset("buttons"),index).forEachIndexed { j,id ->
                result["@key/$i/$j/$id"]=keys[id]
            }
        }
        return result
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>,second:Boolean):Boolean {
        val rows=selected(second,v["quest"] ?: return false)
        if(rows.isEmpty() || "@lines" !in art) return false
        val single=rows.size<=3
        val n=if(single) rows.size else (rows.size+1)/2
        val unit=if(single) 5.8f else 3.1f
        val size=if(single) 5f else if(n<=3) 3.75f else 2.85f
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        fun place(im:Bitmap,x:Float,y:Float,s:Float) {
            val w=im.width*s/2; val h=im.height*s/2
            c.drawBitmap(im,null,RectF(x-w,y-h,x+w,y+h),ink)
        }
        rows.forEachIndexed { j,i ->
            val x=if(single) 620f else if(j<n) 315f else 925f
            val center=(j%n+.5f)*1080/n
            val y=center+if(single) 54f else if(n<=3) 39f else 23f
            place(art.getValue("@name/$i"),x,center-if(single) 113f else if(n<=3) 65f else 55f,size)
            place(art.getValue("@lines"),x,y-2.5f*unit,unit)
            place(art.getValue("@clef"),x-76*unit,y-4*unit,unit)
            for(k in 0..7) for(id in 0..4) {
                val button=art["@key/$i/$k/$id"] ?: continue
                place(button,x+(-56+18*k)*unit,y+(11-5*id)*unit,unit)
                break
            }
        }
        return true
    }
}
