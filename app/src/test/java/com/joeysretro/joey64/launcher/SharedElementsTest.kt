package com.joeysretro.joey64.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One of each element (2026-11-05): one popup whose contents change, one page, one set of
 * rows, one type scale. A change to the shell then reaches every popup, page and row at once.
 * Like Chameleon's SettingsRowConventionTest, this fails the build when code goes around them.
 * When it trips, use the shared element it names (or grow that element), rather than deleting
 * the check.
 *
 * Covers the launcher package only (the emulator's MainActivity is its own thing); the in-game overlays drawn outside
 * it with their own colours and sizes are listed, deliberately, in [overlaysOutside].
 */
class SharedElementsTest {

    private val root = File("src/main/java/com/joeysretro/joey64/launcher")

    private data class Source(val path: String, val code: String)

    /** Every launcher source, with comments taken out so a KDoc mentioning `Dialog(` doesn't count. */
    private val sources: List<Source> by lazy {
        assertTrue("launcher sources not found from ${File(".").absolutePath}", root.isDirectory)
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { f ->
            val code = f.readText()
                .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
                .lines().joinToString("\n") { it.replace(Regex("//.*$"), "") }
            Source(f.relativeTo(root).invariantSeparatorsPath, code)
        }.toList()
    }

    private fun offenders(pattern: Regex, allowed: (String) -> Boolean) =
        sources.filter { !allowed(it.path) && pattern.containsMatchIn(it.code) }.map { it.path }

    /**
     * Drawn outside launcher/ with their own colours and sizes, on purpose (code audit 3, p8 L6): over any game picture
     * they keep light text on a dark panel, so they don't follow Appearance's light mode or the type scale. A new file
     * outside launcher/ that draws with Paint, its own sp sizes or plain white has to be added here, deliberately.
     */
    private val overlaysOutside = mapOf(
        "TvTyping.kt" to "the visible native IME editor in its own focusable TV window over the game",
        "StatsOverlay.kt" to "the stats overlay",
        "states/GameStates.kt" to "black bars around wide save previews, independent of the launcher theme",
        "netplay/NetChip.kt" to "the netplay players chip",
        "touch/TouchDraw.kt" to "the touch controls",
        "touch/TouchLayer.kt" to "the touch controls' window",
        "video/PictureImages.kt" to "draws the Joey64 frame picture, not UI",
        "video/Hdr.kt" to "the colour filter that dims those windows over an HDR game, not UI",
        "video/HdrPreview.kt" to "the calibration's built-in picture, not UI",
        "companion/OwnAreas.kt" to "a level map from the game, drawn with its own pictures",
        "companion/PackedArt.kt" to "the page from the game, drawn with its own pictures",
        "companion/PageArt.kt" to "the page from the game, drawn with its own pictures",
        "companion/PageBanks.kt" to "the page from the game, drawn with its own pictures",
        "companion/PagePanel.kt" to "the page from the game, drawn with its own pictures",
        "companion/RaceRows.kt" to "the page from the game, drawn with its own pictures",
        "companion/BattleBook.kt" to "the game's battle page, drawn with its own pictures and live party values",
        "companion/BattleField.kt" to "a page from the game, drawn with its own pictures",
        "companion/FlightFormation.kt" to "a page from the game, drawn with its own pictures",
        "companion/RoadDashboard.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpiralMountain.kt" to "a page from the game, drawn with its own pictures",
        "companion/Storybook.kt" to "a page from the game, drawn with its own pictures",
        "companion/TargetScope.kt" to "a page from the game, drawn with its own pictures",
        "companion/CourseRacers.kt" to "the racer portraits on the course map",
        "companion/BaselineScore.kt" to "a page from the game, drawn with its own pictures",
        "companion/BassFile.kt" to "a page from the game, drawn with its own pictures",
        "companion/BeatClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/BellPocket.kt" to "a page from the game, drawn with its own pictures",
        "companion/BoardGoods.kt" to "a page from the game, drawn with its own pictures",
        "companion/CabinPulse.kt" to "a page from the game, drawn with its own pictures",
        "companion/CapsuleBank.kt" to "a page from the game, drawn with its own pictures",
        "companion/ClubLedger.kt" to "a page from the game, drawn with its own pictures",
        "companion/CrayonDuel.kt" to "a page from the game, drawn with its own pictures",
        "companion/CrystalCompass.kt" to "a page from the game, drawn with its own pictures",
        "companion/DerbyDistance.kt" to "a page from the game, drawn with its own pictures",
        "companion/DetectiveClub.kt" to "a page from the game, drawn with its own pictures",
        "companion/EggTurn.kt" to "a page from the game, drawn with its own pictures",
        "companion/FamistaCount.kt" to "a page from the game, drawn with its own pictures",
        "companion/FlowerHand.kt" to "a page from the game, drawn with its own pictures",
        "companion/HallClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/HamsterVoice.kt" to "a page from the game, drawn with its own pictures",
        "companion/Hourouki.kt" to "a page from the game, drawn with its own pictures",
        "companion/InningLights.kt" to "a page from the game, drawn with its own pictures",
        "companion/JinseiGame.kt" to "a page from the game, drawn with its own pictures",
        "companion/KingCount.kt" to "a page from the game, drawn with its own pictures",
        "companion/KingInning.kt" to "a page from the game, drawn with its own pictures",
        "companion/KiwameTable.kt" to "a page from the game, drawn with its own pictures",
        "companion/LeagueDome.kt" to "a page from the game, drawn with its own pictures",
        "companion/LegionLock.kt" to "a page from the game, drawn with its own pictures",
        "companion/LessonBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/MahjongDo.kt" to "a page from the game, drawn with its own pictures",
        "companion/MahjongMaster.kt" to "a page from the game, drawn with its own pictures",
        "companion/MahjongMode.kt" to "a page from the game, drawn with its own pictures",
        "companion/MahjongSchool.kt" to "a page from the game, drawn with its own pictures",
        "companion/MarbleRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/MonsterField.kt" to "a page from the game, drawn with its own pictures",
        "companion/NightSea.kt" to "a page from the game, drawn with its own pictures",
        "companion/NinjaTiles.kt" to "a page from the game, drawn with its own pictures",
        "companion/NorthIsland.kt" to "a page from the game, drawn with its own pictures",
        "companion/OldCourse.kt" to "a page from the game, drawn with its own pictures",
        "companion/PachinkoClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/PandaDay.kt" to "a page from the game, drawn with its own pictures",
        "companion/ParcelRoute.kt" to "a page from the game, drawn with its own pictures",
        "companion/ParlorGauge.kt" to "a page from the game, drawn with its own pictures",
        "companion/ParlorHand.kt" to "a page from the game, drawn with its own pictures",
        "companion/PartyStacks.kt" to "a page from the game, drawn with its own pictures",
        "companion/PhotoRoom.kt" to "a page from the game, drawn with its own pictures",
        "companion/PitchClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/PuzzlePair.kt" to "a page from the game, drawn with its own pictures",
        "companion/ResortFace.kt" to "a page from the game, drawn with its own pictures",
        "companion/RiverVillage.kt" to "a page from the game, drawn with its own pictures",
        "companion/RobotLab.kt" to "a page from the game, drawn with its own pictures",
        "companion/ScenarioPair.kt" to "a page from the game, drawn with its own pictures",
        "companion/ShogiDesk.kt" to "a page from the game, drawn with its own pictures",
        "companion/ShogiPosition.kt" to "a page from the game, drawn with its own pictures",
        "companion/SoccerBadge.kt" to "a page from the game, drawn with its own pictures",
        "companion/SolidFlight.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpiritRound.kt" to "a page from the game, drawn with its own pictures",
        "companion/StableGate.kt" to "a page from the game, drawn with its own pictures",
        "companion/StageMeter.kt" to "a page from the game, drawn with its own pictures",
        "companion/StreetHearts.kt" to "a page from the game, drawn with its own pictures",
        "companion/SumoEdit.kt" to "a page from the game, drawn with its own pictures",
        "companion/SumoRing.kt" to "a page from the game, drawn with its own pictures",
        "companion/SunPairs.kt" to "a page from the game, drawn with its own pictures",
        "companion/TackleCard.kt" to "a page from the game, drawn with its own pictures",
        "companion/ToukonRing.kt" to "a page from the game, drawn with its own pictures",
        "companion/TrumpChapter.kt" to "a page from the game, drawn with its own pictures",
        "companion/WireRun.kt" to "a page from the game, drawn with its own pictures",
        "companion/ZoolField.kt" to "a page from the game, drawn with its own pictures",
        "companion/BalloonCourse.kt" to "a page from the game, drawn with its own pictures",
        "companion/CloudFlight.kt" to "a page from the game, drawn with its own pictures",
        "companion/FinishFlag.kt" to "a page from the game, drawn with its own pictures",
        "companion/KongTree.kt" to "a page from the game, drawn with its own pictures",
        "companion/PodRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/PubBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/RebelBriefing.kt" to "a page from the game, drawn with its own pictures",
        "companion/SkyCircuit.kt" to "a page from the game, drawn with its own pictures",
        "companion/SmashStage.kt" to "a page from the game, drawn with its own pictures",
        "companion/TennisBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/TowerClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/WaveRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/BayBridge.kt" to "a page from the game, drawn with its own pictures",
        "companion/BeetleDash.kt" to "a page from the game, drawn with its own pictures",
        "companion/BlitzField.kt" to "a page from the game, drawn with its own pictures",
        "companion/BombBase.kt" to "a page from the game, drawn with its own pictures",
        "companion/CampaignChart.kt" to "a page from the game, drawn with its own pictures",
        "companion/CanopyBridge.kt" to "a page from the game, drawn with its own pictures",
        "companion/Clancer.kt" to "a page from the game, drawn with its own pictures",
        "companion/CommandDeck.kt" to "a page from the game, drawn with its own pictures",
        "companion/CornerCards.kt" to "a page from the game, drawn with its own pictures",
        "companion/DeskRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/DigScanner.kt" to "a page from the game, drawn with its own pictures",
        "companion/DirtTrack.kt" to "a page from the game, drawn with its own pictures",
        "companion/DuckClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/DungeonAltar.kt" to "a page from the game, drawn with its own pictures",
        "companion/EvidenceCase.kt" to "a page from the game, drawn with its own pictures",
        "companion/ExoticWheel.kt" to "a page from the game, drawn with its own pictures",
        "companion/FarmCalendar.kt" to "a page from the game, drawn with its own pictures",
        "companion/FestivalStall.kt" to "a page from the game, drawn with its own pictures",
        "companion/FlightDeck.kt" to "a page from the game, drawn with its own pictures",
        "companion/ForestHelper.kt" to "a page from the game, drawn with its own pictures",
        "companion/FruitBook.kt" to "a page from the game, drawn with its own pictures",
        "companion/GadgetWatch.kt" to "a page from the game, drawn with its own pictures",
        "companion/GeminiChamber.kt" to "a page from the game, drawn with its own pictures",
        "companion/GloveBall.kt" to "a page from the game, drawn with its own pictures",
        "companion/GothicWindow.kt" to "a page from the game, drawn with its own pictures",
        "companion/GreenBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/GripTape.kt" to "a page from the game, drawn with its own pictures",
        "companion/HeroCheck.kt" to "a page from the game, drawn with its own pictures",
        "companion/HunterBow.kt" to "a page from the game, drawn with its own pictures",
        "companion/HydroScope.kt" to "a page from the game, drawn with its own pictures",
        "companion/IronGate.kt" to "a page from the game, drawn with its own pictures",
        "companion/LumGrove.kt" to "a page from the game, drawn with its own pictures",
        "companion/MarineBar.kt" to "a page from the game, drawn with its own pictures",
        "companion/NabooRack.kt" to "a page from the game, drawn with its own pictures",
        "companion/NeonRoute.kt" to "a page from the game, drawn with its own pictures",
        "companion/OverdriveTracker.kt" to "a page from the game, drawn with its own pictures",
        "companion/ParkGuide.kt" to "a page from the game, drawn with its own pictures",
        "companion/PartyIslands.kt" to "a page from the game, drawn with its own pictures",
        "companion/PartyPopUp.kt" to "a page from the game, drawn with its own pictures",
        "companion/PartyTable.kt" to "a page from the game, drawn with its own pictures",
        "companion/PerfectFile.kt" to "a page from the game, drawn with its own pictures",
        "companion/PitBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/IndyBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/PitWall.kt" to "a page from the game, drawn with its own pictures",
        "companion/RacingVisor.kt" to "a page from the game, drawn with its own pictures",
        "companion/RoadPack.kt" to "a page from the game, drawn with its own pictures",
        "companion/RobotArena.kt" to "a page from the game, drawn with its own pictures",
        "companion/RushNeon.kt" to "a page from the game, drawn with its own pictures",
        "companion/ShelterDoor.kt" to "a page from the game, drawn with its own pictures",
        "companion/SiliconCircuit.kt" to "a page from the game, drawn with its own pictures",
        "companion/SilkCourt.kt" to "a page from the game, drawn with its own pictures",
        "companion/SiteSurvey.kt" to "a page from the game, drawn with its own pictures",
        "companion/SkiLift.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnapAlbum.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnowBoards.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnowTown.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpeedwaySign.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpiritAtlas.kt" to "a page from the game, drawn with its own pictures",
        "companion/SplitGate.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpyTV.kt" to "a page from the game, drawn with its own pictures",
        "companion/StarOrbit.kt" to "a page from the game, drawn with its own pictures",
        "companion/SunsetHighway.kt" to "a page from the game, drawn with its own pictures",
        "companion/SupplyCrate.kt" to "a page from the game, drawn with its own pictures",
        "companion/TankScope.kt" to "a page from the game, drawn with its own pictures",
        "companion/TeamSheet.kt" to "a page from the game, drawn with its own pictures",
        "companion/TemplePuzzle.kt" to "a page from the game, drawn with its own pictures",
        "companion/TicketBooth.kt" to "a page from the game, drawn with its own pictures",
        "companion/TonicFizz.kt" to "a page from the game, drawn with its own pictures",
        "companion/TownScroll.kt" to "a page from the game, drawn with its own pictures",
        "companion/ToyTrack.kt" to "a page from the game, drawn with its own pictures",
        "companion/TrophyWall.kt" to "a page from the game, drawn with its own pictures",
        "companion/VertRamp.kt" to "a page from the game, drawn with its own pictures",
        "companion/AdiaDock.kt" to "a page from the game, drawn with its own pictures",
        "companion/AeroScope.kt" to "a page from the game, drawn with its own pictures",
        "companion/AidynJournal.kt" to "a page from the game, drawn with its own pictures",
        "companion/AirRider.kt" to "a page from the game, drawn with its own pictures",
        "companion/AlleyFight.kt" to "a page from the game, drawn with its own pictures",
        "companion/AlpineRun.kt" to "a page from the game, drawn with its own pictures",
        "companion/BarrelStack.kt" to "a page from the game, drawn with its own pictures",
        "companion/BikeConsole.kt" to "a page from the game, drawn with its own pictures",
        "companion/BoutClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/BrainCell.kt" to "a page from the game, drawn with its own pictures",
        "companion/BrickGrid.kt" to "a page from the game, drawn with its own pictures",
        "companion/BubblePress.kt" to "a page from the game, drawn with its own pictures",
        "companion/BullCircuit.kt" to "a page from the game, drawn with its own pictures",
        "companion/CapsuleGlass.kt" to "a page from the game, drawn with its own pictures",
        "companion/CarrierLaunch.kt" to "a page from the game, drawn with its own pictures",
        "companion/CastleVault.kt" to "a page from the game, drawn with its own pictures",
        "companion/ChampionBelt.kt" to "a page from the game, drawn with its own pictures",
        "companion/ChannelDial.kt" to "a page from the game, drawn with its own pictures",
        "companion/CityWreck.kt" to "a page from the game, drawn with its own pictures",
        "companion/ClayMold.kt" to "a page from the game, drawn with its own pictures",
        "companion/ConvoyRadio.kt" to "a page from the game, drawn with its own pictures",
        "companion/CornerPad.kt" to "a page from the game, drawn with its own pictures",
        "companion/CryptLid.kt" to "a page from the game, drawn with its own pictures",
        "companion/CubeArena.kt" to "a page from the game, drawn with its own pictures",
        "companion/DeedLedger.kt" to "a page from the game, drawn with its own pictures",
        "companion/DerbyCircuit.kt" to "a page from the game, drawn with its own pictures",
        "companion/DuckConsole.kt" to "a page from the game, drawn with its own pictures",
        "companion/FieldCase.kt" to "a page from the game, drawn with its own pictures",
        "companion/FuseClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/GoldBlades.kt" to "a page from the game, drawn with its own pictures",
        "companion/GridGantry.kt" to "a page from the game, drawn with its own pictures",
        "companion/HarvestAtlas.kt" to "a page from the game, drawn with its own pictures",
        "companion/HiveOrder.kt" to "a page from the game, drawn with its own pictures",
        "companion/InstrumentPage.kt" to "a page from the game, drawn with its own pictures",
        "companion/MazeTreats.kt" to "a page from the game, drawn with its own pictures",
        "companion/NitroRing.kt" to "a page from the game, drawn with its own pictures",
        "companion/NovaBomb.kt" to "a page from the game, drawn with its own pictures",
        "companion/PuzzleGrid.kt" to "a page from the game, drawn with its own pictures",
        "companion/RallyCard.kt" to "a page from the game, drawn with its own pictures",
        "companion/ResidentDrawing.kt" to "a page from the game, drawn with its own pictures",
        "companion/AirportArmor.kt" to "a page from the game, drawn with its own pictures",
        "companion/AlpineRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/Anthill.kt" to "a page from the game, drawn with its own pictures",
        "companion/AttitudeClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/BaseArmory.kt" to "a page from the game, drawn with its own pictures",
        "companion/BeastGrid.kt" to "a page from the game, drawn with its own pictures",
        "companion/BlackDogs.kt" to "a page from the game, drawn with its own pictures",
        "companion/Blades.kt" to "a page from the game, drawn with its own pictures",
        "companion/BlastIsland.kt" to "a page from the game, drawn with its own pictures",
        "companion/BowlRack.kt" to "a page from the game, drawn with its own pictures",
        "companion/BreachMap.kt" to "a page from the game, drawn with its own pictures",
        "companion/Breakaway.kt" to "a page from the game, drawn with its own pictures",
        "companion/BubbleDrop.kt" to "a page from the game, drawn with its own pictures",
        "companion/CatClub.kt" to "a page from the game, drawn with its own pictures",
        "companion/Chicago.kt" to "a page from the game, drawn with its own pictures",
        "companion/CircusOrbit.kt" to "a page from the game, drawn with its own pictures",
        "companion/CoastRally.kt" to "a page from the game, drawn with its own pictures",
        "companion/CoastTrail.kt" to "a page from the game, drawn with its own pictures",
        "companion/CollegeCourt.kt" to "a page from the game, drawn with its own pictures",
        "companion/CommandPost.kt" to "a page from the game, drawn with its own pictures",
        "companion/CountryRun.kt" to "a page from the game, drawn with its own pictures",
        "companion/CourtClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/Cup98.kt" to "a page from the game, drawn with its own pictures",
        "companion/CupBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/CupPitch.kt" to "a page from the game, drawn with its own pictures",
        "companion/DesertTee.kt" to "a page from the game, drawn with its own pictures",
        "companion/DiamondCount.kt" to "a page from the game, drawn with its own pictures",
        "companion/DiamondSpeed.kt" to "a page from the game, drawn with its own pictures",
        "companion/DirtOrder.kt" to "a page from the game, drawn with its own pictures",
        "companion/DirtSprint.kt" to "a page from the game, drawn with its own pictures",
        "companion/DogTags.kt" to "a page from the game, drawn with its own pictures",
        "companion/Dossier.kt" to "a page from the game, drawn with its own pictures",
        "companion/DriveTime.kt" to "a page from the game, drawn with its own pictures",
        "companion/DuelSteel.kt" to "a page from the game, drawn with its own pictures",
        "companion/DuelStone.kt" to "a page from the game, drawn with its own pictures",
        "companion/ExtremeClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/FieldOrders.kt" to "a page from the game, drawn with its own pictures",
        "companion/FifaTime.kt" to "a page from the game, drawn with its own pictures",
        "companion/FirstCourt.kt" to "a page from the game, drawn with its own pictures",
        "companion/FlightMap.kt" to "a page from the game, drawn with its own pictures",
        "companion/FrostBar.kt" to "a page from the game, drawn with its own pictures",
        "companion/Furry.kt" to "a page from the game, drawn with its own pictures",
        "companion/GenePods.kt" to "a page from the game, drawn with its own pictures",
        "companion/GoalNet.kt" to "a page from the game, drawn with its own pictures",
        "companion/GrandTour.kt" to "a page from the game, drawn with its own pictures",
        "companion/GrassCourt.kt" to "a page from the game, drawn with its own pictures",
        "companion/Gridiron.kt" to "a page from the game, drawn with its own pictures",
        "companion/HallMap.kt" to "a page from the game, drawn with its own pictures",
        "companion/Hardwood.kt" to "a page from the game, drawn with its own pictures",
        "companion/Hardwood99.kt" to "a page from the game, drawn with its own pictures",
        "companion/HomePlate.kt" to "a page from the game, drawn with its own pictures",
        "companion/HoneyBook.kt" to "a page from the game, drawn with its own pictures",
        "companion/Hoops.kt" to "a page from the game, drawn with its own pictures",
        "companion/HuntBook.kt" to "a page from the game, drawn with its own pictures",
        "companion/Hyper.kt" to "a page from the game, drawn with its own pictures",
        "companion/IceCup.kt" to "a page from the game, drawn with its own pictures",
        "companion/IceTime.kt" to "a page from the game, drawn with its own pictures",
        "companion/IceVisor.kt" to "a page from the game, drawn with its own pictures",
        "companion/IronClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/IvoryBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/JamBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/JamClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/JetRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/LakeCast.kt" to "a page from the game, drawn with its own pictures",
        "companion/LakeTime.kt" to "a page from the game, drawn with its own pictures",
        "companion/LetterStage.kt" to "a page from the game, drawn with its own pictures",
        "companion/MaddenDrive.kt" to "a page from the game, drawn with its own pictures",
        "companion/MarshAltar.kt" to "a page from the game, drawn with its own pictures",
        "companion/MarshHud.kt" to "a page from the game, drawn with its own pictures",
        "companion/MetalRally.kt" to "a page from the game, drawn with its own pictures",
        "companion/MonacoPit.kt" to "a page from the game, drawn with its own pictures",
        "companion/MudTrack.kt" to "a page from the game, drawn with its own pictures",
        "companion/MuseumCabinet.kt" to "a page from the game, drawn with its own pictures",
        "companion/MysteryVan.kt" to "a page from the game, drawn with its own pictures",
        "companion/Nagano.kt" to "a page from the game, drawn with its own pictures",
        "companion/NightGame.kt" to "a page from the game, drawn with its own pictures",
        "companion/NightWatch.kt" to "a page from the game, drawn with its own pictures",
        "companion/Ninth.kt" to "a page from the game, drawn with its own pictures",
        "companion/OffRoad.kt" to "a page from the game, drawn with its own pictures",
        "companion/OrbitScore.kt" to "a page from the game, drawn with its own pictures",
        "companion/PalmSign.kt" to "a page from the game, drawn with its own pictures",
        "companion/PaperRoute.kt" to "a page from the game, drawn with its own pictures",
        "companion/Pennant.kt" to "a page from the game, drawn with its own pictures",
        "companion/PinDeck.kt" to "a page from the game, drawn with its own pictures",
        "companion/PitchSpeed.kt" to "a page from the game, drawn with its own pictures",
        "companion/PocketBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/PoleGrid.kt" to "a page from the game, drawn with its own pictures",
        "companion/PoolRoom.kt" to "a page from the game, drawn with its own pictures",
        "companion/Quiz.kt" to "a page from the game, drawn with its own pictures",
        "companion/QuizStage.kt" to "a page from the game, drawn with its own pictures",
        "companion/RaceGrid.kt" to "a page from the game, drawn with its own pictures",
        "companion/RainbowOps.kt" to "a page from the game, drawn with its own pictures",
        "companion/RallyGarage.kt" to "a page from the game, drawn with its own pictures",
        "companion/RallyTime.kt" to "a page from the game, drawn with its own pictures",
        "companion/RavenDrive.kt" to "a page from the game, drawn with its own pictures",
        "companion/Ravine.kt" to "a page from the game, drawn with its own pictures",
        "companion/RazorClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/RelicBook.kt" to "a page from the game, drawn with its own pictures",
        "companion/RescueScope.kt" to "a page from the game, drawn with its own pictures",
        "companion/RescueSphere.kt" to "a page from the game, drawn with its own pictures",
        "companion/Rift.kt" to "a page from the game, drawn with its own pictures",
        "companion/RingGold.kt" to "a page from the game, drawn with its own pictures",
        "companion/Ringside.kt" to "a page from the game, drawn with its own pictures",
        "companion/RinkBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/RunnerPage.kt" to "a page from the game, drawn with its own pictures",
        "companion/SalvageGauge.kt" to "a page from the game, drawn with its own pictures",
        "companion/SecondRound.kt" to "a page from the game, drawn with its own pictures",
        "companion/Showtime.kt" to "a page from the game, drawn with its own pictures",
        "companion/SkateDeck.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnoCircuit.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnowCircuit.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnowGames.kt" to "a page from the game, drawn with its own pictures",
        "companion/SnowRun.kt" to "a page from the game, drawn with its own pictures",
        "companion/Speedway.kt" to "a page from the game, drawn with its own pictures",
        "companion/Sprint.kt" to "a page from the game, drawn with its own pictures",
        "companion/StadiumClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/StarBowl.kt" to "a page from the game, drawn with its own pictures",
        "companion/SteelArena.kt" to "a page from the game, drawn with its own pictures",
        "companion/SteelClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/StockOval.kt" to "a page from the game, drawn with its own pictures",
        "companion/StockTrack.kt" to "a page from the game, drawn with its own pictures",
        "companion/StoneGate.kt" to "a page from the game, drawn with its own pictures",
        "companion/StreetBlocks.kt" to "a page from the game, drawn with its own pictures",
        "companion/StrikeCount.kt" to "a page from the game, drawn with its own pictures",
        "companion/StrikeOps.kt" to "a page from the game, drawn with its own pictures",
        "companion/Summit.kt" to "a page from the game, drawn with its own pictures",
        "companion/Talisman.kt" to "a page from the game, drawn with its own pictures",
        "companion/TapCounter.kt" to "a page from the game, drawn with its own pictures",
        "companion/TempleFight.kt" to "a page from the game, drawn with its own pictures",
        "companion/TorqueClock.kt" to "a page from the game, drawn with its own pictures",
        "companion/Touchline.kt" to "a page from the game, drawn with its own pictures",
        "companion/TourGuide.kt" to "a page from the game, drawn with its own pictures",
        "companion/TourRing.kt" to "a page from the game, drawn with its own pictures",
        "companion/TowerRace.kt" to "a page from the game, drawn with its own pictures",
        "companion/Townsville.kt" to "a page from the game, drawn with its own pictures",
        "companion/VelvetTable.kt" to "a page from the game, drawn with its own pictures",
        "companion/WaialaeBoard.kt" to "a page from the game, drawn with its own pictures",
        "companion/WidePlate.kt" to "a page from the game, drawn with its own pictures",
        "companion/WormCrates.kt" to "a page from the game, drawn with its own pictures",
        "companion/WreckDash.kt" to "a page from the game, drawn with its own pictures",
        "companion/Wrestle.kt" to "a page from the game, drawn with its own pictures",
        "companion/ZoneCourt.kt" to "a page from the game, drawn with its own pictures",
        "companion/RingLights.kt" to "a page from the game, drawn with its own pictures",
        "companion/RuneArch.kt" to "a page from the game, drawn with its own pictures",
        "companion/Sidearm.kt" to "a page from the game, drawn with its own pictures",
        "companion/SinTarget.kt" to "a page from the game, drawn with its own pictures",
        "companion/SkyTrial.kt" to "a page from the game, drawn with its own pictures",
        "companion/SkylineWeb.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpiderDials.kt" to "a page from the game, drawn with its own pictures",
        "companion/StarFlight.kt" to "a page from the game, drawn with its own pictures",
        "companion/TongueTrail.kt" to "a page from the game, drawn with its own pictures",
        "companion/ToyBox.kt" to "a page from the game, drawn with its own pictures",
        "companion/UtilityBelt.kt" to "a page from the game, drawn with its own pictures",
        "companion/WaterWorks.kt" to "a page from the game, drawn with its own pictures",
        "companion/WonderWorks.kt" to "a page from the game, drawn with its own pictures",
        "companion/WreckTour.kt" to "a page from the game, drawn with its own pictures",
        "companion/WorldCard.kt" to "a page from the game, drawn with its own pictures",
        "companion/CubeDuel.kt" to "a page from the game, drawn with its own pictures",
        "companion/LevelPictures.kt" to "a page from the game, drawn with its own pictures",
        "companion/MatchScores.kt" to "a page from the game, drawn with its own pictures",
        "companion/PilotGauge.kt" to "a page from the game, drawn with its own pictures",
        "companion/StadiumBout.kt" to "a page from the game, drawn with its own pictures",
        "companion/StadiumParty.kt" to "a page from the game, drawn with its own pictures",
        "companion/VersusRadar.kt" to "a page from the game, drawn with its own pictures",
        "companion/VillageTalk.kt" to "a page from the game, drawn with its own pictures",
        "companion/MoveBook.kt" to "a page from the game, drawn with its own pictures",
        "companion/TattleCard.kt" to "a page from the game, drawn with its own pictures",
        "companion/TeamCard.kt" to "a page from the game, drawn with its own pictures",
        "companion/CabDial.kt" to "a page from the game, drawn with its own pictures",
        "companion/CourtRecords.kt" to "a page from the game, drawn with its own pictures",
        "companion/LaceCounter.kt" to "a page from the game, drawn with its own pictures",
        "companion/CityTerrain.kt" to "a page from the game, drawn with its own pictures",
        "companion/PiecePreview.kt" to "a page from the game, drawn with its own pictures",
        "companion/PowerMonitor.kt" to "a page from the game, drawn with its own pictures",
        "companion/ValleyTrail.kt" to "a page from the game, drawn with its own pictures",
        "HeldPicture.kt" to "the game's own picture held over a start from a state, not UI (its onDraw is a draw listener)",
    )

    @Test fun overlaysOutsideTheLauncherAreDeliberate() {
        val app = File("src/main/java/com/joeysretro/joey64")
        val drawing = Regex("""override fun onDraw\(|\bPaint\(|TypedValue\.COMPLEX_UNIT_SP|setTextSize\(|Color\.WHITE""")
        val found = app.walkTopDown().filter { it.isFile && it.extension == "kt" && !it.startsWith(root) }
            .filter { drawing.containsMatchIn(it.readText()) }.map { it.relativeTo(app).invariantSeparatorsPath }.toSet()
        assertTrue("draws its own UI outside launcher/ but isn't in overlaysOutside: ${found - overlaysOutside.keys}",
            (found - overlaysOutside.keys).isEmpty())
        assertTrue("in overlaysOutside but draws nothing of its own now: ${overlaysOutside.keys - found}",
            (overlaysOutside.keys - found).isEmpty())
    }

    @Test fun everyPickerSaysWhenFilesIsMissing() {
        // A plain launch closes the app when Android's Files app is off or missing: pickers go through rememberFilePicker.
        val app = File("src/main/java/com/joeysretro/joey64")
        val plain = Regex("""(rememberLauncherForActivityResult|registerForActivityResult)\s*\(\s*([\w.]+)""")
        val bad = app.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name != "FilePicker.kt" }.flatMap { f ->
            plain.findAll(f.readText()).map { it.groupValues[2] }.filter { !it.contains("RequestPermission") && !it.contains("RequestMultiplePermissions") }.map { "${f.name}: $it" }
        }.toList()
        assertTrue("open pickers with rememberFilePicker: $bad", bad.isEmpty())
        // The game screen's own two, which catch it themselves.
        val byHand = app.walkTopDown().filter { it.isFile && Regex("""ACTION_(OPEN_DOCUMENT|CREATE_DOCUMENT|GET_CONTENT|PICK)\b|ACTION_OPEN_DOCUMENT_TREE""").containsMatchIn(it.readText()) }
            .map { it.relativeTo(app).invariantSeparatorsPath }.toSet()
        assertEquals(setOf("MainActivity.kt", "video/PlayerFile.kt"), byHand)
    }

    @Test fun onePopupWindow() {
        // Every popup is JoeyDialog with its own contents; nothing opens another kind of window.
        val bad = offenders(Regex("""\b(Dialog|Popup|AlertDialog|BasicAlertDialog|ModalBottomSheet|DropdownMenu|DatePickerDialog)\s*\(""")) {
            it == "components/JoeyDialog.kt" || it == "components/PopupLayers.kt" // JoeyDialog's own window, or its layer on another screen
        }
        assertTrue("open popups with JoeyDialog, not their own window: $bad", bad.isEmpty())
    }

    @Test fun typeSizesOnlyInTheTheme() {
        // Text sizes, weights and families are the type scale in theme/Type.kt.
        val bad = offenders(Regex("""\bfontSize\s*=|\d\.sp\b|\d+\.sp\b|\bTextStyle\s*\(|\bFontFamily\s*\(""")) { it.startsWith("theme/") }
        assertTrue("use JoeyTheme.type instead of setting a text size here: $bad", bad.isEmpty())
    }

    @Test fun everyTextTakesAStyleFromTheTypeScale() {
        val bad = ArrayList<String>()
        for (s in sources) {
            if (s.path.startsWith("theme/")) continue
            for (args in calls(s.code, "Text")) if (!Regex("""\bstyle\s*=""").containsMatchIn(args)) bad += "${s.path}: Text(${args.take(40)}"
        }
        assertTrue("give every Text a style from JoeyTheme.type: $bad", bad.isEmpty())
    }

    @Test fun coloursOnlyInTheTheme() {
        // Colours come from JoeyTheme.colors, so dark and light can't drift apart.
        val bad = offenders(Regex("""\bColor\s*\(\s*0x""")) { it.startsWith("theme/") }
        assertTrue("use JoeyTheme.colors instead of a colour here: $bad", bad.isEmpty())
    }

    /** The argument lists of every call to [name] (balanced parentheses). */
    private fun calls(code: String, name: String): List<String> {
        val out = ArrayList<String>()
        val start = Regex("""(?<![\w.])$name\s*\(""")
        for (m in start.findAll(code)) {
            var depth = 1
            var i = m.range.last + 1
            while (i < code.length && depth > 0) {
                when (code[i]) { '(' -> depth++; ')' -> depth-- }
                i++
            }
            out += code.substring(m.range.last + 1, (i - 1).coerceAtLeast(m.range.last + 1))
        }
        return out
    }
}
