package com.joeysretro.joey64.video

import com.joeysretro.joey64.R
import com.joeysretro.joey64.launcher.text.Words

/**
 * Games that draw junk into the border a TV hid, so Crop edges gets a default for them: used only while neither
 * All games nor the game sets Crop edges, so any choice the player makes wins (Off included). By the header's game
 * code without the region letter, so every region, revision and hack of the game gets it.
 *
 * Ocarina of Time (2026-11-12): a small teal mark at the top left in dungeons, drawn by the game
 * into its own frame (both renderers, every VI filter; README Full-run fixes (f1)). Normal (8 lines) hides it, Thin
 * leaves a sliver. CZL is the USA and Japan code, NZL Europe's and LodgeNet's.
 *
 * Beetle Adventure Racing! (tester report, 2026-11-21): in a race the game
 * draws its own black frame inside its picture, 14.0-17.1 lines of 240 (bottom 14.0, left 14.7, right 16.8, top 17.1;
 * Odin 3 Portal at 1x), so Exact 14 lines, the most that cuts no race picture. Its menus and title fill more of the
 * screen: 14 lines trims the film strip's outer edges there, no text. NNS is the USA and Europe code; Japan's NB8
 * isn't measured yet.
 *
 * Donkey Kong 64 (2026-11-15, build it like OoT): the game draws its own black border inside its picture
 * (the VI area trims only 1%, so Trim the game's border can't take it off): 21-28 px of 960 at the sides and 26 of 720
 * top and bottom, about 8 lines of 240, so Normal. NDO is every region's code.
 *
 * The full-run crop sheet (2026-11-16; joey64-notes docs/crop/crop-joey.tsv): the games whose
 * border junk was seen in play or a picture scene get the size measured there, the largest of Thin 4 / Normal 8 /
 * Wide 12 lines that cuts no picture in any shot. Dual Heroes (Japan) has none that fits (2 lines at the sides, ~21 top
 * and bottom), so it has no default; three seen only on a menu (Ken Griffey Jr.'s Slugfest, RTL World League Soccer
 * 2000, Telefoot Soccer 2000) wait for a shot in play (the menu-only Japanese Smash Brothers shares NAL, every Smash
 * Bros.' code, so it gets the Australian one's Thin). Five have no game code in their
 * header (zero bytes: betas, a prototype, homebrew), so they go by their ROM's MD5 ([BY_MD5]).
 *
 * Crop pass 3 (2026-11-22; joey64-notes docs/crop/crop8-sum.tsv): 75 more games, one version
 * each, whose border kept 4+ black lines on both shots (7 s and 30 s into their attract scene) on top and bottom or both
 * sides, the largest of Thin 4 / Normal 8 / Wide 12 / Widest 16 that cuts no picture. Many are PAL bars, which the
 * other regions' versions don't have, so these go by the full code with its region letter ([GAMES4], checked first).
 * Protos, betas and demos go by their dump's MD5: some share the retail game's code (GT 64, Road Rash, Frogger 2, Tony
 * Hawk's), and Twintris (homebrew) carries Super Mario 64 USA's NSME, which has Thin since 2026-11-28.
 */
