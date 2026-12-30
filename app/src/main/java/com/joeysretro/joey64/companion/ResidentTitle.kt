package com.joeysretro.joey64.companion

import org.json.JSONObject
import java.security.MessageDigest

/** All ranges are offsets into RDRAM. The digest covers the raw, word-swapped bytes in request order. */
internal class ResidentTitle(layout: JSONObject) {
    val scene = layout.getString("layout")
    val width = layout.getJSONArray("size").getInt(0)
    val height = layout.getJSONArray("size").getInt(1)
    private val flip = layout.optBoolean("flipEachY")
    private val format = layout.getString("format")
    private val cloth = if (scene == "parlorHand") layout.getJSONArray("cloth") else null
    private val layers = if (scene == "quizStage") layout.getJSONArray("tiles") else null
    private val placement = if (scene == "lessonBoard") layout.getJSONArray("placement") else null
    private val blits = if (scene == "puzzlePair") layout.getJSONArray("blits") else null
    private val separatePalettes = blits != null || placement != null || scene in listOf("zoolField","marbleRace","parlorGauge","orbitScore","tourRing","pilotGauge","valleyTrail")
    private val unit = when (format) {
        "RGBA32" -> 4
        "RGBA16" -> 2
        "CI8", "I8" -> 1
        "CI4" -> { require(layers != null || scene == "riverVillage" || scene == "ninjaTiles"); 1 }
        else -> error("title format")
    }
    private val digest = layout.getString("artSha256")
    // The ocean is a film. Verify each complete background and lettering combination.
    private val seaFrames = if (scene == "nightSea") layout.getJSONArray("seaFrames") else null
    private class Tile(val w:Int,val h:Int,val x:Int,val y:Int,val start:Int)
    private val tiles = mutableListOf<Tile>()
    private var bytes = 0
    val indicator = IntArray(PagePlan.STRIDE)
    val requests: IntArray

