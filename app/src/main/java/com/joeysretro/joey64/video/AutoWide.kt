package com.joeysretro.joey64.video

/**
 * Automatic widescreen (the core's N64_WIDE: a 4:3 perspective widened, the 2D kept in proportion). Never
 * stacked on a widescreen code: the code's picture is the code's alone, and the core stands down by itself on a widescreen projection too (core 569ab4d6). Decided once per start, like Video's Widescreen row (AT_START):
 * a change to the row, to the game's cheats or a restart gets a fresh decision at the next start.
 *
 * Video's Widescreen row is this alone since 2026-12-20: it never picks a widescreen code (those are on the Cheats page,
 * turned on by hand), and a game not on [QUALIFIED] gets nothing from it.
 *
 * On only when all hold: a game on the working list ([QUALIFIED], by ROM MD5: checked on a device, 4:3 unchanged and the 2D in
 * proportion), the Widescreen row not Off, no 16:9 mode of the game's own (but for [OVER_OWN]), none of the user's cheats is one of the
 * game's widescreen codes, not in a netplay room, parallel-RDP the renderer (GLideN64 runs the HLE RSP, which widens
 * nothing: a 4:3 picture would be stretched), and no N64_WIDE from --es env.
 */
object AutoWide {
    /** The games it works in, by ROM MD5. */
    val QUALIFIED = AutoWideGames.RELEASE + AutoWideGames.THIN_TEXT + AutoWideGames.ROUGH_TEXT + AutoWideGames.BRIEF + AutoWideGames.PARTS_43 + AutoWideGames.UNOFFICIAL

    /** Checked, and not on: these stay 4:3. */
    val UNDECIDED = AutoWideGames.STAYS_43

    const val ENV = "N64_WIDE"
    const val VALUE = "1" // 4:3 to 16:9

    /**
     * Games whose items at the picture's side move on to the wide picture's side, by ROM MD5 (the core's N64_WIDE_EDGE).
     * Per game: in others an item near the side belongs with its neighbours (about 50 of 324 save states come apart).
     * Pokemon Snap: its film counter runs off the right side, and squeezed with the rest it stops in mid-picture.
     * Not a list of games that are widened: that is [QUALIFIED] alone.
     */
    val EDGE_GAMES = mapOf(
        "fc3c9329b7cdd67cf7650abf63b9a580" to "Pokemon Snap (USA)",
        "f2a8106403d2bf9350bfeab08689d54a" to "Pokemon Snap (Europe)",
        "e9028f9ccc307806695dd81742d05d5d" to "Pokemon Snap (France)",
        "a45d7115be5a06fd1567f9f913c3bdf8" to "Pokemon Snap (Spain)",
    )
    const val EDGE_ENV = "N64_WIDE_EDGE"

    /** As [EDGE_GAMES], for bars up to two thirds of the picture wide that run past its side (N64_WIDE_EDGE=2). */
    val LONG_EDGE_GAMES = mapOf(
        "9d4891bf26881c4541171b0235015fd4" to "Tony Hawk's Pro Skater 3 (USA)",
    )

    /**
     * Games whose status bar goes from side to side and moves as one item with what is on it, by ROM MD5 (the core's
     * N64_WIDE_BAR): in others such a band is part of the background.
     */
    val BAR_GAMES = mapOf(
        "6a925ab624ee3b343231d799733ba898" to "Rush 2 - Extreme Racing USA (USA)",
        "681df5a32e857e77194106b35304d6b5" to "Rush 2 - Extreme Racing USA (Europe) (En,Fr,De,Es,It,Nl)",
        "96ca36d474e82c270a129d775c63167a" to "Ganbare Goemon - Dero Dero Douchuu Obake Tenkomori (Japan)",
        "29bc5c1a24d3979d376ad421000ac9cb" to "Goemon's Great Adventure (USA)",
        "e6b5c17b7bbbb7c432b3506c085d16c4" to "Mystical Ninja 2 Starring Goemon (Europe)",
        "91cf1982f309bd73822165087dad4371" to "Operation WinBack (Europe) (En,Fr,De,Es,It)",
        "48da6cdcab838153caa2ecc3dd592a65" to "WinBack - Covert Operations (USA)",
        "ee3d3550acc463ca57408bf14e541f68" to "WinBack (Japan)",
    )
    const val BAR_ENV = "N64_WIDE_BAR"

    /** Games whose page over the 3D has a frame drawn in low strips, by ROM MD5: the strips move with its texts (N64_WIDE_BAR=2). */
    val STRIP_GAMES = mapOf(
        "8fa253fd69b73df9a831ef2f731491f2" to "Excitebike 64 (Europe)",
        "bf15a61aff71c93bf5e05243f57bca1d" to "Excitebike 64 (Japan)",
        "7200d1c1cf489fafff767729f215e6e6" to "Excitebike 64 (USA)",
        "21954e4e404d9e87dbdb87dd309f3e94" to "Excitebike 64 (USA) (Rev 1)",
    )

    /** Games whose texts stay in the middle of their own part of a split screen, by ROM MD5 (the core's N64_WIDE_PART). */
    val PART_GAMES = mapOf(
        "d41f3ef8f65cedfa0d262d25fa968bba" to "GoldenEye 007 (Japan) (Switch Online)",
        "70c525880240c1e838b8b1be35666c3b" to "GoldenEye 007 (USA)",
        "cff69b70a8ad674a0efe5558765855c9" to "GoldenEye 007 (Europe)",
        "1880da358f875c0740d4a6731e110109" to "GoldenEye 007 (Japan)",
        "ea0e3e6aefa58738a12906298373218b" to "GoldenEye 007 (USA, Europe) (Switch Online)",
    )
    const val PART_ENV = "N64_WIDE_PART"

    /**
     * Games with a 16:9 option of their own ([OwnWidescreen]) that automatic widescreen is used for all the same, by ROM
     * MD5 (2026-12-26). GoldenEye, Perfect Dark, The World Is Not Enough, Jet Force Gemini, Mickey's Speedway USA, Top Gear Overdrive, Turok 2, Donkey Kong 64, Conker, Banjo-Tooie, South Park: Widescreen alone is enough, nothing to turn on in the game. With the
     * game's option on the core sees the game's camera is a widescreen one and stands down, so nothing is widened twice (and
     * the host gives the game's memory its own words back: Perfect Dark's in [CAMERA_GAMES]). Where automatic widescreen
     * can't run (a netplay room, GLideN64, Perfect Dark, The World Is Not Enough, Turok 2, Donkey Kong 64 and South Park in Hardcore) they are 4:3, as every game on the list.
     */
    val OVER_OWN = PART_GAMES.keys + setOf(
        "d9b5cd305d228424891ce38e71bc9213", "538d2b75945eae069b29c46193e74790", // Perfect Dark (Europe), (Japan)
        "7f4171b0c8d17815be37913f535e4e93", "e03b088b6ac9e0080440efed07c1e40f", // (USA), (USA) (Rev 1)
        "772cc6eab2620d2d3cdc17bbc26c4f68", // Jet Force Gemini (USA)
        "0bf64427cf68e49c70e9ec2c9d815209", // Mickey's Speedway USA (USA)
        "9d58996a8aa91263b5cd45c385f45fe4", "34ab1dea3111a233a8b5c5679de22e83", // The World Is Not Enough (USA), (Europe)
        "7818696426c0a429fbfccc4efe8d5570", // Top Gear Overdrive (USA)
        "fad4da8e17ce12f68cdf29180cdd4a90", "166221365db70d446c4206083d422dd1", // Turok 2 (USA), (USA) (Rev 1)
        "c3005d76af42e929e5c67421a19f8235", // Violence Killer - Turok New Generation (Japan)
        "9ec41abf2519fc386cadd0731f6e868c", "118e9ce360b97a6f8dab2c9f30660bf5", "5b677f4bf93d6578252fcad2c8ceb637", // Donkey Kong 64 (USA), (Europe), (Japan)
        "00e2920665f2329b95797a7eaabc2390", "05194d49c14e52055df72a54d40791e1", // Conker's Bad Fur Day (USA), (Europe)
        "40e98faa24ac3ebe1d25cb5e5ddf49e4", // Banjo-Tooie (USA) (the 50 Hz copies are drawn for a 16:9 letterbox)
        "1730119b0455ef89c4e495dec8e950a5", // South Park (USA)
    )
    fun overOwn(md5: String?): Boolean = md5 != null && md5.lowercase() in OVER_OWN

