package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameCropTest {
    private val unset = VideoSettings.resolve(emptyMap(), null)

    @Test fun ocarinaGetsNormalInEveryRegion() {
        for (code in listOf("CZLE", "CZLJ", "NZLP", "NZLG", "czl")) assertEquals(code, 8, GameCrop.of(code, unset))
    }

    @Test fun donkeyKong64GetsNormalInEveryRegion() {
        for (code in listOf("NDOE", "NDOJ", "NDOP")) assertEquals(code, 8, GameCrop.of(code, unset))
        assertEquals("Normal (this game's default)", GameCrop.label(com.joeysretro.joey64.TestWords, "NDOE", unset))
    }

    @Test fun beetleAdventureRacingGetsExact14() {
        for (code in listOf("NNSE", "NNSP")) assertEquals(code, 14, GameCrop.of(code, unset))
        assertEquals("Crop · 6% (this game's default)", GameCrop.label(com.joeysretro.joey64.TestWords, "NNSE", unset))
    }

    @Test fun theCropSheetsSizes() {
        assertEquals(4, GameCrop.of("NPWJ", unset)) // Pilotwings 64 (Japan): Thin, every region
        assertEquals(4, GameCrop.of("NPWE", unset))
        assertEquals(8, GameCrop.of("NTME", unset)) // Mischief Makers: Normal
        assertEquals(12, GameCrop.of("NDNE", unset)) // Duke Nukem 64: Wide
        assertEquals(4, GameCrop.of("NB2P", unset)) // NBA Pro 99 and NBA in the Zone 2 share NB2 and its size
        assertEquals(4, GameCrop.of("NB2J", unset))
        assertNull("Dual Heroes: no size fits", GameCrop.lines("NDHJ", unset))
    }

    @Test fun cropPass3GoesByRegion() {
        assertEquals(16, GameCrop.of("NKTP", unset)) // Mario Kart 64 (Europe): PAL bars, Widest
        assertNull("Mario Kart 64 (USA) has no bars", GameCrop.lines("NKTE", unset))
        assertEquals(16, GameCrop.of("NABP", unset)) // Airboarder 64 (Europe) over the Japanese one's Normal
        assertEquals(8, GameCrop.of("NABJ", unset))
        assertEquals(8, GameCrop.of("NHOE", unset)) // NHL Blades of Steel '99 (USA) and NHL Pro 99 (Europe) share NHO
        assertEquals(4, GameCrop.of("NHOP", unset))
        assertEquals("Super Mario 64 (USA): Thin, like Shindou (2026-11-28)", 4, GameCrop.of("NSME", unset))
        assertEquals(16, GameCrop.of(GameCrop.keyOf("NSME", "a74738d03aca4e51690408d203e86d49"), unset))
        assertEquals(4, GameCrop.of("NSMJ", unset)) // Super Mario 64 (Japan) (Shindou Edition): Thin
    }

    @Test fun otherRegionsOfCroppedGames() {
        assertEquals(8, GameCrop.of("NK4E", unset)) // Kirby 64 (USA), like Europe and Japan
        assertEquals(12, GameCrop.of("NMXE", unset)) // Excitebike 64 (USA), like its LodgeNet copy
        assertEquals(16, GameCrop.of("NPWP", unset)) // Pilotwings 64 (Europe): PAL bars over the NPW Thin
        assertEquals(4, GameCrop.of("NPWE", unset))
        assertEquals(12, GameCrop.of("NB9P", unset)) // NBA Jam 99 (Europe): the copy measured in play keeps Wide
        assertEquals(4, GameCrop.of(GameCrop.keyOf("NMGE", "40246128052b0aa0fffc7a06a72930f2"), unset)) // F1 Racing Championship (USA) (Beta)
        assertNull("Monaco Grand Prix (USA) shares NMGE and has no border", GameCrop.lines("NMGE", unset))
        val dkrRev1 = GameCrop.keyOf("NDYP", "6b2bafe540e0af052a78e85b992be999")
        assertNull("Diddy Kong Racing (Europe) (Rev 1) has no border (2026-11-28)", GameCrop.lines(dkrRev1, unset))
        assertEquals(0, GameCrop.of(dkrRev1, unset))
        assertEquals("Off", GameCrop.label(com.joeysretro.joey64.TestWords, dkrRev1, unset))
        assertEquals(12, GameCrop.of(dkrRev1, VideoSettings.resolve(mapOf(VideoKey.Crop to "12"), null)))
        assertEquals(8, GameCrop.of(GameCrop.keyOf("NDYP", "0f0b7b78b345fbf2581d834cb4a81245"), unset)) // the original keeps Normal
        // 2026-11-28: copies with no border that share a cropped code
        assertNull("Mario Tennis (Europe) (Wii Virtual Console) has no border", GameCrop.lines(GameCrop.keyOf("NM8P", "d40fb0e87996af902eff9c194027fc3b"), unset))
        assertEquals(8, GameCrop.of("NM8P", unset)) // its code's other copies keep Normal 8
        assertNull("NFL Quarterback Club 98 (USA) has no border", GameCrop.lines(GameCrop.keyOf("NQ8E", "709f966c30ce6df1833e95740a5a2ab2"), unset))
        assertEquals(4, GameCrop.of("NQ8E", unset)) // its code's other copies keep Thin 4
        assertNull("Duke Nukem 64 (Europe) has no border", GameCrop.lines(GameCrop.keyOf("NDNP", "8657cba95c409b74c1f5632cbc36643f"), unset))
        assertEquals(12, GameCrop.of("NDNP", unset)) // its code's other copies keep Wide 12
        assertNull("Duke Nukem 64 (France) has no border", GameCrop.lines(GameCrop.keyOf("NDNF", "e2e79c7167bdb26e176d220904739c91"), unset))
        assertEquals(12, GameCrop.of("NDNF", unset)) // its code's other copies keep Wide 12
        assertNull("Star Wars - Rogue Squadron (Europe) (En,Fr,De) has no border", GameCrop.lines(GameCrop.keyOf("NRSP", "7f919d2e35cbe561e139ae8fe93aca86"), unset))
        assertEquals(8, GameCrop.of("NRSP", unset)) // its code's other copies keep Normal 8
    }

    @Test fun gamesWithNoCodeGoByMd5() {
        val toonPanic = "b6fd2a048d1f4f324cebc97ba09872bb"
        assertEquals("md5:$toonPanic", GameCrop.keyOf(null, toonPanic.uppercase()))
        assertEquals(8, GameCrop.of(GameCrop.keyOf(null, toonPanic), unset))
        assertEquals(12, GameCrop.of(GameCrop.keyOf(null, "e0901d23a7e24e938fa62975856bd7f0"), unset))
        assertEquals("NDOE", GameCrop.keyOf("NDOE", "00000000000000000000000000000000"))
        assertNull(GameCrop.keyOf(null, null))
        assertNull(GameCrop.lines("md5:00000000000000000000000000000000", unset))
        assertEquals("Normal (this game's default)", GameCrop.label(com.joeysretro.joey64.TestWords, "md5:$toonPanic", unset))
    }

    @Test fun otherGamesKeepCropOff() {
        assertNull(GameCrop.lines("NKTE", unset))
        assertEquals(0, GameCrop.of("NKTE", unset))
        assertEquals(0, GameCrop.of(null, unset))
        assertEquals(0, GameCrop.of("", unset))
    }

    @Test fun thePlayersChoiceWins() {
        val allOff = VideoSettings.resolve(mapOf(VideoKey.Crop to "0"), null)
        assertEquals(0, GameCrop.of("CZLE", allOff))
        val gameWide = VideoSettings.resolve(emptyMap(), mapOf(VideoKey.Crop to "12"))
        assertEquals(12, GameCrop.of("CZLE", gameWide))
        val allThin = VideoSettings.resolve(mapOf(VideoKey.Crop to "4"), null)
        assertEquals(4, GameCrop.of("NZLP", allThin))
    }

    @Test fun theRowShowsTheGamesDefault() {
        assertEquals("Normal (this game's default)", GameCrop.label(com.joeysretro.joey64.TestWords, "CZLE", unset))
        assertEquals("Off", GameCrop.label(com.joeysretro.joey64.TestWords, "NKTE", unset))
        assertEquals("Thin (this game's default)", GameCrop.label(com.joeysretro.joey64.TestWords, "NSME", unset))
        assertEquals("Off", GameCrop.label(com.joeysretro.joey64.TestWords, "CZLE", VideoSettings.resolve(mapOf(VideoKey.Crop to "0"), null)))
        assertEquals("Wide", GameCrop.label(com.joeysretro.joey64.TestWords, "NZLP", VideoSettings.resolve(emptyMap(), mapOf(VideoKey.Crop to "12"))))
    }
    @Test fun waveRaceAndChameleonTwist2CropEachEdge() {
        // The host cuts round(size * tenths / 2400) of the frame (display_opts.h cutOf): each must be the black measured.
        fun px(code: String, w: Int, h: Int) = GameCrop.edges(code, unset)!!.mapIndexed { i, e ->
            Math.round((if (i % 2 == 0) w else h) * e / 2400.0).toInt() }
        for (code in listOf("NWRE", "NWRJ", "NWRG")) assertEquals(code, listOf(15, 20, 18, 21), px(code, 640, 240))
        assertEquals(listOf(15, 33, 18, 37), px("NWRP", 640, 288))
        for (code in listOf("N2VE", "NV2J")) assertEquals(code, listOf(35, 18, 36, 18), px(code, 640, 240))
        assertEquals(listOf(35, 21, 36, 21), px("N2VP", 640, 288))
        // Not also a same-on-every-edge default, and the row says so.
        for (code in listOf("NWRE", "NWRP", "N2VE", "NV2J", "N2VP")) assertNull(code, GameCrop.lines(code, unset))
        assertEquals("Each edge (this game's default)", GameCrop.label(com.joeysretro.joey64.TestWords, "NWRE", unset))
    }

    @Test fun southParkEuropeCropsTopAndBottomOnlyAndUsaNothing() {
        assertEquals(listOf(0, 160, 0, 160), GameCrop.edges("NCYP", unset)!!.toList())
        assertNull(GameCrop.lines("NCYP", unset))
        assertNull(GameCrop.edges("NCYE", unset))
        assertNull(GameCrop.lines("NCYE", unset))
        assertEquals("Off", GameCrop.label(com.joeysretro.joey64.TestWords, "NCYE", unset))
    }

    @Test fun fightersDestinyEuropeCropsEachEdgeOthersKeepThin() {
        for (code in listOf("NKAP", "NKAF", "NKAD")) {
            assertEquals(code, listOf(117, 247, 133, 247), GameCrop.edges(code, unset)!!.toList())
            assertNull(code, GameCrop.lines(code, unset)) // the edges, not also NKA's Thin
            assertEquals(code, 0, GameCrop.of(code, unset)) // so the popups tick the setting's own value, as for Wave Race
        }
        for (code in listOf("NKAE", "NKAJ")) { assertEquals(code, 4, GameCrop.lines(code, unset)); assertNull(code, GameCrop.edges(code, unset)) }
    }

    @Test fun measuredBordersCutExactlyAndTheOtherCopiesKeepTheirs() {
        assertEquals(listOf(86, 210, 35, 250), GameCrop.edges("NQBP", unset)!!.toList())
        assertEquals(8, GameCrop.lines("NQBE", unset)); assertNull(GameCrop.lines("NQBP", unset))
        assertEquals(listOf(0, 188, 0, 190), GameCrop.edges("NDEP", unset)!!.toList())
        assertEquals(4, GameCrop.lines("NDEE", unset)); assertNull(GameCrop.lines("NDEP", unset))
        assertEquals(listOf(80, 229, 73, 253), GameCrop.edges("NQ9P", unset)!!.toList())
        assertEquals(listOf(80, 33, 73, 64), GameCrop.edges("NQ9E", unset)!!.toList())
    }

    @Test fun virtualChess64HasNoDefault() {
        // 2026-11-29: no real border (the title fills the frame), Thin only trimmed the title.
        for (code in listOf("NVCE", "NVCP", "NVCG")) {
            assertNull(code, GameCrop.lines(code, unset)); assertNull(code, GameCrop.edges(code, unset))
        }
    }

    @Test fun nbaLive2000EuropeCropsTopAndBottomOnlyAndUsaKeepsNormal() {
        assertEquals(listOf(0, 138, 0, 120), GameCrop.edges("NNLP", unset)!!.toList())
        assertNull(GameCrop.lines("NNLP", unset))
        assertNull(GameCrop.edges("NNLE", unset))
        assertEquals(8, GameCrop.lines("NNLE", unset))
    }

    @Test fun anyCropEdgesChoiceWinsOverTheEdges() {
        val off = VideoSettings.resolve(mapOf(VideoKey.Crop to "0"), null)
        assertNull(GameCrop.edges("NWRE", off))
        assertEquals(0, GameCrop.of("NWRE", off))
        assertNull("a game with none", GameCrop.edges("NKTE", unset))
    }

    @Test fun exactIsAShareOfThePicture() {
        assertEquals(80, GameCrop.tenthsOf("8")) // lines, the named amounts and the game defaults
        assertEquals(192, GameCrop.tenthsOf("8%")) // 1% of 240 is 2.4 lines
        assertEquals(360, GameCrop.tenthsOf("15%"))
        assertEquals(0, GameCrop.tenthsOf("junk"))
        assertEquals(3, GameCrop.percentOf("8")); assertEquals(2, GameCrop.percentOf("4")); assertEquals(7, GameCrop.percentOf("16"))
        assertEquals(19, GameCrop.of(null, VideoSettings.resolve(mapOf(VideoKey.Crop to "8%"), null)))
        assertEquals("Crop · 8%", GameCrop.label(com.joeysretro.joey64.TestWords, null, VideoSettings.resolve(mapOf(VideoKey.Crop to "8%"), null)))
    }

    @Test fun zoomWinsOverTheGameDefault() {
        val zoom = VideoSettings.resolve(emptyMap(), mapOf(VideoKey.CropHow to "zoom", VideoKey.Zoom to "118"))
        assertNull(GameCrop.lines("CZLE", zoom)); assertNull(GameCrop.edges("NWRE", zoom))
        assertEquals(118, GameCrop.zoomOf(zoom))
        assertEquals("Zoom · 118%", GameCrop.label(com.joeysretro.joey64.TestWords, "CZLE", zoom))
        assertEquals("Zoom · Off", GameCrop.label(com.joeysretro.joey64.TestWords, "CZLE", VideoSettings.resolve(mapOf(VideoKey.CropHow to "zoom"), null)))
        // How left at Crop: the game's default still applies.
        assertEquals(8, GameCrop.of("CZLE", VideoSettings.resolve(mapOf(VideoKey.CropHow to "crop"), null)))
        assertEquals(150, GameCrop.zoomOf(VideoSettings.resolve(mapOf(VideoKey.Zoom to "400"), null)))
        assertEquals(70, GameCrop.zoomOf(VideoSettings.resolve(mapOf(VideoKey.Zoom to "10"), null)))
        assertEquals(85, GameCrop.zoomOf(VideoSettings.resolve(mapOf(VideoKey.Zoom to "85"), null)))
    }
}