    init {
        require(width in 1..640 && (height in 1..512 || scene == "relicBook" && height == 963))
        require(digest.matches(Regex("[a-f0-9]{64}")))
        val checks = layout.getJSONArray("indicators")
        require(checks.length() in 2..3)
        indicator[1] = 4
        indicator[4] = 5
        indicator[5] = -1
        for (i in 0 until checks.length()) {
            val pair = checks.getJSONArray(i)
            val addr = pair.getInt(0)
            require(addr in 0..0x7ffffc && addr % 4 == 0)
            val index = if (i == 0) 0 else 4 + 2*i
            indicator[index] = addr
            indicator[if (i == 0) 2 else index+1] = pair.getLong(1).also { require(it in 0L..0xffffffffL) }.toInt()
        }
        indicator[10] = checks.length()-2
        require(indicator[0] != indicator[6])
        val parts = layout.getJSONArray("tiles")
        val count = parts.length() + when {
            scene == "ninjaTiles" || scene == "riverVillage" -> parts.length()
            layers != null -> 6
            separatePalettes -> parts.length()
            format == "CI8" -> 1
            else -> 0
        }
        require(parts.length() > 0 && count <= 96)
        requests = IntArray(count * PagePlan.STRIDE)
        fun range(i:Int, at:Int, length:Int) {
            require(at in 0..0x800000-length && at%4 == 0 && length%4 == 0)
            val k = i*PagePlan.STRIDE
            requests[k] = at
            requests[k+2] = length
            requests[k+4] = 5
            bytes += length
            require(bytes <= 528*1024)
        }
        for (i in 0 until parts.length()) {
            val row = parts.getJSONArray(i)
            val t = Tile(row.getInt(1),row.getInt(2),row.getInt(3),row.getInt(4),bytes)
            if (layers != null) require(t.w == 64 && t.h == 64)
            else require(t.w in 1..width && t.h in 1..height && t.x in 0..width-t.w && t.y in 0..height-t.h)
            tiles.add(t)
            val length = when {
                scene == "ninjaTiles" || scene == "riverVillage" -> t.w*t.h/2
                layers != null -> 2048
                // Six-line strips in the cabinet backdrop have a 16-byte header between them.
                scene == "parlorGauge" && i == 0 -> 320*240+39*16
                scene == "ringGold" -> (t.h-1)*1408+t.w
                else -> t.w*t.h*unit
            }
            range(i,row.getInt(0),length)
        }
        if (scene == "riverVillage") {
            require(format == "CI4" && width == 320 && height == 256)
            require(tiles.map { it.w*it.h } == listOf(16384,16384,65536,36864))
            val palettes = layout.getJSONArray("palettes")
            for (i in tiles.indices) range(tiles.size+i,palettes.getInt(i),32)
        } else if (scene == "ninjaTiles") {
            require(format == "CI4" && width == 640 && height == 480 && tiles.size == 8)
            val palettes = layout.getJSONArray("palettes")
            for (i in tiles.indices) range(tiles.size+i,palettes.getInt(i),if (i == 0) 416 else 32)
        } else if (layers != null) {
            val addresses=layout.getJSONArray("palettes")
            require(addresses.length()==6)
            for (i in 0..5) range(tiles.size+i,addresses.getInt(i),32)
        } else if (separatePalettes) {
            val addresses=layout.getJSONArray("palettes")
            require(addresses.length()==parts.length())
            for (i in tiles.indices) range(tiles.size+i,addresses.getInt(i),512)
        } else if (format == "CI8") range(parts.length(),layout.getInt("palette"),512)
        when (scene) {
            "monsterField" -> require(width==576 && height==500 && format=="I8" && tiles.size==3)
            "parlorGauge" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 16 && tiles.first().w == 320 && tiles.first().h == 240)
            "clubLedger" -> require(width==496 && height==432 && format=="I8" && tiles.size==9)
            "kiwameTable" -> require(width==640 && height==480 && format=="I8" && tiles.size==5)
            "parlorHand" -> require(width==640 && height==512 && format=="I8" && tiles.size==7)
            "leagueDome" -> require(width==480 && height==420 && format=="I8" && tiles.size==3)
            "toukonSecond" -> require(width == 320 && height == 192 && format == "RGBA16" && tiles.size == 40)
            "toukonRing" -> require(width == 320 && height == 256 && format == "RGBA16" && tiles.size == 43)
            "marbleRace" -> require(width == 584 && height == 480 && format == "CI8" && tiles.size == 6)
            "nightSea" -> require(width == 640 && height == 480 && format == "I8" && tiles.size == 4)
            "zoolField" -> require(width == 576 && height == 240 && format == "CI8" && tiles.size == 2)
            "hallClock" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 75)
            "northIsland" -> require(width == 288 && height == 194 && format == "CI8" && tiles.size == 1)
            "riverVillage" -> Unit
            "ninjaTiles" -> require(tiles.first().w == 512 && tiles.first().h == 448)
            "metalRally" -> require(width == 320 && height == 192 && format == "CI8" && tiles.size == 60)
            "duelStone" -> require(width == 320 && height == 150 && format == "RGBA16" && tiles.size == 1)
            "ravine" -> require(width == 608 && height == 512 && format == "I8")
            "snowRun" -> require(width == 500 && height == 186 && format == "I8" && tiles.size == 3)
            "alpineRace" -> require(width == 256 && height == 192 && format == "CI8" && tiles.size == 48)
            "catClub" -> require(width == 512 && height == 112 && format == "I8")
            "letterStage" -> require(width == 144 && height == 64 && format == "RGBA16" && tiles.size == 14)
            "ivoryBoard" -> require(width == 512 && height == 480 && format == "I8" && tiles.size == 18)
            "grassCourt" -> require(width == 480 && height == 128 && format == "RGBA16" && tiles.size == 1)
            "homePlate" -> require(width == 512 && height == 440 && format == "CI8" && tiles.size == 1)
            "lakeTime" -> require(width == 256 && height == 83 && format == "RGBA16" && tiles.size == 24)
            "pinDeck" -> require(width == 640 && height == 144 && format == "RGBA16" && tiles.size == 1)
            "desertTee" -> require(width == 640 && height == 240 && format == "CI8" && tiles.size == 1)
            "ninth" -> require(width == 328 && height == 240 && format == "RGBA16" && tiles.size == 1)
            "velvetTable" -> require(width == 512 && height == 150 && format == "CI8" && tiles.size == 1)
            "stadiumClock" -> require(width == 288 && height == 150 && format == "I8" && tiles.size == 3)
            "leagueClock" -> require(width == 384 && height == 200 && format == "I8" && tiles.size == 4)
            "strikeCount" -> require(width == 256 && height == 61 && format == "I8" && tiles.size == 1)
            "sprint" -> {
                require(width == 320 && format == "RGBA16" && tiles.size == 2)
                require(height == 270 || height == 293 || (height == 334 && tiles[0].w == 320 && tiles[0].h == 240 &&
                    tiles[1].w == 256 && tiles[1].h == 94 && tiles[1].y == 240))
            }
            "collegeCourt" -> require(width == 320 && height == 220 && format == "CI8" && tiles.size == 1)
            "starBowl" -> require(width == 128 && height == 346 && format == "I8" && tiles.size == 12)
            "stockOval" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 1)
            "stockTrack" -> require(width == 320 && height == 188 && format == "RGBA16" && tiles.size == 1)
            "hardwood99" -> require(width == 512 && height == 440 && format == "CI8" && tiles.size == 1)
            "quizStage" -> require(width == 416 && height == 204 && format == "CI4" && tiles.size == 59)
            "orbitScore" -> require(width == 640 && height == 384 && format == "CI8" && tiles.size == 8)
            "pilotGauge" -> require(width == 512 && height == 340 && format == "CI8" && tiles.size == 2)
            "piecePreview" -> require(width == 320 && height == 192 && format == "RGBA16" && tiles.size == 1)
            "cabDial" -> require(width == 640 && height == 296 && format == "CI8" && tiles.size == 1)
            "valleyTrail" -> require(width == 268 && height == 340 && format == "CI8" && tiles.size == 2)
            "scroll" -> require(unit == 2 && (
                (width == 218 && height == 160) ||
                (width == 280 && height == 94 && flip && tiles.size == 13)
            ))
            "sky" -> require(width == 320 && height == 512 && unit == 4)
            "jungle" -> require(width == 384 && height == 256 && format == "CI8")
            "gate" -> require(width == 416 && height == 260 && format == "CI8")
            "islands" -> require(width == 320 && height == 192 && format == "RGBA16" && tiles.size == 20)
            "genePods" -> require(width == 272 && height == 160 && format == "I8")
            "fieldOrders" -> require(width == 320 && height == 192 && format == "CI8")
            "steelArena" -> require(width == 320 && height == 416 && format == "RGBA16" && tiles.size == 60)
            "templeFight" -> require(width == 512 && height == 152 && format == "I8")
            "stadiumFight" -> require(width == 448 && height == 224 && format == "I8" && bytes == 0x12600)
            "extremeClock" -> require(width == 512 && height == 188 && format == "RGBA16" && tiles.size == 10)
            "torqueClock" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 40)
            "dogTags" -> require(format == "I8" && ((width == 336 && height == 151) ||
                (width == 256 && height == 174)))
            "museumCabinet" -> require(width == 320 && height == 206 && format == "RGBA16" && tiles.size == 1)
            "ringGold" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 1 && tiles.single().w == width && tiles.single().h == height)
            "honeyBook" -> require(width == 512 && height == 256 && format == "CI8" && tiles.size == 1)
            "maddenClassic" -> require(width == 640 && height == 344 && format == "RGBA16" && tiles.size == 1)
            "jamClock" -> require(width == 584 && height == 438 && format == "CI8" && tiles.size == 1)
            "maddenBlue" -> require(width == 512 && height == 180 && format == "RGBA16" && tiles.size == 1)
            "ravenDrive" -> require(width == 512 && height == 288 && format == "RGBA16" && tiles.size == 1)
            "jamBoard" -> require(width == 512 && height == 500 && format == "CI8" && tiles.size == 2)
            "maddenDrive" -> require(width == 512 && height == 216 && format == "RGBA16" && tiles.size == 1)
            "marshHud" -> require(width == 512 && height == 462 && format == "I8")
            "strikeOps" -> require(width == 320 && height == 240 && format == "CI8" && flip && tiles.size == 40)
            "razorClock" -> require(width == 320 && height == 240 && format == "RGBA16")
            "bubbleDrop" -> require(width == 512 && height == 344 && format == "I8")
            "sphereRescue" -> require(width == 270 && height == 184 && format == "RGBA16" && tiles.size == 1)
            "coastTrail" -> require(width == 384 && height == 424 && format == "I8" && tiles.size == 5)
            "airportArmor" -> require(width == 320 && height == 240 && format == "RGBA16")
            "cup98" -> require(width == 320 && height == 240 && format == "RGBA16" && flip && tiles.size == 40)
            "snowCircuit" -> require(width == 256 && height == 192 && format == "I8")
            "diamondSpeed" -> require(width == 144 && height == 112 && format == "RGBA32" && tiles.size == 1)
            "secondRound" -> require(width == 228 && height == 294 && format == "RGBA32" && tiles.size == 5)
            "pitchSpeed" -> require(width == 288 && height == 192 && format == "RGBA16" && tiles.size == 54)
            "ringside" -> require(width == 228 && height == 248 && format == "RGBA32" && tiles.size == 4)
            "hallMap" -> require(width == 328 && height == 296 && format == "I8")
            "steelClock" -> require(width == 512 && height == 240 && format == "CI8")
            "commandPost" -> require(width == 320 && height == 94 && format == "CI8")
            "attitudeClock" -> require(width == 280 && height == 196 && format == "CI8")
            "driveTime" -> require(width == 320 && height == 240 && format == "RGBA16" && tiles.size == 1)
            "lessonBoard" -> require(width == 640 && height == 480 && format == "CI8" && tiles.size == 4)
            "puzzlePair" -> require(width == 320 && height == 240 && format == "CI8" && tiles.all { it.w == 128 && it.h == 128 })
            "wireRun" -> require(width == 296 && height == 224 && format == "CI8" && tiles.size == 1)
            "shogiDesk" -> require(width == 640 && height == 352 && format == "CI8" && tiles.all { it.w%8 == 0 })
            "stoneGate" -> require(width == 320 && height == 240 && format == "CI8" && tiles.single().w == 320)
            "rallyGarage" -> require(width == 336 && height == 325 && format == "I8")
            "frostBar" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 6)
            "coastRally" -> require((width == 256 && height == 124 && format == "I8") ||
                (width == 400 && height == 300 && format == "CI8"))
            "duelSteel" -> require(width == 320 && height == 240 && format == "RGBA16" && flip && tiles.size == 2)
            "paperRoute" -> require(width == 320 && height == 65 && format == "I8")
            "goalNet" -> require(width == 320 && height == 240 && format == "RGBA16" && flip && tiles.size == 40)
            "hardwood" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 1)
            "ironClock" -> require(width == 320 && height == 240 && format == "CI8" && tiles.size == 1)
            "anthill" -> require(width == 320 && height == 240 && format == "CI8")
            "relicBook" -> require(width == 480 && height == 963 && format == "I8")
            "claySlate" -> require(width == 320 && height == 244 && format == "RGBA32" && tiles.size == 6)
            "baseArmory" -> require(width == 512 && height == 512 && format == "I8")
            "towerRace" -> require(width == 320 && height == 240 && format == "RGBA16" && tiles.size == 1)
            "wreckDash" -> require(width == 320 && height == 240 && format == "RGBA16" && flip)
            "tourRing" -> require(width == 320 && format == "CI8" &&
                (height == 144 && tiles.size == 3 ||
                    height == 240 && tiles.single().w == width && tiles.single().h == height))
            "poolRoom" -> require(width == 640 && height == 480 && format == "CI8" && tiles.size == 10)
            "raceGrid" -> require(width == 520 && height == 25 && format == "I8")
            "wormCrates" -> require(width == 320 && height == 240 && format == "CI8")
            "dossier" -> require(width == 320 && height == 240 && format == "CI8")
            "skateDeck" -> require(width == 216 && height == 48 && format == "CI8")
            else -> error("unknown title layout")
        }
    }

    fun pixels(raw: ByteArray): IntArray {
        require(raw.size == bytes)
        val sum = MessageDigest.getInstance("SHA-256").digest(raw).joinToString("") { "%02x".format(it) }
        require(sum == digest || seaFrames != null && (0 until seaFrames.length()).any { seaFrames.getString(it) == sum })
        if (scene == "nightSea") return NightSea.ocean(raw)
        fun byte(i:Int) = raw[i xor 3].toInt() and 255
        fun rgba16(i:Int):Int {
            val v = byte(i)*256 + byte(i+1)
            fun channel(shift:Int):Int {
                val c = (v shr shift) and 31
                return (c shl 3) or (if (unit == 2) 0 else c shr 2)
            }
            return (if (v and 1 == 1) -0x1000000 else 0) or (channel(11) shl 16) or (channel(6) shl 8) or channel(1)
        }
        if (scene == "clubLedger") return ClubLedger.menu(raw)
        if (scene == "kiwameTable") return KiwameTable.dragons(raw)
        if (cloth != null) return ParlorHand.scene(raw,cloth)
        if (scene == "leagueDome") return LeagueDome.stadium(raw)
        if (scene == "monsterField") return MonsterField.landscape(raw)
        if (scene == "riverVillage") return RiverVillage.meadow(raw,IntArray(64) { rgba16(bytes-128+it*2) })
        if (scene == "stadiumFight") return StadiumMark.pixels(raw,IntArray(0x300){rgba16(it*2)})
        if (scene == "ninjaTiles") {
            val colors = IntArray(320) { rgba16(bytes-640+it*2) }
            val picture = NinjaTiles.landscape(raw,colors)
            for (i in 1..7) {
                val tile = tiles[i]
                for (y in 0 until tile.h) for (x in 0 until tile.w) {
                    val n = y*tile.w+x
                    val value = byte(tile.start+n/2)
                    val index = if (n%2 == 0) value shr 4 else value and 15
                    val color = colors[208+(i-1)*16+index]
                    if (color ushr 24 != 0) picture[(tile.y+y)*640+tile.x+x] = color
                }
            }
            return picture
        }
        if (layers != null) return QuizStage.layers(raw,layers,IntArray(96){rgba16(bytes-192+it*2)})
        val palette = when (format) {
            "CI8" -> {
                val count=if (separatePalettes) tiles.size else 1
                IntArray(count*256) {
                    if (scene=="valleyTrail" && it>=256) {
                        // The halo has a separate IA16 table with a graded edge.
                        val at=bytes-1024+2*it
                        return@IntArray (byte(at+1) shl 24) or (byte(at)*0x010101)
                    }
                    val rawColor=rgba16(bytes-count*512+it*2)
                    val rgb = if(scene=="zoolField" || scene=="marbleRace" || scene=="parlorGauge" || scene=="pilotGauge" || scene=="valleyTrail") rawColor else rawColor or -0x1000000
                    if (scene == "coastRally" && it == 255) 0
                    else if (scene == "alpineRace" && rgb == -0x1000000) 0 else rgb
                }
            }
            "I8" -> IntArray(256) { -0x1000000 or (it*0x10101) }
            else -> null
        }
        if (blits != null) return PuzzlePair.compose(raw,blits,
            IntArray(tiles.size*256) { rgba16(bytes-tiles.size*512+it*2) })
        if (placement != null) return LessonBoard.compose(raw,placement,tiles.map { it.w*it.h },
            IntArray(1024) { rgba16(bytes-2048+it*2) })
        val result = IntArray(width*height)
        for ((index,tile) in tiles.withIndex()) for (y in 0 until tile.h) {
            val base=if (separatePalettes) index*256 else 0
            // The ring menu samples every second scanline of a 704-byte atlas.
            val stride = if (scene == "ringGold") 1408 else tile.w*unit
            var offset = tile.start + (if (flip) tile.h-1-y else y)*stride
            if (scene == "parlorGauge" && index == 0) offset += y/6*16
            var pos = (y+tile.y)*width+tile.x
            repeat(tile.w) {
                val pixel = when (unit) {
                    4 -> (byte(offset+3) shl 24) or (byte(offset) shl 16) or (byte(offset+1) shl 8) or byte(offset+2)
                    2 -> rgba16(offset) or (if (scene == "towerRace" || (scene == "toukonSecond" && index < 10)) -0x1000000 else 0)
                    else -> {
                        val index = if ((scene == "stoneGate" || scene == "shogiDesk") && y%2==1) offset xor 4 else offset
                        palette!![base+byte(index)]
                    }
                }
                result[pos] = if (scene == "claySlate" || scene == "toukonRing" || scene == "toukonSecond" || scene == "parlorGauge") over(pixel,result[pos]) else pixel
                pos++
                offset += unit
            }
        }
        return result
    }

    // The six slate layers overlap. Preserve the lower artwork through transparent edges.
    private fun over(front:Int,back:Int):Int {
        val a=front ushr 24
        if (a==0) return back
        if (a==255 || back ushr 24==0) return front
        val b=((back ushr 24)*(255-a)+127)/255
        fun channel(n:Int)=(((front ushr n and 255)*a+(back ushr n and 255)*b+(a+b)/2)/(a+b)) shl n
        return ((a+b) shl 24) or channel(16) or channel(8) or channel(0)
    }
}