    /** Games that are still writing a picture's lists when it starts, by ROM MD5 (the core's N64_WIDE_LOAD). */
    val LOAD_GAMES = mapOf(
        "9cb963e8b71f18568f78ec1af120362e" to "Gauntlet Legends (USA)",
        "28c2108a375f7731e719333a09439d2f" to "Gauntlet Legends (Europe)",
        "3b2615d754a61e45b1034d555d830a78" to "Gauntlet Legends (Japan)",
        "85ba92b8c4a20ff41b73623a1e794c8b" to "Gauntlet Legends (USA) (LodgeNet)",
    )
    const val LOAD_ENV = "N64_WIDE_LOAD"

    /** Games that hang panels on a wall of 2D tiles behind the scene, by ROM MD5: they go with the wall (the core's N64_WIDE_WALL). */
    val WALL_GAMES = mapOf(
        "d61d97a7658c419a25a9bac96b0a3df8" to "Fighters Destiny (USA)",
        "ef5cb24ce3fe4e0f850901205437b574" to "Fighters Destiny (Europe)",
        "02689be7b904b76ee083489579e6df89" to "Fighters Destiny (France)",
        "1cf379aca2397222af9f3dc5d8e3c444" to "Fighters Destiny (Germany)",
        "722c3a74a90305d6079a37994cebf5b2" to "Fighting Cup (Japan)",
    )
    const val WALL_ENV = "N64_WIDE_WALL"

    /** Games whose flat panels and gauges are drawn the way their 3D is, by ROM MD5: told by the projection in use (the core's N64_WIDE_PANEL). */
    val PANEL_GAMES = mapOf(
        "db7a03b77d44db81b8a3fcdfc4b72d8c" to "Cruis'n Exotica (USA)",
    )
    const val PANEL_ENV = "N64_WIDE_PANEL"

    /** Games that keep an item waiting just beside the 4:3 picture, by ROM MD5: it stays out of sight (the core's N64_WIDE_PARK). */
    val PARK_GAMES = mapOf(
        "3b8585ed03e8ddb89d7de456317545e7" to "Body Harvest (USA)", // (an empty gauge at the left)
        "b27fa5e9ad0cb47bb3a74ffac7bc8edf" to "Body Harvest (Europe) (En,Fr,De)",
    )
    const val PARK_ENV = "N64_WIDE_PARK"

    /**
     * Games with painted boards the camera moves over, by ROM MD5: the core draws the painting on at the sides (its
     * N64_WIDE_BOARD). Unpack routine, painting, unpacked tiles, how many; where the painting ends it goes on mirrored. Mario Party 3 has two paintings.
     */
    val BOARD_GAMES = mapOf(
        "8bc2712139fbf0c56c8ea835802c52dc" to "8007f54c/800d6728/800d6740/28", // Mario Party (USA)
        "9773150709bd804b8e57e35f1d6b0eed" to "80082d3c/800de0e8/800de100/28", // Mario Party (Europe)
        "3f556cc3b3a996cd2f471fa0d992d529" to "8007ecbc/800d5bd8/800d5bf0/28", // Mario Party (Japan)
        "04840612a35ece222afdb2dfbf926409" to "80096188/800df9b8/800df9d8/32", // Mario Party 2 (USA)
        "54765a3b1dcc6eb3c29c1891958da5e2" to "80096188/800df9b8/800df9d8/32", // Mario Party 2 (USA) (Wii Virtual Console)
        "f70112b652b0ee4856af83f4e8005c31" to "80095aa8/800dd7b8/800dd7d8/32", // Mario Party 2 (Europe)
        "4a834d275abf14a6255aa11be81e339d" to "80095aa8/800dd7b8/800dd7d8/32", // Mario Party 2 (Europe) (Wii Virtual Console)
        "f23e4cd437465f3e725262253cf3ea59" to "80096268/800dd9a8/800dd9c8/32", // Mario Party 2 (Japan)
        "9e25ffe8fb0931f67b4e42c5f74ecbc0" to "80096268/800dd9a8/800dd9c8/32", // Mario Party 2 (Japan) (Wii Virtual Console)
        "76a8bbc81bc2060ec99c9645867237cc" to "800698e8/80102d28/80102d48/32/80102db8/80102dd8/24", // Mario Party 3 (USA)
        "5f157c80a9a6941a8986ac9e292b01cb" to "80069b48/80102fd8/80102ff8/32/80103068/80103088/24", // Mario Party 3 (USA) (LodgeNet)
        "f6e3475f64b966b3ff2867ca69dbf759" to "8006a408/80105b78/80105b98/32/80105c08/80105c28/24", // Mario Party 3 (USA) (Beta)
        "8e62ec6fbe3cc9ff6284191c9c88e68f" to "80069738/80102cf8/80102d18/32/80102c88/80102ca8/24", // Mario Party 3 (Europe)
        "ed99f330ce7a2638ab13351012eeb86b" to "80069648/800f76d8/800f76f8/32/800f7518/800f7538/24", // Mario Party 3 (Japan)
    )
    const val BOARD_ENV = "N64_WIDE_BOARD"

    private const val PARTY_1 = "1/3/6-10/14/16/19-21/26/28-29/35/38-39/42/44/47/52/98"
    private const val PARTY_2 = "1/5/8/10/18/25-27/30-31/33-34/37/41/44/46/49-50/54-57/60/77"
    private const val PARTY_3 = "2/6/9-21/23-25/34/36-38/40/42-43/45-46/51-53/55-56/58/63/83"

    /**
     * Games with parts that stay at 4:3, by ROM MD5 (the core's N64_WIDE_KEEP): where the game keeps the number of the part it has loaded, then those
     * parts. Mario Party's mini-games whose scene ends at the 4:3 picture's sides, those not seen in play, the scene before a board
     * where the players roll for the order (98, 77 and 83), Mario Party 2's opening puppet show (97 to 99) and Mario Party 3's results page.
     * Duke Nukem 64 with three or four players: the four small views would stand apart with the health cut off.
     * Bomberman 64 - The Second Attack!, Killer Instinct Gold and Top Gear Overdrive: titles, menus and select pages whose
     * background or fighter is made of pieces for the 4:3 picture, or drawn once and then only in part (Top Gear's car and track pages).
     */
    val KEEP_GAMES = mapOf(
        "aec1fdb0f1caad86c9f457989a4ce482" to "800a6818/1-2/29", // Bomberman 64 - The Second Attack! (USA)
        "dd0a82fcc10397afb37f12bb7f94e67a" to "8000b6b4/0/6-7", // Killer Instinct Gold (USA) (Rev 2)
        "7818696426c0a429fbfccc4efe8d5570" to "800ffd94/0-1", // Top Gear Overdrive (USA): 0 the title and between pages, 1 every page, 2 a race
        "8bc2712139fbf0c56c8ea835802c52dc" to "800f09f4/$PARTY_1", // Mario Party (USA)
        "9773150709bd804b8e57e35f1d6b0eed" to "800fd1e4/$PARTY_1", // Mario Party (Europe)
        "3f556cc3b3a996cd2f471fa0d992d529" to "800efe54/$PARTY_1", // Mario Party (Japan)
        "04840612a35ece222afdb2dfbf926409" to "800fa63c/$PARTY_2/98", // Mario Party 2 (USA)
        "54765a3b1dcc6eb3c29c1891958da5e2" to "800fa63c/$PARTY_2/98", // Mario Party 2 (USA) (Wii Virtual Console)
        "f70112b652b0ee4856af83f4e8005c31" to "800f843c/$PARTY_2/99", // Mario Party 2 (Europe)
        "4a834d275abf14a6255aa11be81e339d" to "800f843c/$PARTY_2/99", // Mario Party 2 (Europe) (Wii Virtual Console)
        "f23e4cd437465f3e725262253cf3ea59" to "800f841c/$PARTY_2/97", // Mario Party 2 (Japan)
        "9e25ffe8fb0931f67b4e42c5f74ecbc0" to "800f841c/$PARTY_2/97", // Mario Party 2 (Japan) (Wii Virtual Console)
        "76a8bbc81bc2060ec99c9645867237cc" to "800ce200/$PARTY_3/113", // Mario Party 3 (USA)
        "f6e3475f64b966b3ff2867ca69dbf759" to "800d1050/$PARTY_3/113", // Mario Party 3 (USA) (Beta)
        "8e62ec6fbe3cc9ff6284191c9c88e68f" to "800ce080/$PARTY_3/114", // Mario Party 3 (Europe)
        "ed99f330ce7a2638ab13351012eeb86b" to "800c39a0/$PARTY_3/113", // Mario Party 3 (Japan)
        "c7f1a43764a26da2e43f2a36a5f76e4c" to "802aabf4/3-4", // Duke Nukem 64 (USA): the number of players
        "8657cba95c409b74c1f5632cbc36643f" to "802aac24/3-4", // Europe
        "e2e79c7167bdb26e176d220904739c91" to "802ab174/3-4", // France
        "e8b666a429fedb2a1a1228cd450cd4fc" to "800bd268/7/18", // Stunt Racer 64 (USA): the start and the menus, whose backdrop ends at the 4:3 sides
        "5b127e6b090a0b3f68a114d4d89323d4" to "800c6d14/96", // San Francisco Rush (USA) (Rev 1): the menus, whose frame is drawn in pieces
        "f015fc28e1d62a36b4ebf4c79ca8f285" to "800c5a4c/96", // USA
        "81b1122ee15f7b50a341ae62e9c5716b" to "800c5b1c/96", // Europe
        // Paper Mario's file select (screen 14): the painted sky behind it ends just past the 4:3 picture
        "a722f8161ff489943191330bf8416496" to "800a08f0/917504", // Paper Mario (USA)
        "3b5c99f5e7dba06bf8237e58f6d4196b" to "8009f050/917504", // Paper Mario (Europe)
        "15a3b3f671c2161ee8c9ab18adf37eb0" to "800a08f0/917504", // Paper Mario - The Thousand-Year Door 64 (hack)
        "8310f2c30486d07c0cd5c40eadcae428" to "800a08f0/917504", // Paper Mario - Black Pit (hack)
        "df54f17fb84fb5b5bcf6aa9af65b0942" to "8009e700/917504", // Mario Story (Japan)
    )
    const val KEEP_ENV = "N64_WIDE_KEEP"

