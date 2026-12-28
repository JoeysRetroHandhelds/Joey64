package com.joeysretro.joey64.launcher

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
        "StatsOverlay.kt" to "the stats overlay",
        "netplay/NetChip.kt" to "the netplay players chip",
        "touch/TouchDraw.kt" to "the touch controls",
        "touch/TouchLayer.kt" to "the touch controls' window",
        "video/PictureImages.kt" to "draws the Joey64 frame picture, not UI",
        "video/Hdr.kt" to "the colour filter that dims those windows over an HDR game, not UI",
        "video/HdrPreview.kt" to "the calibration's built-in picture, not UI",
        "companion/PackedArt.kt" to "the page from the game, drawn with its own pictures",
        "companion/PageArt.kt" to "the page from the game, drawn with its own pictures",
        "companion/PageBanks.kt" to "the page from the game, drawn with its own pictures",
        "companion/PagePanel.kt" to "the page from the game, drawn with its own pictures",
        "companion/RaceRows.kt" to "the page from the game, drawn with its own pictures",
        "companion/BattleField.kt" to "a page from the game, drawn with its own pictures",
        "companion/FlightFormation.kt" to "a page from the game, drawn with its own pictures",
        "companion/RoadDashboard.kt" to "a page from the game, drawn with its own pictures",
        "companion/SpiralMountain.kt" to "a page from the game, drawn with its own pictures",
        "companion/Storybook.kt" to "a page from the game, drawn with its own pictures",
        "companion/TargetScope.kt" to "a page from the game, drawn with its own pictures",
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