object GameCrop {
    private val GAMES = mapOf(
        "CZL" to 8, "NZL" to 8, // Ocarina of Time
        "NDO" to 8, // Donkey Kong 64
        "N4W" to 8, // 40 Winks (USA) (Aftermarket) (Unl)
        "NAB" to 8, // Air Boarder 64 (Japan)
        "NAL" to 4, // Super Smash Bros. (Australia)
        "NAY" to 8, // Aidyn Chronicles - The First Mage (Europe) (Beta) (2001-03-02)
        "NB2" to 4, // NBA Pro 99 (Europe) / NBA in the Zone 2 (Japan)
        "NB9" to 12, // NBA Jam 99 (Europe)
        "NBL" to 4, // Buck Bumble (Japan)
        "NBS" to 12, // All-Star Baseball 99 (Europe)
        "NCT" to 8, // Chameleon Twist (Japan)
        "NDE" to 4, // Destruction Derby 64 (USA)
        "NDF" to 4, // Dance Dance Revolution - Disney Dancing Museum (Japan)
        "NDN" to 12, // Duke Nukem 64 (USA)
        "NER" to 8, // AeroFighters Assault (USA)
        "NGP" to 8, // Goemon - Mononoke Sugoroku (Japan)
        "NGU" to 4, // Tsumi to Batsu - Hoshi no Keishousha (Japan)
        "NHA" to 4, // Bomberman 64 (Japan)
        "NHT" to 4, // Hydro Thunder (USA) (LodgeNet)
        "NJ5" to 4, // Jikkyou Powerful Pro Yakyuu 5 (Japan) (Rev 1)
        "NJA" to 12, // NBA Jam 2000 (Europe)
        "NKA" to 4, // Fighters Destiny (USA)
        "NL2" to 8, // Top Gear Rally 2 (Japan)
        "NME" to 4, // Mace - The Dark Age (USA)
        "NNS" to 14, // Beetle Adventure Racing! (USA, Europe)
        "NP2" to 4, // Chou Kuukan Nighter Pro Yakyuu King 2 (Japan)
        "NP6" to 4, // Jikkyou Powerful Pro Yakyuu 6 (Japan) (Rev 1)
        "NPA" to 4, // Jikkyou Powerful Pro Yakyuu 2000 (Japan) (Rev 1)
        "NPE" to 4, // Jikkyou Powerful Pro Yakyuu - Basic Ban 2001 (Japan) (Rev 1)
        "NPG" to 12, // Hey You, Pikachu! (USA)
        "NPW" to 4, // Pilotwings 64 (Japan)
        "NQ8" to 4, // NFL Quarterback Club 98 (Europe)
        "NQB" to 8, // NFL Quarterback Club 2000 (USA)
        "NR2" to 4, // Rush 2 - Extreme Racing USA (USA)
        "NSF" to 4, // San Francisco Rush - Extreme Racing (USA) (En,Fr,De) (Rev 1)
        "NSI" to 4, // Fushigi no Dungeon - Fuurai no Shiren 2 - Oni Shuurai! Shiren Jou! (Japan)
        "NSO" to 4, // NBA Showtime - NBA on NBC (USA)
        "NSU" to 8, // Rocket - Robot on Wheels (USA)
        "NTM" to 8, // Mischief Makers (USA) (Rev 1)
        "NW8" to 4, // Wayne Gretzky's 3D Hockey '98 (USA)
        "NWD" to 8, // WinBack (Japan) (Rev 1) / WinBack - Covert Operations (USA)
        "NWT" to 4, // Wetrix (Europe) (En,Fr,De,Es,It,Nl)
    )