    /** Games with small letters of strokes one pixel wide, by ROM MD5: drawn column by column at Native, so no stroke is lost (the core's N64_WIDE_INK). */
    val INK_GAMES = WALL_GAMES + mapOf(
        "73c6d87dbe50f73f3b44e0f237a546d7" to "Wipeout 64 (USA)",
        "5783373634b11f81c86908c3d81ca988" to "Wipeout 64 (Europe)",
        "41417fce2b37eaae787c5a845a0015c4" to "Buck Bumble (USA)",
        "a2e4be02876cb0f0d1e925ff95090c96" to "Buck Bumble (Europe)",
        "aee981977d8f069003574cd10a268d47" to "Buck Bumble (Japan)",
        "b8085c2edb1c6d23e52ed8c06d92b4f8" to "Army Men - Sarge's Heroes (USA)",
        "53e2872612760133ab7b2cc2e22b847c" to "Army Men - Sarge's Heroes (Europe)",
        "31bb57c1fad0d47dc2353c1950b11886" to "Carmageddon 64 (USA)",
        "c2907eb2f9a350793317ece878a3b8e3" to "Rocket - Robot on Wheels (USA)",
        "427c5457d4a29a222811f0caa9cca7b9" to "Rocket - Robot on Wheels (Europe) (En,Fr,De)",
        "af5be0adff51a8e9c6d771282c295810" to "San Francisco Rush 2049 (USA)",
        "d3929aadf7640f8c5b4ce8321ad4393a" to "Zelda no Densetsu - Mujura no Kamen (Japan) (GameCube)",
        "25258460f98f567497b24844abe3a05b" to "Castlevania - Legacy of Darkness (USA)",
        "aada4cbd938e58a447b399a1d46f03e6" to "Cruis'n World (USA)",
        "923d65e69f51858c697e0e5759cd038b" to "Dual Heroes (USA)",
        "5b4c268422469f50b94779e655f2b798" to "John Romero's Daikatana (USA)",
        "d51506edb0a941a00eb45850703b32cb" to "Monopoly (USA)",
        "ed1378bc12115f71209a77844965ba50" to "Pokemon Stadium (USA)",
        "6dc6820cef755fc1253d06df45c9bd2a" to "Pokemon Stadium (USA) (Rev 2)",
        "31ee2de8e65e30f5934c450dbaa924f0" to "Pokemon Stadium (Europe) (Rev 1)",
        "cecab8df02c02f38c9cf1bdd57b1da00" to "Tamiya Racing 64 (USA) (Proto)",
        "a0657bc99e169153fd46aeccfde748f3" to "Tsumi to Batsu - Hoshi no Keishousha (Japan)",
        "1e9fead701fe5aaaa248d4713891775d" to "WCW Nitro (USA)",
        "431de8f6611a8131b536f0ede1f330d9" to "World Driver Championship (Europe) (En,Fr,De,Es,It)",
        "7c567a5bb1ad4cbe414fb6bbff66e336" to "World Driver Championship (USA)",
        "ec39579f066a9714ff030d07dec3c9d3" to "Automobili Lamborghini (USA)",
        "a06d2e83cf2628915e8847f609474661" to "Custom Robo (Japan)",
        "a45f7200537c0d928a88cbba2dfeb680" to "Jeopardy! (USA)",
        "fda57f65eb159278223eb9d03267c27f" to "Jikkyou Powerful Pro Yakyuu 4 (Japan)",
        "04dd2a319f4f5c22569b612cfdf9f00c" to "Fighter Destiny 2 (USA)",
        "dff0efe2b35fcde506d21b0c0bd373a5" to "Kakutou Denshou - F-Cup Maniax (Japan)",
        "84ff2eb492778fdc3b734ad18bab38c6" to "Pilotwings 64 (USA) (LodgeNet)",
        "8b346182730ceaffe5e2ccf6d223c5ef" to "Pilotwings 64 (USA)",
        "78d5f8a98a5ed21d0817856bcd2ad750" to "Castlevania - Legacy of Darkness (Europe) (En,Fr,De)",
        "3fcd4969f9a080bd2bcb913ec5d7a3bd" to "Pilotwings 64 (Europe) (En,Fr,De)",
        "e8e6ec0692009009f5dca6827b21f59a" to "Pilotwings 64 (Japan)",
        "2859090d78581e0925a3af8045e81e4b" to "Pokemon Stadium (Europe)",
        "0e85a098d0f0e8a7eb572a69612a6873" to "Pokemon Stadium (France)",
        "24be2ccb0dea0755908c02bf67e22fe5" to "Pokemon Stadium (Germany)",
        "7853f02dc66a35bc8c2bc33d03b8f0ca" to "Automobili Lamborghini (Europe)",
        "59eb5646fa079bcbd7a340d7a10196dd" to "Carmageddon 64 (Europe) (En,Fr,Es,It)",
        "ca19a4b2bae3b4950ff967ee9e0857ae" to "Tsumi to Batsu - Hoshi no Keishousha (Japan) (patched)",
    )
    const val INK_ENV = "N64_WIDE_INK"

    /** Native 16:9 only. Keep short labels together and reserve space between letters.
     * Mode 4 keeps drawing every letter by column, 5 otherwise keeps the thin-stroke rule. */
    val SPACED_GAMES = mapOf(
        "6a925ab624ee3b343231d799733ba898" to "Rush 2 - Extreme Racing USA (USA)",
        "c2907eb2f9a350793317ece878a3b8e3" to "Rocket - Robot on Wheels (USA)",
        "5cdee5503a57d14533c66b35a5848899" to "Forsaken 64 (USA)",
        "04dd2a319f4f5c22569b612cfdf9f00c" to "Fighter Destiny 2 (USA)",
    )

    /** Games with digits of 3 or 4 pixels, by ROM MD5: they keep their width at every resolution (N64_WIDE_INK=3). */
    val DIGIT_GAMES = mapOf(
        "29b79bf5812e5f9e5ecef073d59f8915" to "California Speed (Europe) (Proto)",
        "965ad2fa317f0644e49a89a3219719cb" to "California Speed (USA)",
    )

    /**
     * Games whose own 4:3 camera has a wider shape than its picture, by ROM MD5: that shape (the core's N64_WIDE_OWN). The
     * core would take it for a widescreen code's and stand down.
     */
    val OWN_GAMES = mapOf(
        "eae7e0ee5328ed9f13b9cf9990189928" to "2.1833", // Tarzan (USA)
        "9cb963e8b71f18568f78ec1af120362e" to "1.533", // Gauntlet Legends (USA)
        "85ba92b8c4a20ff41b73623a1e794c8b" to "1.533", // Gauntlet Legends (USA) (LodgeNet)
        "28c2108a375f7731e719333a09439d2f" to "1.533", // Gauntlet Legends (Europe)
        "3b2615d754a61e45b1034d555d830a78" to "1.533", // Gauntlet Legends (Japan)
    )
    const val OWN_ENV = "N64_WIDE_OWN"

