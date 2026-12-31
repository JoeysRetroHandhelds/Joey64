package com.joeysretro.joey64.companion

import android.graphics.*

internal object ResidentDrawing {
    private val config = Bitmap.Config.ARGB_8888

    /** Keep the sky separate from its mark, so only the sky is cropped by wider windows. */
    fun bitmap(title:ResidentTitle, raw:ByteArray):Bitmap {
        val pixels = title.pixels(raw)
        if (title.scene == "collegeCourt") return CollegeCourt.compose(pixels)
        if (title.scene == "sprint") return Sprint.compose(pixels,raw)
        if (title.scene == "ninth") return Ninth.compose(pixels)
        if (title.scene == "orbitScore") return OrbitScore.compose(pixels)
        if (title.scene == "quizStage") return QuizStage.pack(pixels)
        when (title.scene) {
            "driveTime" -> return WidePlate.pack(pixels,false)
            "ringGold" -> return WidePlate.pack(pixels,false)
            "ironClock","towerRace","duelSteel","stoneGate" -> return WidePlate.pack(pixels,title.scene=="duelSteel")
        }
        val w = title.width
        val h = title.height
        if (title.scene == "starBowl") return StarBowl.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "velvetTable") return VelvetTable.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "ivoryBoard") return IvoryBoard.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "catClub") return CatClub.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "snowRun") return SnowRun.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "ravine") return Ravine.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "genePods") return GenePods.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "steelArena") return SteelArena.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "templeFight") return TempleFight.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "dogTags") return DogTags.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "honeyBook") return HoneyBook.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "jamClock") return JamClock.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "jamBoard") return JamBoard.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "raceGrid") return RaceGrid.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "marshHud") return MarshHud.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "bubbleDrop") return BubbleDrop.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "coastTrail") return CoastTrail.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "snowCircuit") return SnowCircuit.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "hallMap") return HallMap.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "attitudeClock") return AttitudeClock.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "rallyGarage") return RallyGarage.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "coastRally") return CoastRally.compose(Bitmap.createBitmap(pixels,w,h,config), title.requests[0])
        if (title.scene == "paperRoute") return PaperRoute.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "relicBook") return RelicBook.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "baseArmory") return BaseArmory.compose(Bitmap.createBitmap(pixels,w,h,config))
        if (title.scene == "scroll") {
            val ink = pixels.indices.filter { pixels[it] ushr 24 != 0 }
            val left = ink.minOf { it%w }
            val right = ink.maxOf { it%w }
            return Bitmap.createBitmap(pixels,ink.first()/w*w+left,w,right-left+1,ink.last()/w-ink.first()/w+1,config)
        }
        if (title.scene == "gate") {
            // Blur the upper edge once on the decoder thread, for narrow, standard and wide screens.
            val packed = IntArray(412*(260+3*64))
            for (y in 0 until h) pixels.copyInto(packed,y*412,y*w,y*w+412)
            for ((band,radius) in listOf(23,12,3).withIndex()) for (i in 0 until 64) {
                val sigma = maxOf(.25,radius*(63-i)/63.0)
                val weights = DoubleArray((sigma*3).toInt()+1) { kotlin.math.exp(-it*it/(2*sigma*sigma)) }
                for (x in 0..411) {
                    var red=0.0; var green=0.0; var blue=0.0; var sum=0.0
                    for (j in -weights.lastIndex..weights.lastIndex) {
                        val weight = weights[kotlin.math.abs(j)]
                        val color = pixels[(x+j).coerceIn(0,411)]
                        red += Color.red(color)*weight
                        green += Color.green(color)*weight
                        blue += Color.blue(color)*weight
                        sum += weight
                    }
                    packed[(260+band*64+i)*412+x] = Color.rgb((red/sum).toInt(),(green/sum).toInt(),(blue/sum).toInt())
                }
            }
            return Bitmap.createBitmap(packed,412,452,config)
        }
        if (title.scene != "sky") return Bitmap.createBitmap(pixels,w,h,config)
        val packed = Bitmap.createBitmap(320,338,config)
        val c = Canvas(packed)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun layer(y:Int,width:Int,height:Int) = Bitmap.createBitmap(pixels,y*w,w,width,height,config)
        paint.color = 0xff512100.toInt()
        c.drawRect(0f,0f,320f,240f,paint)
        c.drawBitmap(layer(0,320,106),null,RectF(-72f,0f,392f,154f),paint)
        val hills = layer(106,320,160)
        c.drawBitmap(hills,0f,80f,paint)
        paint.color = Color.BLACK
        c.drawRect(0f,160f,180f,240f,paint)
        c.drawBitmap(hills,Rect(0,80,320,160),Rect(0,160,320,240),paint)
        c.drawBitmap(layer(266,200,112),0f,128f,paint)
        for (y in 0..93) for (x in 0..259) {
            val i = (378+y)*w+x
            val a = (pixels[i] ushr 24)*minOf(1f,(259-x)/4f,(93-y)/2f)
            pixels[i] = (pixels[i] and 0xffffff) or (a.toInt() shl 24)
        }
        c.drawBitmap(layer(378,260,94),2f,242f,paint)
        return packed
    }

    fun draw(c:Canvas, scene:String, image:Bitmap) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG)
        val width = c.clipBounds.width().toFloat()
        fun center(w:Float,h:Float,y:Float=540f) = RectF(620-w/2,y-h/2,620+w/2,y+h/2)
        when (scene) {
            "hardwood99" -> Hardwood99.title(c,emptyMap(),image)
            "stockTrack" -> StockTrack.title(c,image)
            "stockOval" -> StockOval.title(c,image)
            "starBowl" -> StarBowl.title(c,emptyMap(),image)
            "collegeCourt" -> CollegeCourt.title(c,image)
            "detectiveClub" -> DetectiveClub.title(c,image)
            "stableGate" -> StableGate.title(c,image)
            "mahjongSchool" -> MahjongSchool.title(c,image)
            "mahjongMaster" -> MahjongMaster.title(c,image)
            "hourouki" -> Hourouki.title(c,image)
            "mahjongDo" -> MahjongDo.title(c,image)
            "inningSky" -> InningLights.sky(c,image)
            "inningLights", "inningDome" -> InningLights.title(c,image)
            "sprint" -> Sprint.title(c,image)
            "strikeCount" -> StrikeCount.title(c,image)
            "stadiumClock","leagueClock" -> StadiumClock.title(c,image)
            "velvetTable" -> VelvetTable.title(c,image)
            "ninth" -> Ninth.title(c,image)
            "desertTee" -> DesertTee.title(c,emptyMap(),image)
            "pinDeck" -> PinDeck.title(c,image)
            "lakeTime" -> LakeTime.title(c,image)
            "homePlate" -> HomePlate.title(c,emptyMap(),image)
            "grassCourt" -> GrassCourt.title(c,image)
            "ivoryBoard" -> IvoryBoard.title(c,image)
            "letterStage" -> LetterStage.title(c,image)
            "catClub" -> CatClub.title(c,emptyMap(),image)
            "alpineRace" -> AlpineRace.title(c,image)
            "snowRun" -> SnowRun.title(c,image)
            "ravine" -> Ravine.title(c,emptyMap(),image)
            "duelStone" -> DuelStone.title(c,image)
            "metalRally" -> MetalRally.title(c,image)
            "genePods" -> GenePods.title(c,emptyMap(),image)
            "fieldOrders" -> FieldOrders.title(c,image)
            "steelArena" -> SteelArena.title(c,image)
            "templeFight" -> TempleFight.title(c,emptyMap(),image)
            "stadiumFight" -> TempleFight.stadiumTitle(c,image)
            "pilotGauge" -> PilotGauge.title(c,image)
            "piecePreview" -> PiecePreview.title(c,image)
            "cabDial" -> CabDial.title(c,image)
            "valleyTrail" -> ValleyTrail.title(c,image)
            "sunPairs" -> SunPairs.title(c,image)
            "crayonDuel" -> CrayonDuel.title(c,image)
            "photoRoom" -> PhotoRoom.title(c,image)
            "parcelRoute" -> ParcelRoute.title(c,image)
            "bellPocket" -> BellPocket.title(c,image)
            "crystalCompass" -> CrystalCompass.title(c,image)
            "streetHearts" -> StreetHearts.title(c,image)
            "boardGoods" -> BoardGoods.title(c,image)
            "eggTurn" -> EggTurn.title(c,image)
            "stageMeter" -> StageMeter.title(c,image)
            "solidFlight" -> SolidFlight.title(c,image)
            "pandaDay" -> PandaDay.title(c,image)
            "legionLock" -> LegionLock.title(c,image)
            "capsuleBank" -> CapsuleBank.title(c,image)
            "spiritRound" -> SpiritRound.title(c,image)
            "scenarioPair" -> ScenarioPair.title(c,image)
            "cabinPulse" -> CabinPulse.title(c,image)
            "famistaCount" -> FamistaCount.title(c,image)
            "robotLab" -> RobotLab.title(c,image)
            "kingInning" -> KingInning.title(c,image)
            "soccerBadge" -> SoccerBadge.title(c,image)
            "tackleCard" -> TackleCard.title(c,image)
            "mahjongMode" -> MahjongMode.title(c,image)
            "pachinkoClock" -> PachinkoClock.title(c,image)
            "hamsterVoice" -> HamsterVoice.title(c,image)
            "derbyDistance" -> DerbyDistance.title(c,image)
            "bassFile" -> BassFile.title(c,image)
            "resortFace" -> ResortFace.title(c,image)
            "shogiPosition" -> ShogiPosition.title(c,image)
            "trumpChapter" -> TrumpChapter.title(c,image)
            "sumoRing" -> SumoRing.title(c,image)
            "sumoEdit" -> SumoEdit.title(c,image)
            "flowerHand" -> FlowerHand.title(c,image)
            "oldCourse" -> OldCourse.title(c,image)
            "beatClock" -> BeatClock.title(c,image)
            "pitchClock" -> PitchClock.title(c,image)
            "kingCount" -> KingCount.title(c,image)
            "baselineScore" -> BaselineScore.title(c,image)
            "partyStacks" -> PartyStacks.title(c,image)
            "extremeClock" -> ExtremeClock.title(c,image)
            "torqueClock" -> TorqueClock.title(c,image)
            "dogTags" -> DogTags.title(c,emptyMap(),image)
            "museumCabinet" -> MuseumCabinet.title(c,image)
            "quizStage" -> QuizStage.title(c,image)
            "honeyBook" -> HoneyBook.title(c,emptyMap(),image)
            "maddenClassic" -> MaddenDrive.title(c,image)
            "jamClock" -> JamClock.title(c,emptyMap(),image)
            "maddenBlue" -> MaddenDrive.title(c,image)
            "ravenDrive" -> RavenDrive.title(c,image)
            "jamBoard" -> JamBoard.title(c,image)
            "maddenDrive" -> MaddenDrive.title(c,image)
            "marshHud" -> MarshHud.title(c,emptyMap(),image)
            "strikeOps" -> StrikeOps.title(c,image)
            "razorClock" -> RazorClock.title(c,emptyMap(),image)
            "bubbleDrop" -> BubbleDrop.title(c,emptyMap(),image)
            "sphereRescue" -> RescueSphere.title(c,image)
            "coastTrail" -> CoastTrail.title(c,emptyMap(),image)
            "airportArmor" -> AirportArmor.title(c,emptyMap(),image)
            "cup98" -> Cup98.title(c,image)
            "snowCircuit" -> SnowCircuit.title(c,emptyMap(),image)
            "diamondSpeed" -> DiamondSpeed.title(c,image)
            "secondRound" -> SecondRound.title(c,emptyMap(),image)
            "pitchSpeed" -> PitchSpeed.title(c,image)
            "ringside" -> Ringside.title(c,emptyMap(),image)
            "hallMap" -> HallMap.title(c,emptyMap(),image)
            "steelClock" -> SteelClock.title(c,image)
            "attitudeClock" -> AttitudeClock.title(c,image)
            "driveTime" -> WidePlate.draw(c,image)
            // Keep the atlas edges outside the screen and the full mark inside.
            "ringGold" -> c.drawBitmap(image,null,center(2560f,1520f),ink)
            "stoneGate" -> IronClock.title(c,image)
            "rallyGarage" -> RallyGarage.title(c,emptyMap(),image)
            "frostBar" -> FrostBar.title(c,image)
            "coastRally" -> CoastRally.title(c,emptyMap(),image)
            "paperRoute" -> PaperRoute.title(c,emptyMap(),image)
            "goalNet" -> GoalNet.title(c,image)
            "hardwood" -> Hardwood.title(c,image)
            "ironClock","duelSteel" -> IronClock.title(c,image)
            "anthill" -> Anthill.title(c,emptyMap(),image)
            "relicBook" -> RelicBook.title(c,emptyMap(),image)
            "claySlate" -> ClayMold.slate(c,image)
            "baseArmory" -> BaseArmory.title(c,emptyMap(),image)
            "towerRace" -> TowerRace.title(c,image)
            "wreckDash" -> WreckDash.title(c,emptyMap(),image)
            "tourRing" -> TourRing.title(c,image)
            "poolRoom" -> PoolRoom.title(c,emptyMap(),image)
            "raceGrid" -> RaceGrid.title(c,emptyMap(),image)
            "orbitScore" -> OrbitScore.title(c,image)
            "lessonBoard" -> LessonBoard.title(c,image)
            "monsterField" -> MonsterField.title(c,image)
            "parlorGauge" -> ParlorGauge.title(c,image)
            "clubLedger" -> ClubLedger.title(c,image)
            "kiwameTable" -> KiwameTable.title(c,image)
            "parlorHand" -> ParlorHand.title(c,image)
            "leagueDome" -> LeagueDome.title(c,image)
            "toukonRing", "toukonSecond" -> ToukonRing.title(c,image)
            "marbleRace" -> MarbleRace.title(c,image)
            "nightSea" -> NightSea.title(c,image)
            "zoolField" -> ZoolField.title(c,image)
            "hallClock" -> HallClock.title(c,image)
            "northIsland" -> NorthIsland.title(c,image)
            "riverVillage" -> RiverVillage.title(c,image)
            "puzzlePair" -> PuzzlePair.title(c,image)
            "wireRun" -> WireRun.title(c,image)
            "shogiDesk" -> ShogiDesk.title(c,image)
            "ninjaTiles" -> NinjaTiles.title(c,image)
            "wormCrates" -> WormCrates.title(c,emptyMap(),image)
            "dossier" -> Dossier.title(c,image)
            "skateDeck" -> SkateDeck.title(c,emptyMap(),image)
            "scroll" -> {
                TownScroll.background(c)
                c.drawBitmap(image,null,center(920f,920f*image.height/image.width),ink)
            }
            "sky" -> {
                val w = maxOf(1440f,width)
                c.drawBitmap(image,Rect(0,0,320,240),center(w,w*.75f),ink)
                val size = minOf(width*.86f,1080f*1.12f)
                val height = size*98/264
                c.drawCenteredImage(image,Rect(0,240,264,338),620f,1080f*.38f-height/2,size,height,ink)
            }
            "jungle" -> {
                val w = maxOf(width,1620f)
                // The lettering occupies columns 77..313 of the opaque forest.
                // On wider displays keep both sides covered as the crop vanishes.
                val x = 620f - minOf(w*195.5f/384f,w-width/2)
                c.drawBitmap(image,null,RectF(x,0f,x+w,w*2/3),ink)
            }
            "islands" -> {
                // The side clouds may leave the picture, the lettering never does.
                val s = minOf(width/268f,maxOf(width/320f,1080f/192f))
                c.drawBitmap(image,null,center(320f*s,maxOf(1080f,192f*s)),ink)
            }
            "gate" -> {
                val night = 0xff080d17.toInt()
                c.drawColor(night)
                val w = minOf(width,1080f*1.53f)
                val box = center(w,w*260/412)
                val l = box.left
                val r = box.right
                val y = box.top
                val edge = 75f * 1080 / (c.height.coerceAtLeast(1))
                val band = 260 + when {
                    width < 1340f -> 0
                    width < 1550f -> 64
                    else -> 128
                }
                val wash = Paint()
                c.drawBitmap(image,Rect(0,band,412,band+64),RectF(l,0f,r,y),ink)
                c.drawBitmap(image,Rect(0,0,412,260),box,ink)
                fun fade(x1:Float,y1:Float,x2:Float,y2:Float) {
                    wash.shader = LinearGradient(x1,y1,x2,y2,night,night and 0xffffff,Shader.TileMode.CLAMP)
                    c.drawRect(l,0f,r,box.bottom,wash)
                }
                fade(l,0f,l,y)
                fade(l,box.bottom,l,box.bottom-edge)
                if (w < width) {
                    fade(l,0f,l+edge,0f)
                    fade(r,0f,r-edge,0f)
                }
            }
        }
    }
}