    /** Crop pass 3: by the full header code, region letter included (PAL bars are the PAL version's only). Since
     *  2026-11-28 (5w) also the other regions of games already cropped, each measured on its own copy
     * (joey64-notes docs/crop/regions-2026-11-28.tsv); a copy measured in play keeps its GAMES size. */
    private val GAMES4 = mapOf(
        "N8WP" to 4, // World Cup 98 (Europe) (En,Fr,De,Es,It,Nl,Sv,Da)
        "N9FP" to 16, // FIFA 99 (Europe) (En,Fr,De,Es,It,Nl,Pt,Sv)
        "NABP" to 16, // Airboarder 64 (Europe)
        "NBAE" to 8, // NBA in the Zone '98 (USA)
        "NBAJ" to 8, // NBA in the Zone '98 (Japan)
        "NBFP" to 4, // Bio F.R.E.A.K.S. (Europe)
        "NBLP" to 16, // Buck Bumble (Europe) (En,Fr,De,Es,It)
        "NBMJ" to 4, // Baku Bomberman (Japan)
        "NBVJ" to 4, // Baku Bomberman 2 (Japan)
        "NBYD" to 16, // Bug's Life, A (Germany)
        "NBYI" to 16, // Bug's Life, A (Italy)
        "NBYP" to 16, // Bug's Life, A (Europe)
        "NCBP" to 8, // Charlie Blast's Territory (Europe)
        "NCFP" to 16, // Clay Fighter 63 1-3 (Europe)
        "NCRE" to 8, // Penny Racers (USA)
        "NCTP" to 16, // Chameleon Twist (Europe)
        "NCXJ" to 16, // Custom Robo (Japan)
        "NDRJ" to 8, // Doraemon - Nobita to 3tsu no Seireiseki (Japan)
        "NDUE" to 16, // Duck Dodgers Starring Daffy Duck (USA) (En,Fr,Es)
        "NDUP" to 16, // Daffy Duck Starring as Duck Dodgers (Europe) (En,Fr,De,Es,It,Nl)
        "NDYP" to 8, // Diddy Kong Racing (Europe) (En,Fr,De)
        "NEPE" to 4, // Star Wars Episode I - Racer (USA)
        "NEPJ" to 4, // Star Wars Episode I - Racer (Japan)
        "NEPP" to 4, // Star Wars Episode I - Racer (Europe) (En,Fr,De)
        "NFRP" to 8, // F1 Racing Championship (Europe) (En,Fr,De,Es,It)
        "NFWE" to 4, // F-1 World Grand Prix (USA)
        "NFWF" to 4, // F-1 World Grand Prix (France)
        "NFWJ" to 4, // F-1 World Grand Prix (Japan)
        "NFYJ" to 8, // Kakutou Denshou - F-Cup Maniax (Japan)
        "NFZG" to 8, // F-Zero X (USA) (LodgeNet)
        "NFZP" to 8, // F-Zero X (Europe)
        "NG6J" to 8, // Ganbare Goemon - Dero Dero Douchuu Obake Tenkomori (Japan)
        "NGBP" to 16, // Top Gear Hyper Bike (Europe)
        "NGME" to 8, // Goemon's Great Adventure (USA)
        "NGMP" to 8, // Mystical Ninja 2 Starring Goemon (Europe) (En,Fr,De)
        "NH9E" to 16, // NHL Breakaway 99 (USA)
        "NH9P" to 4, // NHL Breakaway 99 (Europe)
        "NHLE" to 16, // NHL Breakaway 98 (USA)
        "NHNE" to 8, // Olympic Hockey 98 (USA)
        "NHNJ" to 8, // Olympic Hockey 98 (Japan)
        "NHOE" to 8, // NHL Blades of Steel '99 (USA)
        "NHOP" to 4, // NHL Pro 99 (Europe)
        "NHYJ" to 12, // Hybrid Heaven (Japan)
        "NICE" to 16, // Indy Racing 2000 (USA)
        "NJ2J" to 16, // Wonder Project J2 - Koruro no Mori no Jozet (Japan)
        "NK4E" to 8, // Kirby 64 - The Crystal Shards (USA)
        "NK4G" to 8, // Kirby 64 - The Crystal Shards (USA) (LodgeNet)
        "NK4J" to 8, // Hoshi no Kirby 64 (Japan) (Rev 1)
        "NK4P" to 8, // Kirby 64 - The Crystal Shards (Europe)
        "NKGP" to 4, // Major League Baseball Featuring Ken Griffey Jr. (Australia)
        "NKTP" to 16, // Mario Kart 64 (Europe) (Rev 1)
        "NLLJ" to 8, // Last Legion UX (Japan)
        "NLRJ" to 16, // Lode Runner 3-D (Japan)
        "NLRP" to 4, // Lode Runner 3-D (Europe) (En,Fr,De,Es,It)
        "NM8P" to 8, // Mario Tennis (Europe)
        "NMFE" to 4, // Mario Golf (USA)
        "NMFG" to 4, // Mario Golf (USA) (LodgeNet)
        "NMFJ" to 4, // Mario Golf 64 (Japan) (Rev 1)
        "NMFP" to 4, // Mario Golf (Europe)
        "NMGD" to 4, // Racing Simulation 2 (Germany)
        "NMGP" to 4, // Monaco Grand Prix - Racing Simulation 2 (Europe) (En,Fr,Es,It)
        "NMXE" to 12, // Excitebike 64 (USA)
        "NNLE" to 8, // NBA Live 2000 (USA) (En,Fr,De,Es) (was "NNL", every region, until Europe got its own edges 2026-11-29)
        "NMXG" to 12, // Excitebike 64 (USA) (LodgeNet)
        "NOBE" to 16, // Ogre Battle 64 - Person of Lordly Caliber (USA) (Rev 1)
        "NOBJ" to 16, // Ogre Battle 64 - Person of Lordly Caliber (Japan) (Rev 1)
        "NOHE" to 4, // Transformers - Beast Wars Transmetals (USA)
        "NPLJ" to 16, // Power League 64 (Japan)
        "NPMP" to 16, // Premier Manager 64 (Europe)
        "NPWP" to 16, // Pilotwings 64 (Europe) (En,Fr,De)
        "NRGF" to 8, // Razmoket, Les - La Chasse aux Tresors (France)
        "NRSP" to 8, // Star Wars - Rogue Squadron (Europe) (En,Fr,De) (Rev 1)
        "NSAJ" to 12, // Sonic Wings Assault (Japan)
        "NSAP" to 16, // AeroFighters Assault (Europe) (En,Fr,De)
        "NSME" to 4, // Super Mario 64 (USA) (2026-11-28; Twintris carries NSME and goes by MD5)
        "NSMJ" to 4, // Super Mario 64 (Japan) (Rev 3) (Shindou Edition)
        "NT2X" to 16, // Turok 2 - Seeds of Evil (Europe) (En,Fr,Es,It)
        "NTBJ" to 4, // Transformers - Beast Wars Metals 64 (Japan)
        "NTFE" to 4, // Tony Hawk's Pro Skater (USA)
        "NTFP" to 4, // Tony Hawk's Skateboarding (Europe)
        "NTNP" to 16, // All Star Tennis '99 (Europe) (En,Fr,De,Es,It)
        "NTRJ" to 4, // Top Gear Rally (Japan)
        "NTRP" to 4, // Top Gear Rally (Europe)
        "NTXE" to 16, // Taz Express (USA) (Proto) (2000-05-15)
        "NTXP" to 4, // Taz Express (Europe) (En,Fr,De,Es,It,Nl)
        "NUTJ" to 8, // Nushi Zuri 64 (Japan) (Rev 1)
        "NWGE" to 8, // Wayne Gretzky's 3D Hockey (USA)
        "NWGJ" to 8, // Wayne Gretzky's 3D Hockey (Japan)
        "NWME" to 16, // WCW Mayhem (USA)
        "NWVE" to 16, // WCW Backstage Assault (USA)
    )