    /**
     * One word of the game's memory: where, the game's own value, and [wide]'s. A float by default; [at16x9] is the word
     * for a 16:9 picture where it isn't one (an instruction, half of a double).
     */
    data class Poke(val address: Int, val own: Int, val at16x9: Int? = null) {
        /** The value for a picture of [shape]: the game's own is for 4:3, and grows with the picture's width. */
        fun wide(shape: Pair<Int, Int>): Int = when {
            at16x9 == null -> (Float.fromBits(own) * (shape.first * 3f / (shape.second * 4f))).toRawBits()
            shape.first * 9 == shape.second * 16 -> at16x9
            else -> own
        }
    }

    /**
     * Games that leave out the scenery past a 4:3 picture's sides, by ROM MD5: the words that say where the sides are. Our
     * own widescreen, not cheats. The camera itself stays the game's and is widened by the core as in every game. Only for
     * a game that misses scenery without it, each version checked on a device. The host writes them ([NativeBridge.setWideCamera])
     * only while the memory holds every one of the game's own values, and a save state gets the game's own back. Either waits while the
     * game stands between two words that belong together (wide_words.h).
     * They change the game's memory, so these games' widescreen is off in Hardcore ([PLAIN_IN_HARDCORE] stay wide there, without
     * the change), and as every game's in a netplay room.
     *
     * Banjo-Kazooie: the forward part (45.1685) of the left and the right side plane's normal (sideways 89.2178), which each
     * thing's box is tested against before it is drawn (8024CFD4 in the USA version). Found through Project64's
     * "16:9 Widescreen" enhancement, which writes 180 there; ours is 60.22, the picture's own sides with the game's margin.
     *
     * The rest were found in the games' own code (disassembled, and each branch tried on a PC core), no other source:
     * Buck Bumble: how far to each side the ground's tiles are drawn, 1.15 for each 2.4 forward (two doubles, 80085054).
     * Goemon's Great Adventure and Ganbare Goemon 2: the half angle of the view (0.8 of the field of view), which each
     * block of the level is tested against (800E0DB4, 800DE7E4). It widens top and bottom too: a little more is drawn.
     * Mystical Ninja Starring Goemon: the size of the waving cloth behind the pause screen, which ends short of the wide
     * picture's left side (a constant of the pause screen's own code, read when it opens).
     * Mario Tennis: the test of a thing's sphere against the view's sides (800346A0), which left out the net's far post:
     * the distance to the side is made 3/4 in three idle instructions. The two compares beside them stay as they are and
     * only show that the code is there.
     * A Bug's Life: each corner's X on the screen is worked out by the CPU and a polygon with all of them past 0 or 320 is
     * dropped, in about 20 places; X is made 3/4 as far from the middle where it is worked out (80063064 on).
     * Army Men - Sarge's Heroes: the view's width over its height where the side planes are made, for the level (80007060)
     * and for the things in it (8000A0A0).
     * Perfect Dark: a lamp's glare, which the CPU places in the picture and reads the depth buffer for, to see whether the lamp
     * is in sight: X is made 3/4 as far from the middle in both places. And the rooms and things past the sides
     * ([perfectDarkRooms]): the same rooms and boxes as with the game's own 16:9 (USA Rev 1).
     * Doom 64: a wall, and the box around each part of the level, is left out past 45 degrees to either side (80024170,
     * 80024604). Each corner's sideways distance is made 3/4 where it is worked out, in the place of values loaded twice;
     * no jump is added.
     * Duke Nukem 64: walls are looked for up to 35 degrees to either side, 27 with more than two players (80059DEC).
     * Star Wars - Rogue Squadron: the ground is drawn between the corners of a view 4 wide and 3 high (80041818 in the
     * LodgeNet copy), and a thing's sphere or point is tested against the view's sides with the camera's own width over
     * height (8001B9A4). That last number stays the game's where the camera itself is made.
     * Super Mario 64: a thing's sphere is tested against the view's sides (8027D518) with half the angle from top to bottom
     * plus 1 degree, times 32768 / 180: too narrow even at 4:3. With 112 in place of 180 it is 37.8 degrees for the usual 45,
     * where the wide picture ends at 36.4.
     * Spider-Man: a thing's sphere is tested against five sides (800CDD0C) made from the four far corners of the view (800CBF14).
     * Both sideways values are made 1.336 times as large there, in the place of a distance loaded again for each corner.
     * The World Is Not Enough: rooms are looked for from opening to opening inside a window that begins as the view's own sides,
     * 160 pixels to the left and right of its middle (800381C0). It begins with 214 instead.
     * WCW-nWo Revenge, WrestleMania 2000 and No Mercy: a piece of the ring (a post, a buckle) is left out once its middle is more
     * than 1.5 to the side for each 1 forward (80002110 in Revenge, 80002510 in No Mercy), so a rope ended in the air beside it. It is 2 instead.
     * Donkey Kong 64: rooms are looked for from opening to opening inside the camera's window, 10 to 309 of 320 pixels, and an opening's
     * corners are held to it (80653AF8 and on). Those loads give -40 and 360 instead.
     * Turok - Dinosaur Hunter: the same cone in its older code (80038930): half of the angle times the shape, taken twice, is 0.656 of
     * it instead: 41.6 degrees for the usual 31.7, where the wide picture ends at 38.
     * South Park: scenery and the sky's strip of clouds end at the sides of a cone made from the camera's angle and shape (8005C114).
     * The shape is made 4/3 as wide just before, in three idle instructions; the camera's own is worked out earlier and stays.
     */
    val CAMERA_GAMES = mapOf(
        "b29599651a13f681c9923d69354bf4a3" to banjo(0x277A0C), // USA
        "b11f476d4bc8e039355241e871dc08cf" to banjo(0x27683C), // USA Rev 1
        "06a43bacf5c0687f596df9b018ca6d7f" to banjo(0x27773C), // Europe
        "3d3855a86fd5a1b4d30beb0f5a4a85af" to banjo(0x27683C), // Japan
        "7a688e9898b6ee98dcf3904cf1094d04" to banjo(0x277A0C), // The Gruntch (hack)
        "41417fce2b37eaae787c5a845a0015c4" to buck(0x048258), // Buck Bumble (USA)
        "a2e4be02876cb0f0d1e925ff95090c96" to buck(0x04A6B8), // Europe
        "aee981977d8f069003574cd10a268d47" to buck(0x048268), // Japan
        "96ca36d474e82c270a129d775c63167a" to goemon(0x109304), // Ganbare Goemon 2 (Japan)
        "29bc5c1a24d3979d376ad421000ac9cb" to goemon(0x10D4B4), // Goemon's Great Adventure (USA)
        "e6b5c17b7bbbb7c432b3506c085d16c4" to goemon(0x111964), // Mystical Ninja 2 Starring Goemon (Europe)
        "643cce1ab06f97e9590241d27e5c2363" to goemonPause(0x217948), // Mystical Ninja Starring Goemon (USA)
        "698930c7ccd844673d77ffeccb3dd66e" to goemonPause(0x218658), // Europe
        "9b929e0bf8d63e62820f2fa6257cc5cf" to goemonPause(0x21C690), // Ganbare Goemon - Neo Momoyama Bakufu no Odori (Japan)
        "759358fad1ed5ae31dcb2001a07f2fe5" to marioTennis(0x03471C), // Mario Tennis (USA)
        "fff9b3e22abb9b60215dafb13ad5a4de" to marioTennis(0x0347D0), // Europe
        "d40fb0e87996af902eff9c194027fc3b" to marioTennis(0x0347D0), // Europe (Wii Virtual Console)
        "8eb1c2443d0b2e6eda52a4eea66d6c35" to marioTennis(0x02D31C), // Mario Tennis 64 (Japan)
        "7fd6bffb80f920e01ef869829d485ea3" to bugsLife(0), // A Bug's Life (USA)
        "ed3e962653a1cd56aab175deee6ee52a" to bugsLife(0xA40), // Europe
        "d2860d4fbd0ec4b2711a6ef8d78f9866" to bugsLife(0xCA0), // France
        "cbef54768670f4b5602ccbc90150007a" to bugsLife(0xCA0), // Germany
        "e3609fd12369c464e832c6d2a4d20790" to bugsLife(0xCA0), // Italy
        "b8085c2edb1c6d23e52ed8c06d92b4f8" to armyMen(0, 0x1430, 0x1E14), // Army Men - Sarge's Heroes (USA)
        "53e2872612760133ab7b2cc2e22b847c" to armyMen(0x2D0, 0x5E60, 0x6844), // Europe
        "7f4171b0c8d17815be37913f535e4e93" to perfectDark(0x35C9AC) + perfectDarkRooms(0x2D4D68, 0x37C9D4) + perfectDarkGlow(0x2D2200), // Perfect Dark (USA)
        "b67748b64a2cc7efd2f3ad4504561e0e" to doom64(0, 0x68A0), // Doom 64 (USA)
        "1b1378bb9ee819f740550f566745af73" to doom64(0xB0, 0x6960), // USA Rev 1
        "190ccca6526dc4a1f611e3b40f5131c0" to doom64(0xE0, 0x6B00), // Europe
        "c7f1a43764a26da2e43f2a36a5f76e4c" to duke64(), // Duke Nukem 64 (USA)
        "8657cba95c409b74c1f5632cbc36643f" to duke64(), // Europe
        "e2e79c7167bdb26e176d220904739c91" to duke64(-0x100), // France
        "47cac4e2a6309458342f21a9018ffbf0" to rogueSquadron(0x03A51C, 0x01DE98, 0xC422A840.toInt()), // Star Wars - Rogue Squadron (USA)
        "2e458d7cc355d7918493b0e0362c9a20" to rogueSquadron1(0x03161C, 0), // USA Rev 1
        "9adbbb596860db244490eb77e53a8df6" to rogueSquadron(0x03836C, 0x01BC08, 0xC4229288.toInt()), // USA LodgeNet
        "7f919d2e35cbe561e139ae8fe93aca86" to rogueSquadron(0x03A53C, 0x01DEB8, 0xC422A818.toInt()), // Europe
        "a9dd498e6a28f55311ce4ef057e164b8" to rogueSquadron1(0x033F3C, -0x7E0), // Europe Rev 1
        "8603b180e70b2a72ef77d46c2bec2234" to rogueSquadron1(0x033F4C, -0x7D0), // Shutsugeki! Rogue Chuutai (Japan)
        "e03b088b6ac9e0080440efed07c1e40f" to perfectDark(0x35CBDC) + perfectDarkRooms(0x2D4D68, 0x37CC18) + perfectDarkGlow(0x2D2200), // USA Rev 1
        "20b854b239203baf6c961b850a4a51a2" to mario64(0x27D564), // Super Mario 64 (USA)
        "5c653198036c372df77289da22f790b8" to mario64(0x271214), // USA LodgeNet
        "45676429ef6b90e65b517129b700308e" to mario64(0x26D460), // Europe
        "85d61f5525af708c9f1e84dce6dc10e9" to mario64(0x27CFB4), // Japan
        "2d727c3278aa232d94f2fb45aec4d303" to mario64(0x27599C), // Japan Rev 3 (Shindou Edition)
        "9feee5da895fb2e115bb15d1c4a9f906" to mario64(0x27D564), // Super Mario Land 64 (hack)
        "70059d4d7ba7ac0f0741b44aec8b44dc" to mario64(0x27D564), // SM64 Last Impact (hack)
        "7f1991b8861e7e532ec21ecf2af82191" to spiderMan(), // Spider-Man (USA)
        "ae5107efdd3c210e1edd4acd9b3cac31" to turok(0x038930), // Turok - Dinosaur Hunter (USA)
        "039875b92c0e4fef9797ec1744877b17" to turok(0x038A30), // USA Rev 2
        "13faa58604597e4edc608070f8e0ae24" to turok(0x0389E0), // Europe
        "548fc0e6035b65bc2108255039859934" to turok(0x038A30), // Europe Rev 2
        "fad4da8e17ce12f68cdf29180cdd4a90" to turok2(0x0A99C0), // Turok 2 - Seeds of Evil (USA)
        "166221365db70d446c4206083d422dd1" to turok2(0x0ABC70), // USA Rev 1
        "c3005d76af42e929e5c67421a19f8235" to turok2(0x0ACBB8), // Violence Killer - Turok New Generation (Japan)
        "9ec41abf2519fc386cadd0731f6e868c" to donkeyKong(0x653AF8, 0x658680, 0x62A954, 0x65C154), // Donkey Kong 64 (USA)
        "118e9ce360b97a6f8dab2c9f30660bf5" to donkeyKong(0x64CF18, 0x651AA0, 0x623C74, 0x655574), // Europe
        "5b677f4bf93d6578252fcad2c8ceb637" to donkeyKong(0x651918, 0x6565E4, 0x628454, 0x65A0C4, 0x294, 0x84580274.toInt(), 0x24180168), // Japan
        "1730119b0455ef89c4e495dec8e950a5" to southPark(), // South Park (USA)
        "9d58996a8aa91263b5cd45c385f45fe4" to notEnough(0x0381C0), // The World Is Not Enough (USA)
        "34ab1dea3111a233a8b5c5679de22e83" to notEnough(0x0385A0), // Europe
        "c1384f3637d7a381b29341fed3ef3ceb" to ring(0x03B0A8), // WCW-nWo Revenge (USA)
        "d9030ca30e4d1af805acce1bfed988cc" to ring(0x04A808), // WWF WrestleMania 2000 (USA)
        "04c492be7f89fc6f425238bd67629544" to ring(0x0558C8), // WWF No Mercy (USA)
        "66b8ec24557a50514a814f15429bd559" to ring(0x055828), // USA Rev 1
        "400a14f132d993f5544f8b008ec136fa" to ring(0x055728), // Europe Rev 1
        "d9b5cd305d228424891ce38e71bc9213" to perfectDark(0x35D74C) + perfectDarkRooms(0x2D5288, 0x37DB98) + perfectDarkGlow(0x2D2720), // Europe
        "538d2b75945eae069b29c46193e74790" to perfectDark(0x35CFDC) + perfectDarkRooms(0x2D5DE8, 0x37D028) + perfectDarkGlow(0x2D3280), // Japan
    )

