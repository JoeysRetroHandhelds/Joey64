package com.joeysretro.joey64.companion

import android.graphics.*

internal object StadiumClock {
    // The three display lists use unindexed triangles with signed 16-bit positions.
    // Keep just the outward face of the rotating mark, including its white backing.
    private class Mark(source:Bitmap) {
        val faces=Array(3){Path()}
        init {
            val pixels=IntArray(288*150)
            source.getPixels(pixels,0,288,0,0,288,150)
            fun coord(i:Int)=(((pixels[i] and 255) shl 8) or (pixels[i+1] and 255)).toShort().toInt()
            var start=0
            for ((index,count) in listOf(1134,612,954).withIndex()) {
                val z=if(index==2)39 else 192
                val path=faces[index]
                for (i in start until start+16*count step 48) {
                    if (coord(i+4)!=z || coord(i+20)!=z || coord(i+36)!=z) continue
                    path.moveTo(coord(i).toFloat(),-coord(i+2).toFloat())
                    path.lineTo(coord(i+16).toFloat(),-coord(i+18).toFloat())
                    path.lineTo(coord(i+32).toFloat(),-coord(i+34).toFloat())
                    path.close()
                }
                start+=16*count
            }
        }
    }

    private val cache=java.util.WeakHashMap<Bitmap,Mark>()
    private val leagueCache=java.util.WeakHashMap<Bitmap,Array<Path>>()

    // Four separate triangle lists. The number has its own local coordinates.
    private fun leagueFaces(image:Bitmap):Array<Path> {
        val pixels=IntArray(384*200)
        image.getPixels(pixels,0,384,0,0,384,200)
        fun face(y:Int,width:Int,count:Int,z:Int,dx:Float=0f,dy:Float=0f):Path {
            fun coord(offset:Int):Int {
                val i=(y+offset/width)*384+offset%width
                return (((pixels[i] and 255) shl 8) or (pixels[i+1] and 255)).toShort().toInt()
            }
            val path=Path()
            for (i in 0 until count*16 step 48) {
                if (coord(i+4)!=z || coord(i+20)!=z || coord(i+36)!=z) continue
                path.moveTo(dx+coord(i),dy-coord(i+2))
                path.lineTo(dx+coord(i+16),dy-coord(i+18))
                path.lineTo(dx+coord(i+32),dy-coord(i+34))
                path.close()
            }
            return path
        }
        return arrayOf(face(0,384,2904,-367),face(121,336,357,-374),
            face(138,304,684,-13,258f,133f),face(174,384,624,-377))
    }

    private class Ground(val c:Canvas) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        fun box(l:Int,t:Int,r:Int,b:Int,rgb:Int) {
            p.color=Color.BLACK or rgb
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        fun scene() {
            box(-360,0,1600,1080,0x287043)
            for(x in -360 until 1600 step 240) box(x,0,x+120,1080,0x22653b)
            box(613,0,627,1080,0xe0f0d8)
            p.style=Paint.Style.STROKE
            p.strokeWidth=13f
            c.drawCircle(620f,540f,377f,p)
            p.style=Paint.Style.FILL
            for(x in listOf(-320,1390)){
                box(x,193,x+170,204,0xdfecde)
                box(x,876,x+170,887,0xdfecde)
                val edge=if(x<0)x+159 else x
                box(edge,193,edge+11,887,0xdfecde)
            }
        }
        fun board(l:Int,t:Int,r:Int,b:Int) {
            box(l-18,t-18,r+18,b+18,0x080e24)
            box(l-12,t-12,r+12,b+12,0x566293)
            box(l-8,t-8,r+8,b+8,0xc9d5ee)
            box(l-3,t-3,r+3,b+3,0x222d62)
            box(l,t,r,b,0x0c173f)
            box(l,t,r,t+10,0x364993)
        }
        fun digit(x:Int,n:Int) {
            val segments=intArrayOf(119,36,93,109,46,107,123,37,127,111)[n]
            val amber=0xffd158
            for(i in 0..2) if(segments and (1 shl (3*i))!=0) {
                val y=605+129*i
                box(x+14,y,x+126,y+24,amber)
            }
            for(row in 0..1) for(side in 0..1) {
                if(segments and (1 shl (row*3+side+1))==0)continue
                val y=622+row*129
                val l=x+116*side
                box(l,y,l+24,y+119,amber)
            }
        }
    }

    fun title(c:Canvas,image:Bitmap)=with(Ground(c)) {
        scene()
        if (image.width==384) {
            board(48,136,1192,944)
            val faces=synchronized(leagueCache){leagueCache.getOrPut(image){leagueFaces(image)}}
            c.save()
            c.translate(640f,651f)
            c.scale(1.1f,1.1f)
            for (offset in 18 downTo 0 step 3) {
                c.save()
                c.translate(0f,offset.toFloat())
                for ((i,path) in faces.withIndex()) {
                    p.color=Color.BLACK or if (offset>0) when(i) {
                        1 -> 0x003d18
                        2 -> 0x7b0926
                        else -> 0x915416
                    } else when(i) {
                        1 -> 0x39c653
                        2 -> 0xff315e
                        else -> 0xffd158
                    }
                    c.drawPath(path,p)
                }
                c.restore()
            }
            c.restore()
            return@with
        }
        board(48,326,1192,754)
        val mark=synchronized(cache){cache.getOrPut(image){Mark(image)}}
        c.save()
        c.translate(620f,540f)
        c.scale(0.31f,0.31f)
        for(i in listOf(2,1,0)) {
            p.color=Color.BLACK or when(i){2->0xfbfaff;1->0x153dc3;else->0xe61021}
            c.drawPath(mark.faces[i],p)
        }
        c.restore()
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>)=with(Ground(c)) {
        scene()
        for ((i,key) in listOf("home","away").withIndex()) {
            val x=345+i*550
            board(x-231,146,x+231,476)
            val flag=values[key+"Team"]?.let { "flag$it" } ?: key
            c.drawBitmap(art.getValue("@padded/"+flag),null,RectF(x-231f,143f,x+231f,479f),p)
        }
        board(140,548,1100,948)
        val seconds=values.getValue("seconds")
        digit(211,seconds/600)
        digit(399,seconds/60%10)
        digit(701,seconds%60/10)
        digit(889,seconds%10)
        for(y in listOf(690,802)) box(602,y-18,638,y+18,0xffd158)
    }
}