    /** The games with no game code in their header, by the ROM's MD5 (the library's, of the .z64 bytes); also a copy
     *  that shares a cropped game's code but has no border of its own: 0 = no default crop. */
    private val BY_MD5 = mapOf(
        "ada39573b25804610d8fafaff741b088" to 4, // Jikkyou Powerful Pro Yakyuu 4 (Japan) (Beta) (1996-11-30)
        "d0da4da6aeaca000e26b86ff7b0f20cd" to 4, // Lunar Assault 64 (World) (v1.0) (N64brew Game Jam 2020) (NTSC)
        "b6fd2a048d1f4f324cebc97ba09872bb" to 8, // Toon Panic (Japan) (Proto)
        "e0901d23a7e24e938fa62975856bd7f0" to 12, // Pikachuu Genki de Chuu (Japan) (Beta)
        "b60d26c2c2242bff61f76469fc272d2a" to 12, // Top Gear Hyper-Bike (USA) (Beta)
        "29b79bf5812e5f9e5ecef073d59f8915" to 4, // California Speed (Europe) (Proto)
        "6c329dc4cc2fc9a96475e8a30abfe735" to 16, // Doubutsu Banchou (Japan) (Proto)
        "097189b4c9bf6775e4685951b6e66f24" to 8, // Frogger 2 (USA) (Proto 1)
        "4690cab33d0bc10b62d62cecdcaa50a1" to 12, // GT 64 - Championship Edition (USA) (Beta) (1998-05-25)
        "436f93c0d8b1650bc308ccf344c08c93" to 16, // Road Rash 64 (Europe) (Beta) (1999-10-12)
        "e66ed1cc4ab95d0872bb2ebc49b206c4" to 4, // SpaceStation Silicon Valley (Japan) (Proto)
        "fc32007ba03ff2510020e979c7bdad4f" to 4, // Sydney 2000 (Europe) (Proto)
        "035c0700406197104d977c379e410cb7" to 4, // Tony Hawk's Pro Skater (USA) (Beta)
        "6440a67e2c27bd9adedfc60939c2bf1b" to 4, // Tony Hawk's Pro Skater 2 (USA) (v012) (Beta) (2001-06-04)
        "975d01545d0803f20d1ee61385c28eed" to 8, // Top Gear Overdrive (USA) (Beta)
        "a74738d03aca4e51690408d203e86d49" to 16, // Twintris (World) (Demo) (Presence of Mind '98) (Unl)
        "40246128052b0aa0fffc7a06a72930f2" to 4, // F1 Racing Championship (USA) (Beta)
        "6b2bafe540e0af052a78e85b992be999" to 0, // Diddy Kong Racing (Europe) (En,Fr,De) (Rev 1): no border, the original NDYP has 8 (2026-11-28)
        "d40fb0e87996af902eff9c194027fc3b" to 0, // Mario Tennis (Europe) (Wii Virtual Console): no border, its code NM8P has 8 (2026-11-28)
        "7f919d2e35cbe561e139ae8fe93aca86" to 0, // Star Wars - Rogue Squadron (Europe) (En,Fr,De): no border, its code NRSP has 8 (2026-11-28)
        "709f966c30ce6df1833e95740a5a2ab2" to 0, // NFL Quarterback Club 98 (USA): no border, its code NQ8E has 4 (2026-11-29, the rule of 2026-11-28)
        "8657cba95c409b74c1f5632cbc36643f" to 0, // Duke Nukem 64 (Europe): no border, its code NDNP has 12 (2026-11-29, the rule of 2026-11-28)
        "e2e79c7167bdb26e176d220904739c91" to 0, // Duke Nukem 64 (France): no border, its code NDNF has 12 (2026-11-29, the rule of 2026-11-28)
    )