    /**
     * Of [CAMERA_GAMES], those that stay wide in Hardcore with the game's memory left alone: without the change only small things
     * past the 4:3 picture's sides are missing, no scenery.
     */
    val PLAIN_IN_HARDCORE = setOf(
        "20b854b239203baf6c961b850a4a51a2", "5c653198036c372df77289da22f790b8", "45676429ef6b90e65b517129b700308e",
        "85d61f5525af708c9f1e84dce6dc10e9", "2d727c3278aa232d94f2fb45aec4d303", // Super Mario 64
        "7f1991b8861e7e532ec21ecf2af82191", // Spider-Man
        "9feee5da895fb2e115bb15d1c4a9f906", "70059d4d7ba7ac0f0741b44aec8b44dc", // Super Mario Land 64, SM64 Last Impact
        "c1384f3637d7a381b29341fed3ef3ceb", "d9030ca30e4d1af805acce1bfed988cc", // WCW-nWo Revenge, WWF WrestleMania 2000
        "04c492be7f89fc6f425238bd67629544", "66b8ec24557a50514a814f15429bd559", "400a14f132d993f5544f8b008ec136fa", // WWF No Mercy
    )

    /** The side planes that rooms are tested against stand at the camera's angle times its 4:3 shape times half a degree (0.0087266 radians): a third more. */
    private fun turok2(at: Int) = listOf(Poke(at, 0x3C0EFA36, 0x3C3EA2F3))

    /** lui at,0x3fe0 (0.5, a double's first half) to lui at,0x3fe5 (0.65625), for the sine and for the cosine. */
    private fun turok(at: Int) = listOf(Poke(at, 0x3C013FE0, 0x3C013FE5), Poke(at + 0x30, 0x3C013FE0, 0x3C013FE5))

    /** lui at,0x4334 (180) to lui at,0x42e0 (112). */
    private fun mario64(at: Int) = listOf(Poke(at, 0x3C014334, 0x3C0142E0))

    /** The first half of a double, 1.5 to 2, while its second half is 0. */
    private fun ring(at: Int) = listOf(Poke(at, 0x3FF80000, 0x40000000), Poke(at + 4, 0, 0))

    /** lw v0,0x50(s2) and lw v1,0x54(s2) to lui v0,0xc356 (-214) and lui v1,0x4356 (214). */
    private fun notEnough(at: Int) = listOf(Poke(at, 0x8E420050.toInt(), 0x3C02C356), Poke(at + 4, 0x8E430054.toInt(), 0x3C034356))

    /**
     * The window's left and right side, lh from the camera's 0x270 and 0x274, to addiu with -40 and 360: for the room the camera is in ([room]),
     * for what is looked for from there ([from] further on, the right side in another register in Japan's) and for an opening's corners ([corner]).
     */
    private fun donkeyKong(room: Int, corner: Int, view: Int, light: Int, from: Int = 0x264, right: Int = 0x844B0274.toInt(), wide: Int = 0x240B0168) = listOf(
        Poke(room, 0x854D0270.toInt(), 0x240DFFD8), // t5
        Poke(room + 0x48, 0x85D80274.toInt(), 0x24180168), // t8
        Poke(room + from, right, wide),
        Poke(room + from + 8, 0x84460270.toInt(), 0x2406FFD8), // a2
        Poke(corner, 0x872A0274.toInt(), 0x240A0168), // t2
        Poke(corner + 0x58, 0x858B0270.toInt(), 0x240BFFD8), // t3
        Poke(corner + 0xF8, 0x84870270.toInt(), 0x2407FFD8), // a3
        Poke(corner + 0x144, 0x84820274.toInt(), 0x24020168), // v0
        Poke(corner + 0x154, 0x84820274.toInt(), 0x24020168),
        // the view rooms and their parts are looked for in, 1.336 times as wide (half the angle was taken in doubles)
        Poke(view, 0x3C013FE0, 0x3C013F00), // lui at,0x3f00 (0.5)
        Poke(view + 4, 0x44813800, 0x44813000), // mtc1 at,f6
        Poke(view + 8, 0x44803000, 0x3C013FAB), // lui at,0x3fab (1.336)
        Poke(view + 12, 0x46006121, 0x44814000), // mtc1 at,f8
        Poke(view + 20, 0x46262202, 0x46066002), // mul.s f0,f12,f6
        Poke(view + 52, 0x46204020, 0x46087382), // mul.s f14,f14,f8
        Poke(light, 0x3C013F80, 0x3C013F40), // a light's cone is made by the same code: 0.75 of its own width there
        Poke(view - 0x8C, 0x11000007, 0x10000007), // Screen size Widescreen, on in a save: its cameras stay as Normal has them
    )

    private fun southPark() = listOf(
        Poke(0x05C0C0, 0, 0x3C01800B), // lui at,0x800b
        Poke(0x05C0E4, 0, 0xC43794EC.toInt()), // lwc1 f23,-0x6b14(at): the game's own 4/3 (800A94EC); f23 is loaded anew before its next use
        Poke(0x05C108, 0, 0x4617B582), // mul.s f22,f22,f23
        Poke(0x05C114, 0x4616C542, 0x4616C542), // mul.s f21,f24,f22, the angle times the shape: stays, and shows that the code is there
    )

    private fun spiderMan() = listOf(
        Poke(0x0CBF4C, 0xE6640218.toInt(), 0x3C013FAB), // lui at,0x3fab (1.336)
        Poke(0x0CBF50, 0xE44A0004.toInt(), 0x44810000), // mtc1 at,f0
        Poke(0x0CBF54, 0xE4420008.toInt(), 0x46002102), // mul.s f4,f4,f0: the right side
        Poke(0x0CBF58, 0xC6600174.toInt(), 0x46003182), // mul.s f6,f6,f0: the left side
        Poke(0x0CBF5C, 0x26620224, 0xE6640218.toInt()), // the first two corners' stores, by the camera's own address
        Poke(0x0CBF60, 0xE6640224.toInt(), 0xE66A021C.toInt()),
        Poke(0x0CBF64, 0xE4480004.toInt(), 0xE6620220.toInt()),
        Poke(0x0CBF68, 0x46000007, 0xE6640224.toInt()),
        Poke(0x0CBF6C, 0xE4400008.toInt(), 0xE6680228.toInt()),
        Poke(0x0CBF70, 0xC6600174.toInt(), 0xE662022C.toInt()),
        Poke(0x0CBF80, 0x46000007, 0x46001006), // mov.s f0,f2: the distance, negative already
    )

    private fun banjo(left: Int) = listOf(Poke(left, 0x4234AC8F), Poke(left + 4, 0x4234AC8F))

    /** 1.15 to 1.5333: the upper halves of two doubles. */
    private fun buck(left: Int) = listOf(Poke(left, 0x3FF26666, 0x3FF88888), Poke(left + 0x48, 0x3FF26666, 0x3FF88888))

    private fun goemon(at: Int) = listOf(Poke(at, 0x3F4CCCCD))

    /** 0.2 to 0.234: the cloth's left side stays past the wide picture's at the deepest point of its wave. */
    private fun goemonPause(at: Int) = listOf(Poke(at, 0x3E4CCCCD, 0x3E700000))

    private fun marioTennis(at: Int) = listOf(
        Poke(at - 4, 0x44800000, 0x44800000), // mtc1 zero,f0
        Poke(at, 0, 0x3C013F40), // lui at,0x3f40 (0.75)
        Poke(at + 4, 0x4602003C, 0x4602003C), // c.lt.s f0,f2
        Poke(at + 8, 0, 0x44810000), // mtc1 at,f0
        Poke(at + 12, 0, 0x46001082), // mul.s f2,f2,f0
    )

    /** [by]: how far this version's code lies past the USA one's. The first seven have two idle instructions after the multiply. */
    private fun bugsLife(by: Int) = listOf(0x063064, 0x0631A0, 0x0632DC, 0x0634B0, 0x0635D0, 0x0636F0, 0x063810).flatMap {
        listOf(Poke(it + by, 0, 0x0016C883), Poke(it + 4 + by, 0, 0x02D9B023)) // sra t9,s6,2; subu s6,s6,t9
    } + listOf(
        Poke(0x063AFC + by, 0x0016B140, 0x0016B0C0), // sll s6,s6,3
        Poke(0x063B08 + by, 0x00162880, 0x00162900), // sll a1,s6,4
        Poke(0x063B10 + by, 0x02C5B020, 0x00B6B023), // subu s6,a1,s6
    )

    /** [by] as above; [low], [aspect]: the low halves of the camera's address and of its aspect's, in this version. */
    private fun armyMen(by: Int, low: Int, aspect: Int) = listOf(
        Poke(0x007060 + by, 0x46002287, 0x3C013FAB), // lui at,0x3fab (1.336)
        Poke(0x007064 + by, 0x46145282, 0x44815000), // mtc1 at,f10
        Poke(0x007068 + by, 0x3C028010, 0x460A2102), // mul.s f4,f4,f10
        Poke(0x00706C + by, 0x24420000 or low, 0x46002287), // neg.s f10,f4
        Poke(0x007074 + by, 0x3C030004, 0x46145282), // mul.s f10,f10,f20
        Poke(0x007078 + by, 0x00431021, 0x3C028014), // lui v0,0x8014
        Poke(0x00707C + by, 0xC44609E4.toInt(), 0xC4460000.toInt() or aspect), // lwc1 f6,aspect(v0)
        Poke(0x00A0C4 + by, 0xC66200C0.toInt(), 0x08002828 + by / 4), // j 8000A0A0: a branch for angles over 2^31, never taken
        Poke(0x00A0A0 + by, 0x46041001, 0xC66200C0.toInt()), // lwc1 f2,0xc0(s3)
        Poke(0x00A0A4 + by, 0x3C028000, 0x3C013FAB), // lui at,0x3fab
        Poke(0x00A0A8 + by, 0x4600040D, 0x44812000), // mtc1 at,f4
        Poke(0x00A0AC + by, 0x44048000, 0x08002833 + by / 4), // j 8000A0CC
        Poke(0x00A0B0 + by, 0x00822025, 0x46041082), // mul.s f2,f2,f4
    )

    /** [at]: the first place, where a lamp near the picture's side fades; the second, the depth test, is 0x56C on. */
    private fun perfectDark(at: Int) = listOf(
        Poke(at + 0x14, 0, 0x3C013F40), // lui at,0x3f40 (0.75)
        Poke(at + 0x1C, 0x461A5180, 0x44818000), // mtc1 at,f16
        Poke(at + 0x20, 0xC7AA01B8.toInt(), 0x46105282), // mul.s f10,f10,f16
        Poke(at + 0x24, 0x46043202, 0x46045282), // mul.s f10,f10,f4
        Poke(at + 0x28, 0x44813000, 0x46045200), // add.s f8,f10,f4
        Poke(at + 0x2C, 0, 0xC7AA01B8.toInt()), // lwc1 f10,0x1b8(sp)
        Poke(at + 0x58C, 0x3C017F1B, 0x3C083F40), // lui t0,0x3f40: at has this already, and stays an address
        Poke(at + 0x5A0, 0, 0x44888000), // mtc1 t0,f16
        Poke(at + 0x5A8, 0x3C017F1B, 0x46100402), // mul.s f16,f0,f16
        Poke(at + 0x5CC, 0x461A5100, 0x46105102), // mul.s f4,f10,f16
        Poke(at + 0x5D0, 0x46002182, 0x46002180), // add.s f6,f4,f0
    )