    /**
     * Per-edge crop (2026-11-28): games whose border is thicker at the top and bottom than at
     * the sides, so the same amount on every edge either leaves border or cuts picture. Left, top, right, bottom in
     * tenths of a line of 240 of the whole picture (the sides a share of the width), by the full code first, then the
     * code without its region letter. Measured 2026-11-28 on the Odin 3 Portal at 1x with Crop 0 and Trim off, in the
     * core frame's own pixels (the host's "picture:" log line gives the frame, its cut and where it is on screen;
     * attract scene and title the same; joey64-notes docs/crop/edges-2026-11-28.tsv); each value cuts exactly the
     * black: Wave Race 64's NTSC copies (USA, Rev 1, LodgeNet, Japan, Rev 1, Shindou) 15 / 20 / 18 / 21 of 640x240,
     * Europe 15 / 33 / 18 / 37 of 640x288 (its Normal 8 cut 3 px of picture at the left); Chameleon Twist 2's USA and
     * Japan (NV2J, which the old "N2V" default never reached) 35 / 18 / 36 / 18 of 640x240, Europe 35 / 21 / 36 / 21
     * of 640x288.
     */
    private val EDGES = mapOf(
        "NWR" to intArrayOf(56, 200, 68, 210), // Wave Race 64 (USA, Japan, Shindou, LodgeNet)
        "NWRP" to intArrayOf(56, 275, 68, 309), // Wave Race 64 (Europe) (En,De): PAL, 288 lines
        "N2V" to intArrayOf(131, 180, 135, 180), // Chameleon Twist 2 (USA)
        "NV2" to intArrayOf(131, 180, 135, 180), // Chameleon Twist 2 (Japan)
        "N2VP" to intArrayOf(131, 175, 135, 175), // Chameleon Twist 2 (Europe): PAL, 288 lines
        // South Park - Chef's Luv Shack (Europe) (2026-11-29): its border is top and bottom only, so
        // 16 lines there and none at the sides (it was Wide 12 on every edge for every region); the USA copy has no
        // border (5w regions sheet, f0912: none), so it gets no default.
        "NCYP" to intArrayOf(0, 160, 0, 160),
        // NBA Live 2000 (Europe) (2026-11-29): PAL bars 13.8 lines top and 12 bottom, no side border
        // (5w regions check), so Normal 8 cut 8 columns of picture at the sides: the bars exactly, sides 0.
        "NNLP" to intArrayOf(0, 138, 0, 120),
        // From here the standing rule (2026-11-29: "Standing rule that you should cut as long as it doesn't cut real
        // picture"): each copy's measured border exactly (2026-11-29 recheck, steady shots at 30/60/90 s, Crop edges off, 1x).
        "NQBP" to intArrayOf(86, 210, 35, 250), // NFL Quarterback Club 2000 (Europe): NQB's Normal 8 cut ~4.5 columns at the right
        "NDEP" to intArrayOf(0, 188, 0, 190), // Destruction Derby 64 (Europe): PAL bars, no side border; NDE's Thin 4 cut ~4 columns at the sides
        "NQ9P" to intArrayOf(80, 229, 73, 253), // NFL Quarterback Club 99 (Europe), in play (no default before: black until core 20e62ad)
        "NQ9E" to intArrayOf(80, 33, 73, 64), // NFL Quarterback Club 99 (USA), in play
        // Fighters Destiny (Europe, France, Germany) (2026-11-29): a border of 11.7 / 24.7 / 13.3 /
        // 24.7 lines steady in fights (2026-11-29 recheck, three shots at 30/60/90 s), which NKA's Thin 4 mostly left and
        // Wide 12 would cut into at the left; USA and Japan's Fighting Cup keep Thin 4.
        "NKAP" to intArrayOf(117, 247, 133, 247),
        "NKAF" to intArrayOf(117, 247, 133, 247),
        "NKAD" to intArrayOf(117, 247, 133, 247),
    )