    /** Rooms, doors and things past the 4:3 picture's sides, which the game leaves out: a point of a doorway is put on the picture as the wide view
     *  shows it, and the sides of the view and of a doorway's box lie a third further out. A room is then cut to a box in the wide picture's own
     *  coordinates, and its scissor carries the core's mark for that. [view], [scissor]: the code's places. */
    private fun perfectDarkRooms(view: Int, scissor: Int) = listOf(
        Poke(view + 0x18, 0x45020005, 0x44813000), // mtc1 at,f6: 1
        Poke(view + 0x1C, 0x44813000, 0x3C083F40), // lui t0,0x3f40: 0.75
        Poke(view + 0x24, 0x10000004, 0x45010002), // bc1t +2: a point at the eye takes the game's big number
        Poke(view + 0x2C, 0x44813000, 0x46003083), // div.s f2,f6,f0: any other 1 / its depth
        Poke(view + 0x30, 0, 0x44880000), // mtc1 t0,f0
        Poke(view + 0x34, 0x46003083, 0x46001002), // mul.s f0,f2,f0
        Poke(view + 0x68, 0x46029202, 0x46009202), // mul.s f8,f18,f0: x takes three quarters, y all of it
        Poke(view + 0xBFC, 0, 0x3C08BFAB), // lui t0,0xbfab: -1.336
        Poke(view + 0xC1C, 0, 0x44887000), // mtc1 t0,f14
        Poke(view + 0xC68, 0x46005187, 0x460E5182), // mul.s f6,f10,f14: the sides of the view
        Poke(view + 0x1038, 0, 0x3C083FAB), // lui t0,0x3fab: 1.336
        Poke(view + 0x103C, 0x45020004, 0x45000003), // bc1f +3
        Poke(view + 0x1040, 0x85CF0004.toInt(), 0x44886000), // mtc1 t0,f12
        Poke(view + 0x107C, 0, 0x460C1082), // mul.s f2,f2,f12: a box's left side
        Poke(view + 0x115C, 0, 0x3C083FAB), // lui t0,0x3fab
        Poke(view + 0x1164, 0, 0x44886000), // mtc1 t0,f12
        Poke(view + 0x11A0, 0, 0x460C1082), // mul.s f2,f2,f12: its right side
        Poke(scissor + 0xDC, 0, 0x3C098000), // lui t1,0x8000
        Poke(scissor + 0xFC, 0x31ED0FFF, 0x01E96825), // or t5,t7,t1: the mark
    )

    /** A glow (a lamp's, one rectangle) goes on past the 4:3 picture's sides: to 256 pixels left of it, and to 767. The core draws it to the wide one's. */
    private fun perfectDarkGlow(glow: Int) = listOf(
        Poke(glow + 0x1C, 0, 0x25810400), // addiu at,t4,0x400
        Poke(glow + 0x38, 0x05820121, 0x04220121), // bltzl at: only a glow that ends 256 pixels left of the picture is left out
        Poke(glow + 0x74, 0x0541002B, 0x2941FC00), // slti at,t2,-0x400: cut there, not at 0
        Poke(glow + 0x78, 0x8FBF0060.toInt(), 0x1020002A), // beqz at
        Poke(glow + 0x7C, 0x8FB80064.toInt(), 0x8FBF0060.toInt()), // lw ra,0x60(sp)
        Poke(glow + 0x80, 0x000A7023, 0x8FB80064.toInt()), // lw t8,0x64(sp)
        Poke(glow + 0x84, 0x000A7823, 0x254F0400), // addiu t7,t2,0x400
        Poke(glow + 0x8C, 0, 0x01E07021), // move t6,t7
        Poke(glow + 0xAC, 0x012E4821, 0x012E4823), // subu t1,t1,t6
        Poke(glow + 0xD8, 0x00005025, 0x240AFC00), // addiu t2,zero,-0x400
        Poke(glow + 0xF8, 0x010F4021, 0x010F4023), // subu t0,t0,t7
        Poke(glow + 0x120, 0x00005025, 0x240AFC00), // addiu t2,zero,-0x400
        Poke(glow + 0x1FC, 0x00021880, 0x24030BFF), // addiu v1,zero,0xbff: the right side at 767 pixels
    )

    /** [by]: how far this version's code lies past the USA one's. */
    private fun duke64(by: Int = 0) = listOf(
        Poke(0x059E48 + by, 0x3C01420C, 0x3C014238), // lui at,0x4238: 46 degrees
        Poke(0x059E98 + by, 0x3C0141D8, 0x3C014214), // lui at,0x4214: 37
    )

    /** [by]: how far this version's code lies past the first USA one's; [low]: the low half of a variable's address. */
    private fun doom64(by: Int, low: Int) = listOf(
        Poke(0x024284 + by, 0x02026823, 0x02024023), // subu t0,s0,v0: a box's first corner
        Poke(0x024288 + by, 0x8FA40068.toInt(), 0x00080883), // sra at,t0,2
        Poke(0x024294 + by, 0xAFAD0054.toInt(), 0x01014023), // subu t0,t0,at
        Poke(0x0242DC + by, 0x8FA4006C.toInt(), 0xAFA80054.toInt()), // sw t0,0x54(sp)
        Poke(0x02430C + by, 0x8FA40068.toInt(), 0x00070883), // sra at,a3,2: its second
        Poke(0x024318 + by, 0xAFA7004C.toInt(), 0x00E13823), // subu a3,a3,at
        Poke(0x024338 + by, 0x8FA7004C.toInt(), 0xAFA7004C.toInt()), // sw a3,0x4c(sp)
        Poke(0x024680 + by, 0xAFA20018.toInt(), 0x00403021), // move a2,v0: a wall's first corner
        Poke(0x024684 + by, 0x8FA60018.toInt(), 0x8FA30020.toInt()), // lw v1,0x20(sp)
        Poke(0x024688 + by, 0x8FA30020.toInt(), 0x00C23823), // subu a3,a2,v0
        Poke(0x02468C + by, 0x00C23823, 0x00070883), // sra at,a3,2
        Poke(0x024690 + by, 0xAFA70044.toInt(), 0x00E13823), // subu a3,a3,at
        Poke(0x024694 + by, 0xAC670008.toInt(), 0xAFA70044.toInt()), // sw a3,0x44(sp)
        Poke(0x024698 + by, 0x3C04800A, 0xAC670008.toInt()), // sw a3,8(v1)
        Poke(0x02469C + by, 0x8C840000.toInt() or low, 0x3C04800A), // lui a0,0x800a
        Poke(0x0246A0 + by, 0x8FA5004C.toInt(), 0x8C840000.toInt() or low), // lw a0,low(a0)
        Poke(0x0246A8 + by, 0, 0x8FA5004C.toInt()), // lw a1,0x4c(sp)
        Poke(0x02475C + by, 0xAFA20018.toInt(), 0x00403021), // move a2,v0: its second
        Poke(0x024760 + by, 0x8FA60018.toInt(), 0x8FAF001C.toInt()), // lw t7,0x1c(sp)
        Poke(0x024764 + by, 0x8FAF001C.toInt(), 0x00C23823), // subu a3,a2,v0
        Poke(0x024768 + by, 0x00C23823, 0x00070883), // sra at,a3,2
        Poke(0x02476C + by, 0xAFA70040.toInt(), 0x00E13823), // subu a3,a3,at
        Poke(0x024770 + by, 0xADE70008.toInt(), 0xAFA70040.toInt()), // sw a3,0x40(sp)
        Poke(0x024774 + by, 0x3C04800A, 0xADE70008.toInt()), // sw a3,8(t7)
        Poke(0x024778 + by, 0x8C840000.toInt() or low, 0x3C04800A), // lui a0,0x800a
        Poke(0x02477C + by, 0x8FA5004C.toInt(), 0x8C840000.toInt() or low), // lw a0,low(a0)
        Poke(0x024784 + by, 0, 0x8FA5004C.toInt()), // lw a1,0x4c(sp)
    )

    /** [corner]: the ground's -4; [side]: where the first test of a thing loads the camera's shape, in two words, the second [load]. */
    private fun rogueSquadron(corner: Int, side: Int, load: Int) = listOf(
        Poke(corner, 0xC0800000.toInt()),
        Poke(side, 0x3C018012, 0x3C013FE4), // lui at,0x3fe4: 1.78
        Poke(side + 4, load, 0x44811000), // mtc1 at,f2
        Poke(side + 0x2C8, 0x3C018012, 0x3C013FE4),
        Poke(side + 0x2CC, load, 0x44811000),
    )