    private const val MD5 = "md5:"

    /** The key [lines] takes: "md5:<md5>" for a game listed by its MD5, else its header [gameCode]. */
    fun keyOf(gameCode: String?, md5: String?): String? =
        md5?.lowercase()?.takeIf { it in BY_MD5 }?.let { MD5 + it } ?: gameCode

    /** Whether [v] picks the crop itself: an amount, or Zoom (approved zoom mockup 2026-12-11), so no game default applies. */
    private fun userSet(v: VideoSettings) = VideoKey.Crop in v.values || zoomed(v)

    /** Crop edges › How is Zoom. */
    fun zoomed(v: VideoSettings) = v[VideoKey.CropHow] == "zoom"

    /** Zoom's size, percent (70-150, 100 off). */
    fun zoomOf(v: VideoSettings): Int = (v[VideoKey.Zoom].toIntOrNull() ?: 100).coerceIn(70, 150)

    /** The lines [gameCode] ("CZLE" or "CZL", or a [keyOf] key) crops by default, or null when it has none or [v] sets Crop edges. */
    fun lines(gameCode: String?, v: VideoSettings): Int? =
        if (userSet(v)) null
        else if (edgesOf(gameCode) != null) null // a copy with its own edges (Fighters Destiny Europe) has no lines default too
        else if (gameCode != null && gameCode.startsWith(MD5)) BY_MD5[gameCode.removePrefix(MD5)]?.takeIf { it > 0 }
        else gameCode?.takeIf { it.length >= 4 }?.let { GAMES4[it.take(4).uppercase()] }
            ?: gameCode?.takeIf { it.length >= 3 }?.let { GAMES[it.take(3).uppercase()] }