    /** The later versions keep the shape beside the view's size and load it in one word: 1.78 goes in the place of a constant's
     *  second lui, and of the fix-up of a height below 0, which there is none of. [by]: how far the code lies past USA Rev 1's. */
    private fun rogueSquadron1(corner: Int, by: Int) = listOf(
        Poke(corner, 0xC0800000.toInt()),
        Poke(0x017A5C + by, 0xC4820008.toInt(), 0x3C013FE4), // lui at,0x3fe4
        Poke(0x017A60 + by, 0x46020102, 0x44811000), // mtc1 at,f2
        Poke(0x017A70 + by, 0x3C018000, 0x46020102), // mul.s f4,f0,f2
        Poke(0x017CF0 + by, 0x04410004, 0x46002103), // div.s f4,f4,f0
        Poke(0x017CF4 + by, 0x46002103, 0x3C013FE4), // lui at,0x3fe4
        Poke(0x017CF8 + by, 0x3C018000, 0x44816000), // mtc1 at,f12
        Poke(0x017CFC + by, 0xD42008A8.toInt(), 0),
        Poke(0x017D00 + by, 0x46203180, 0),
        Poke(0x017D34 + by, 0x46020002, 0x460C0002), // mul.s f0,f0,f12
    )

    fun cameraOf(md5: String?): List<Poke>? = md5?.let { CAMERA_GAMES[it.lowercase()] }

    /** Widening writes the game's memory (its own values, or a board's tiles in the memory it doesn't use): off in Hardcore. */
    fun offInHardcore(md5: String?): Boolean =
        (cameraOf(md5) != null && md5?.lowercase() !in PLAIN_IN_HARDCORE) || md5?.lowercase() in BOARD_GAMES

    /** What the host writes in this play: address, the game's own value, the wide one; empty when not widened. */
    fun cameraWords(on: ExtrasOn): IntArray =
        if (!on.autoWide) IntArray(0) else on.camera.flatMap { listOf(it.address, it.own, it.wide(on.shape ?: (16 to 9))) }.toIntArray()

    const val HUD_ENV = "N64_WIDE_HUD"

    // The renderer's W2_HUD profiles are specific to these checked ROM revisions.
    private val hudProfiles = mapOf(
        "20b854b239203baf6c961b850a4a51a2" to "1", // Super Mario 64
        "3a67d9986f54eb282924fca4cd5f6dff" to "2", // Mario Kart 64
        "5bd1fe107bf8106b2ab6650abecd54d6" to "3", // Ocarina of Time
        "70c525880240c1e838b8b1be35666c3b" to "4", // GoldenEye
        "b29599651a13f681c9923d69354bf4a3" to "5", // Banjo-Kazooie
        "4f0e07f0eeac7e5d7ce3a75461888d03" to "6", // Diddy Kong Racing
        "72c7ffcea6c1430616867616f5e9d51a" to "7", // AeroGauge
        "f7c52568a31aadf26e14dc2b6416b2ed" to "8", // Super Smash Bros.
    )

    /** Every variable a start may set: unset before each start, so one game's never reaches the next. */
    val ENVS = listOf(ENV, EDGE_ENV, BAR_ENV, WALL_ENV, PANEL_ENV, PARK_ENV, BOARD_ENV, KEEP_ENV, INK_ENV, OWN_ENV, PART_ENV, LOAD_ENV, HUD_ENV)

    /** The process environment of a widened start of this game. */
    fun envFor(md5: String?, hudPosition: String = "center"): Map<String, String> = buildMap {
        put(ENV, VALUE)
        val id = md5?.lowercase() ?: return@buildMap
        if (hudPosition == "sides") hudProfiles[id]?.let { put(HUD_ENV, it) }
        if (id in EDGE_GAMES) put(EDGE_ENV, "1")
        if (id in LONG_EDGE_GAMES) put(EDGE_ENV, "2")
        if (id in BAR_GAMES) put(BAR_ENV, "1")
        if (id in STRIP_GAMES) put(BAR_ENV, "2")
        if (id in PART_GAMES) put(PART_ENV, "1")
        if (id in LOAD_GAMES) put(LOAD_ENV, "1")
        if (id in WALL_GAMES) put(WALL_ENV, "1")
        if (id in PANEL_GAMES) put(PANEL_ENV, "1")
        if (id in PARK_GAMES) put(PARK_ENV, "1")
        BOARD_GAMES[id]?.let { put(BOARD_ENV, it) }
        KEEP_GAMES[id]?.let { put(KEEP_ENV, it) }
        when (id) {
            in SPACED_GAMES -> put(INK_ENV, if (id in INK_GAMES) "4" else "5")
            in INK_GAMES -> put(INK_ENV, "1")
            in DIGIT_GAMES -> put(INK_ENV, "3")
        }
        OWN_GAMES[id]?.let { put(OWN_ENV, it) }
    }

    // The library uses the RetroAchievements 64 MiB limit. Only the complete
    // +EXTRA image is qualified, even when a different build shares its prefix.
    private const val EXTRA_LIBRARY = "b49d89a585d9fb46d88828805fcc13f2"
    private const val EXTRA_WHOLE = "823dfa3414285939a44fd715413421f6"

    fun listed(md5: String?): Boolean = md5 != null &&
        (md5.lowercase() in QUALIFIED || (md5.equals(EXTRA_LIBRARY, true) && EXTRA_WHOLE in QUALIFIED))

    internal fun checkedId(md5: String?, readWhole: () -> String?): String? =
        if (md5.equals(EXTRA_LIBRARY, true)) readWhole()?.takeIf { it.equals(EXTRA_WHOLE, true) }
        else md5

    /** The row's stored value is Off. Any other ("auto", or a code's name stored before 2026-12-20) means on. */
    fun rowOff(value: String): Boolean = value == "off" || value.isEmpty()

    /** [plain]: widened without the change to the game's memory (Hardcore, [PLAIN_IN_HARDCORE]). */
    data class Decision(val on: Boolean, val why: String, val md5: String? = null, val plain: Boolean = false) {
        /** The process environment to set for this start (empty when off: the core's default, nothing widened). */
        val env: Map<String, String> get() = if (on) envFor(md5) else emptyMap()
    }

    /** A code line as the core reads it, for comparing the user's cheats with the game's widescreen codes. */
    internal fun norm(line: String): Set<String> =
        line.split(',', ';', '\n').map { it.trim().uppercase().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }.toSet()

    /** Whether any of [userLines] (the Cheats page's codes left on) carries one of the game's widescreen codes [wideCodes]. */
    fun userHasWideCode(userLines: List<String>, wideCodes: List<String>): Boolean {
        val wide = wideCodes.map { norm(it) }.filter { it.isNotEmpty() }
        if (wide.isEmpty()) return false
        val user = userLines.flatMap { norm(it) }.toSet()
        return wide.any { user.containsAll(it) }
    }

    /** Whether a start whose MD5 was [given] (the library's, from when it last read the file) reads the ROM for it before [decide]. */
    fun readsRom(given: String?, widescreenRow: String): Boolean = listed(given) && !rowOff(widescreenRow)

    fun decide(md5: String?, widescreenRow: String, extras: ExtrasOn, userLines: List<String>,
               wideCodes: List<String>, room: Boolean, devEnvWide: Boolean, hardcore: Boolean = false,
               parallel: Boolean = true): Decision = when {
        devEnvWide -> Decision(false, "off (--es env sets N64_WIDE)")
        md5 == null || md5.lowercase() !in QUALIFIED -> Decision(false, "off (not a qualified game)")
        room -> Decision(false, "off in a netplay room")
        rowOff(widescreenRow) -> Decision(false, "off (Widescreen is off)")
        !parallel -> Decision(false, "off (GLideN64 is the renderer)")
        hardcore && offInHardcore(md5) -> Decision(false, "off in Hardcore (this game's sides are changed in its memory)")
        extras.shape != null -> Decision(false, "off (the game's own 16:9 mode)")
        userHasWideCode(userLines, wideCodes) -> Decision(false, "off (a widescreen code is on in Cheats: no stacking)")
        else -> Decision(true, "on for ${QUALIFIED[md5.lowercase()]} (${envFor(md5).entries.joinToString(",")})", md5 = md5, plain = hardcore)
    }

    /** Aspect ratio's Auto follows the widened picture: 16:9 while on. */
    fun shaped(on: ExtrasOn, d: Decision): ExtrasOn = when {
        !d.on -> on.copy(autoWide = false, casualOnly = false, log = on.log + ", automatic widescreen ${d.why}")
        else -> on.copy(shape = 16 to 9, autoWide = true, camera = if (d.plain) emptyList() else cameraOf(d.md5).orEmpty(), casualOnly = offInHardcore(d.md5), log = on.log + ", automatic widescreen ${d.why}")
    }

    /**
     * A mid-game change on the Cheats page while widened: a widescreen code turned on is kept (the user's pick; codes only
     * in Cheats) and the core stands down on its projection for the rest of the play; true when that happened.
     */
    fun cheatsStackNow(widened: Boolean, userLines: List<String>, wideCodes: List<String>): Boolean =
        widened && userHasWideCode(userLines, wideCodes)
}