    /** [gameCode]'s own crop for each edge ([EDGES]: left, top, right, bottom), or null when it has none or [v] sets Crop edges. */
    fun edges(gameCode: String?, v: VideoSettings): IntArray? =
        if (userSet(v)) null else edgesOf(gameCode)

    private fun edgesOf(gameCode: String?): IntArray? =
        if (gameCode == null || gameCode.startsWith(MD5)) null
        else gameCode.takeIf { it.length >= 4 }?.let { EDGES[it.take(4).uppercase()] }
            ?: gameCode.takeIf { it.length >= 3 }?.let { EDGES[it.take(3).uppercase()] }

    /** A Crop edges value in tenths of a line of 240: lines ("8", the named amounts and the game defaults) or a share of
     *  the picture ("8%", Exact since 2026-12-11: 1% is 2.4 lines). */
    fun tenthsOf(value: String): Int {
        val pct = value.endsWith("%")
        val n = value.removeSuffix("%").toIntOrNull() ?: return 0
        return (if (pct) n * 24 else n * 10).coerceIn(0, 640)
    }

    /** A Crop edges value as a whole percent of the picture, for Exact and labels ("8" lines is 3%). */
    fun percentOf(value: String): Int = Math.round(tenthsOf(value) / 24f)

    /** What the game plays with to the host: Zoom, else its own edges ([edges]), else the amount ([value]). */
    fun send(gameCode: String?, v: VideoSettings) {
        val e = edges(gameCode, v)
        com.joeysretro.joey64.NativeBridge.setCrop(if (e != null) 0 else tenthsOf(value(gameCode, v)))
        if (e != null) com.joeysretro.joey64.NativeBridge.setCropEdges(e[0], e[1], e[2], e[3])
        com.joeysretro.joey64.NativeBridge.setZoom(if (zoomed(v)) zoomOf(v) else 100)
    }

    /** The Crop edges value in use: [v]'s, or [gameCode]'s default (lines) when [v] doesn't set it. */
    fun value(gameCode: String?, v: VideoSettings): String = lines(gameCode, v)?.toString() ?: v[VideoKey.Crop]

    /** The lines to crop (rounded for an Exact share): [v]'s Crop edges, or [gameCode]'s default when [v] doesn't set it. */
    fun of(gameCode: String?, v: VideoSettings): Int = Math.round(tenthsOf(value(gameCode, v)) / 10f)

    /** The Crop edges row's value for [gameCode] (2026-11-12): "Normal (this game's
     *  default)" while the game's default applies, Zoom's size, else the setting's own label. */
    fun label(words: Words, gameCode: String?, v: VideoSettings): String =
        if (zoomed(v)) zoomOf(v).let { if (it == 100) words.get(R.string.crop_choice_zoom_off) else words.get(R.string.crop_choice_zoom_pct, it) }
        else edges(gameCode, v)?.let { words.get(R.string.crop_choice_game_default, words.get(EDGES_LABEL)) }
            ?: lines(gameCode, v)?.let { words.get(R.string.crop_choice_game_default, VideoChoices.label(words, VideoKey.Crop, it.toString())) }
            ?: VideoChoices.label(words, VideoKey.Crop, v[VideoKey.Crop])

    /** The row's word for [EDGES] (UI words wait on approval). */
    val EDGES_LABEL = R.string.crop_choice_each_edge

    /** The game's [keyOf] key for [saveName] from the library, off the main thread; null when it isn't there. */
    fun codeFor(context: android.content.Context, saveName: String): String? = try {
        com.joeysretro.joey64.launcher.data.LibraryDb.get(context).gameWithFile(saveName, com.joeysretro.joey64.states.GameStates::saveNameOf)
            ?.let { keyOf(it.headerId, it.md5) }
    } catch (e: Exception) { com.joeysretro.joey64.JLog.e("Joey64Video", "can't look up $saveName: $e"); null }
}
