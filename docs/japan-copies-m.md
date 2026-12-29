# Japanese cartridge checks, second group

Ranks follow the Japan compare rows in companion-uncovered.tsv. None appeared in by-plays.tsv. Both revisions at the split (NMFJ) stay with P.

The PC checks use the local big-endian collection. Match the header and the SHA-256 of the entire file, select the plan with PageCopies, and check a different digest is rejected. Replays use the local PC libretro core. The figures below are sampled readings. Private proof sheets and logs stay in build/copiesM1229/build, outside Git. No device runs.

## Ranks 63–82

| Rank | Code | Checks |
| --- | --- | --- |
| 63, 64 | NKTJ 0, 1 | Decoded the HUD bank and matched all image, palette and character ranges. The first release moves them by −0x30, revision 1 by −0xa40. The other 22 MIO0 streams match after decoding and the compressed title background matches in full. Both replays went from selection to course 8 with eight distinct drivers and ranks. At VI 4800 and 5190 the clock held at 3996 with pause set. It resumed to 4293 by VI 5400. |
| 71 | NBAJ | Matched two palettes and five compressed banks including the lettering. Decoded the Japanese title at 0xb87668. Exhibition had teams 16 and 12, confirmed by all three pair reads. The pause byte at 0x140995 went 0, 1, 1, 0 at VI 4549, 4899, 5249 and 5599, with 2:21 on both paused samples. The score reached 2–0. |
| 72 | NB2J | Matched the 30 gameplay banks and decoded the Japanese title at 0xbb8a30. Roster records, both pointers and the team pair moved by 0x1050, the clock by −0x60. All ten players matched teams 3 and 26. The 2–0 game paused twice with the timer at 2907 and 2759 ticks. |
| 75 | NHNJ | Matched both rink and team banks. Read TITLE011 and TITLE012 from the Japanese directory, accounting for the extra publisher graphic. Roster pointers moved by 0x2210, digit and period sprites by 0x11770. Checked teams 0 and 11, both five-player rosters and the four-digit timer against the floating-point clock through play, pause and return to 8:56. |
| 65 | CLBJ | Matched the board scene table at 0xc5a20 and the player, board and pause references separately. Decoded all eight Japanese nameplates at 200×50, checked their order and verified the digit and lettering banks. Scene 129 showed the title. The tutorial used board 8 and scene 62, outside the page. The first regular board used scene 54 and board 0 with ten coins each on turn one of twenty. The next turn reached scene 17 outside the board. |
| 66 | NMWJ | Matched the board sequence 62, 65, 67, 69, 71, 73. The Japanese title is scene 97. Verified the three indicators and the digest of all 20 tiles at VI 1749, 2099 and 2449. The title includes Japanese writing. The last island uses a different compressed image. The tutorial in scene 76 was excluded. |
| 67 | NMVJ | Confirmed the board sequence at 0x9e200, player stride and separate turn address shift. Decoded the two title images and inspected the Japanese copy’s digits and Latin letters. The title, file creation and hub never admitted a board. |
| 68 | NMQJ | Matched on follow-up. The pure interpreter showed the house, town and castle (locations 44, 1 and 25). Playable area 4, map 0 showed HP 10/10, FP 5/5 and zero coins. Verified all 143 caption entries and the Japanese title with its matching backdrop. |
| 76 | NPDJ | Matched on follow-up. Title 90, training 38, solo 48. The solo intro had tick 6, then tick 1 with 8 loaded and 72 in reserve. Pause held frame 597. The cartridge contains the same 40 Latin tiles, 120 English mission labels and 3D model used by the existing file page. |
| 78 | NPWJ | Matched the decoded sky, number bank and logo. Inspected all three aircraft and the alphabet, which differs at one pixel in the letter strip. The glider reached speed 58 and altitude 45.1. Flight mode 131072 and active 1 cleared to zero at the results and replay screens. |

### Copies still under investigation

Each row below was checked against the full local image and replayed on the PC. No digest was added for these candidates. A title match alone cannot validate a game page.

| Rank | Code | What remains |
| --- | --- | --- |
| 69 | NM8J | Verified all 16 portraits, board, point labels and digit crops against decoded banks. The Japanese title uses the same 304 by 200 crop. Its pointer survives into the menu, so require the actual title draw too. Checked singles, pause, replay and both scores through 30-15 and 15-30. |
| 70 | NMLJ | Matched the Japanese title fragments to the title screen. Drove Indianapolis and checked six moving coordinates and rank permutations, sixth on screen, plus all three map samples. Map and place banks moved by different amounts. The board still requires Indianapolis. |
| 73 | NALJ | Verified the Japanese title sprite positions and angled label against the display list, plus the portraits, fire textures and stage banks. The PC check returned eight title samples, 118 in play and 42 paused across solo, versus, targets, platforms and training. The practice scenes use 52 and training uses 53. Verified the fighter's model link and owner in play. The later race course was not reached. |
| 74 | NOBJ | Verified the Japanese title layers and both indicators, plus the tutorial map, camera movement, all six stronghold coordinates and all four live blocks. New Game introduction lacked the map and was rejected. The page follows the reference tutorial only. |
| 77 | NPGJ | Matched on follow-up. Decoded the Japanese mark, garden, device and glyphs. Verified the Japanese helper word 0xa4b3a4a8 from cartridge offset 0xddf7c. PC title 19, both training days, then mode 6 in the autumn forest at 300 points, voice 20 to 21, days 2. Pause 9 for 304 VI and back to 6. The PC harness simulated VRU word results from the Japanese vocabulary. No microphone test. |
| 79 | NPFJ | Matched on follow-up. All 40 island tiles, the 16-piece Japanese logo, 27 course and tutorial tiles, 151 species and seven course labels decoded from the cartridge. Checked the seven level callbacks against their registration sites. The beach replay took 60 photos and paused at 13. The report kept a stale camera word outside RDRAM, so the reader requires the report overlay and phase 2. The one-photo report gave (540 + 800) × 2 + 240 = 2920. The PC check sampled the title twice, camera 113 times and report 83 times. |
| 80 | CP2J | Mode 2 title, mode 32 battle. The 80-byte slots at 0xb4bf0 read HP 120, 159, 141 and the first fell to 46. The surrender prompt read 3 and 4. Checked all 151 portraits, 151 names and 165 moves. The name table alternates species and category. The JPEG crop ends above the credits and keeps the entire wordmark on narrow screens. |
| 81 | NP3J | Checked all 251 portraits, species and move labels, including mixed single and double byte digits. Active slot changed from 0x80146898 to 0x801468ec. HP changed from 157 on the first to 145 on the second and the move counter dropped from 10 to 9. The surrender prompt read 4 and 8, then cleared. |
| 82 | NPBJ | Single-player puzzle mode 6. All three play banks match after decoding. The taller Japanese logo comes from 0x3b732c. The PC board matched 17 columns by 13 rows. Paused at 110 and resumed to 150 with red loaded and yellow next. The depth-28 versus board is excluded. |

The board checks include synthetic valid and mismatched scene rows for every board in the three Mario Party profiles. Live regular board play is confirmed only for CLBJ. NMWJ and NMVJ need follow-up regular board captures. The other replay limits above remain open.

## Ranks 83–102

All 20 cartridges ran on the PC and have exact profiles after follow-up checks.

| Rank | Code | Checks |
| --- | --- | --- |
| 83 | NRAJ | Matched on follow-up. Arcade race active pointer 0x80180bf0, countdown 42 to 29 seconds, elapsed 12.72 and best 2:00.00. All 29 HUD blocks moved by -0x820. PC decoder produced 50 pictures and the full indexed Japanese title. The last two tile columns in the archive belong at the left. |
| 84 | NRHJ | Enabled. The PC replay at step 4899 passed the digest for all eight chunks at +0x80d0. Separate flag, mask and cell shifts yielded 80 HP, zero cash and the visible nine cells around the player. |
| 85 | NSGJ | Relocated the scene and slots by +0x490. Checked the directory at 0x136000 against cartridge offset 0x24f912. Three matching live chunks, title decode, empty inventory and pickup of item 43 in slot one. |
| 86 | NSKJ | Matched on follow-up. All fields moved by -0xce0. Compared the 23 race pictures and palettes and assembled the 24 Japanese title tiles with tile 24 first. Saw title 1028/1/3, single-player course 9 with five laps, positions 27/110/108/62, ranks 3/0/1/2 (fourth on screen), then pause 1. |
| 87 | NSNJ | Verified the whole Japanese mark inside the central 8 by 6 tiles and its palette across six samples. Compared all 25 race images and each palette entry used by their pixels. Address words after the colors account for changed bytes. Saw fourth place, ten seconds left, then pause at elapsed 55968 and resume. |
| 88 | NSAJ | Matched on follow-up. Rendered the full 1464-vertex Japanese title model, checked the two icons and all ten number crops. Tokyo flight gave plane 0x8034f990, pilot 0x8027a624, 900 second limit, increasing elapsed time and repeated pause transitions. Stock stayed at two with the same surrounding words as the reference. |
| 89 | NDKJ | Matched on follow-up. Decoded Japanese DR_TITLE.TEX at 0x5aca4. Compared all frame, health and number pixels from the sheet at 0x1a9c80. The first round began at 80/80 and ended at 0/67. In round two pause showed 75 seconds and health 46/73, with the two timer slots at 0x39b144 and 0x39b35c. |
| 90 | NFXJ | Matched. Corneria showed shield 235, two lives and three bombs at +0xf930. Checked the ship and 19 HUD tiles. The title display list in the PC replay identified the kana, red 64, TM and seven RGBA16 star tiles in the 0xa35410 bank. Compared the assembled logo with the title and checked the three pilot names from that same bank, stopping before the surname separator. |
| 91 | NS6J | Checked title, ship pictures and digits. The pause flag at 0xabd8c switched twice. First pause held score 239256. |
| 92 | NJFJ | Assembled 18 Japanese title strips at their header positions. Room 349 at title. Passed name entry and the opening sequence. Actor 1 reached room 92 with matching saved room and location. Firing changed ammunition from 100 to 93 and then 89. Pause set the flag. |
| 93 | NRSJ | PC mission 0 at 0x22d910 after the crawl. Verified the live table pointer, four lives, six shots, pause and the first two disclosed objectives. The caption bank is 2580 bytes with 68 labels. Matched 815 glyphs to the Japanese cartridge atlas, including the last goal in the last record. Other missions were not played. |
| 94 | NSWJ | Verified both title atlases in the 0x6a9234 bank, the cockpit block and 4096 live bytes. PC check decoded 52 pictures. First stage showed four lives and paused at seven seconds (7.349 in RAM). The HUD byte precedes the relocated display list. Checked the second stage health word against the decompressed stage record, not in play. |
| 95 | NEPJ | All five image groups checked with three different offsets. Matched the complete 91-entry path archive at 0x12cb180 and scene signature at 0xa59f0. Read route 74, twelfth place and pause at 39.84 seconds, then resume. |
| 96 | NBWJ | Matched lane and marker by content. Decoded both sides of the Japanese title from 0x2a975c. The deck and pins moved by -0x140. Checked the menu, all ten heads at 30.25 with the four expected depth rows, pause and return. |
| 97–98 | NSMJ | Enabled both after the follow-up below. |
| 99 | NLCJ | Matched on follow-up. Checked three identical banks and the Japanese 256 by 96 mark. Compared the scene chain at 0x8a31c with the US chain. A race gave 0x80101738 through pause, distinct from all three menu samples. Course 3 showed lap 0 to 1 of 6, sixth of six, six moving coordinates, no arcade countdown. Restricted to this verified scene word. |
| 100 | NGBJ | Matched on follow-up. Four strips, panorama and display-list pair checked at the title. Confirmed the racing field at 0x8cde4 changed from 1 to 2 after countdown. Pointer 0x95604 gave 12 coordinate pairs and the player and eleven opponent callbacks. All four track chunks matched and the PC decoder produced five pictures. |
| 101 | NRCJ | Matched all 19 live chunks, both map constants, all 16 decompressed title tiles at +56 and the car records at +0xc0. All twelve ranks formed a permutation. Saw the start, lap one, pause and resume. |
| 102 | NTRJ | Matched on follow-up. The indexed 400 by 300 title and palette are resident during earlier publisher screens, so require both texture commands. Verified the full Japanese artwork on the existing checkered page in the PC renderer. Checked the 27 strided chunks, three course words, player 0x8031c890, all 20 positions and a lap-one race. |

## Ranks 103–122

| Rank | Code | Checks |
| --- | --- | --- |
| 103 | NL2J | Matched on follow-up. Full 21-part title digest and all three indicators passed at 449, 524 and 599 VI. Race wear and limits moved by +0x10e0, the five labels by +0x1110. Verified the single font copy at 0x7e44e0 and decoded 52 pictures. Tire readings fell below 3600 from a 4900 limit. |
| 104 | NTBJ | Matched the single Japanese title texture and sky from the title display list. Verified all eight faces, ten digits, both match values, the 52-second countdown and a separate pause at 51. Both bouts use round flag 1. |
| 105 | NVYJ | Matched on follow-up. Both compressed banks identical at +0xf0. Checked the intro, menu and Corsica SS4 arcade race. SYL, JYV, PAL and PLA gave 0, 81, 308 and 1306 ticks at 30 Hz when the countdown reached 32. The pause pointer at 0xb755c changed from zero to 0x800b75cc twice, reverting on resume. Restricted to the four observed car records. |
| 106 | NT2J | Used the second title bank, matching the Japanese mark, and verified all nine letters in the larger font. After the intro the 24 live layout blocks matched at -0x7e0, distinct from the cutscene shift. Checked the active dock at 100 health, three lives and zero bullets. |
| 107 | NWXJ | All 17 banks matched, with the clock palette and digits at -0x84fc and title at -0x18710. The title signature appeared at 0x1cc120. Saw the clock at 1:24, both bars at 6 and 72, and pause and return. |
| 108–110 | NWRJ | All three sets of four rider names came from the cartridges. Matched water, title pixels, helmets and glyphs separately. Each replay gave IDs 0, 2, 3, 1 throughout phase 31, with active 1, 3 and 0. Rev 2 changes the gap between riders to 0x16fc. |
| 111 | NWGJ | First period in play, pause text at 0xc7800 and return to play. Checked the title, all three strips of crowd, palette, period labels, digits and panel. The Japanese compressed HUD uses 0x245d9 bytes. Its crowd and lettering moved by 0x70 and its panel by 0x4e0. The US decoder defaults are unchanged. |
| 112 | NWTJ | Matched on follow-up. The six meshes are identical starting at 0xbd778. Verified 30 live blocks in two runs, including the six pieces, both gauges, digits and lowercase score, level and next lettering. PC decoded 60 pictures including padding. Checked player 0x801ab6c0, level 1, score to 159, leak to 51164, quake, upcoming piece and pause at score 6. |
| 113 | NWCJ | Matched on follow-up. Compared all 31 map chunks (ground unchanged, others -0x6e0), 13 coordinate pairs and heading, tank and fuel (-0x1d70, 99 to 96 to 94). Verified the 244 by 166 mark and shared background in the resident title through the PC renderer. |
| 114–115 | NWDJ | Both Japanese title screens decoded with the full mark above the crop. All four icon and palette regions matched. Read 8 of 8 rounds and HP 100 during play, with the active byte at 0x10de0c and 0x10de1c respectively. |
| 116 | NYSJ | Checked the Japanese book cover and font, including different I, O and S crops. The table read advanced from 15 to 29 on a retry. Require the course flag at 0xe2148, which cleared on losing a life and returned on the retry. Verified 14 on a separate route, a coin in play and one apple worth eight with one enemy on the retry. |
| 117 | NTMJ | Checked both layers of the Japanese mark, the 25 glyphs and the two gem palettes. Reached stage 1-1 beyond the opening dialogue. Checked 1000 health, 30 red gems, no gold gem and the running clock against pause, plus the game references on both sides of the flag byte. |
| 118–119 | NZSJ | Matched. Both Japanese revisions entered a file, passed the opening film and reached playable scene 101, with 48 health, 0 rupees and HUD 50. Pause changed from 0 to 6 and returned to 0. See below. |
| 120–122 | CZLJ | Matched each full cartridge against its corresponding US revision except byte 62. Applied the matched revision separately and checked title, instrument and map data. All three PC runs entered a Japanese name, confirmed the file and reached the opening movie with mode 0, movie 65523 and actor 513. |

## Follow-up for ranks 97 and 98

The Japanese releases store course and mission names in the same bank as their one-bit font. Read the indexed lines and compose voicing marks with the following glyph. The two independent caption sheets matched pixel for pixel. Checked all 90 mission records and the level index while decoding. No names or letter bitmaps are bundled.

The original and Shindou ROMs use different course tables (0xe454 and 0xe45c) and mission tables (0xead0 and 0xead8). The original also moves two course display lists to 0x14508 and 0x14f30. Checked the level, HUD, save slots, mission number and pause reads on both. From the title and file screens each run entered level 16 with four lives, mission 1, zero stars and zero red coins. The pause value switched to 2 and back twice during movement on the grounds. The Shindou red coin byte is at 0x343c3e, confirmed against the reset and two update instructions. A live pickup in a mission was not part of these replays.

## Follow-up for ranks 118 and 119

The two 22,300-step PC replays used separate scene pointers (0x1eda10 and 0x1edcc0). In the Japanese code the pause, transition and fade offsets are 32 bytes earlier, while the instrument mode and room offsets stay put. The file signature comes from a cartridge string because the Japanese ROM header begins differently.

The complete item sheet is in file 8. It includes all 102 entries in inventory order. The 24 mask IDs in both code tables are 28 higher than in the US release. Compared title composites pixel for pixel across revisions, checked the four Japanese location glyphs and the ten instrument labels, and verified all 248 decoded image keys by count with explicit checks for the items, location plates, staff, clef and labels. The later tower scene, collecting masks and playing the instrument were checked through cartridge data and code, outside the live opening replays.

## Title review for rank 84

The Japanese title uses moving models behind its logo. There is no matching pair of still background pictures. The review uses the complete Japanese logo at 0x1adf8d4 and the opening sequence's sky, cloud and ocean layers at 0x1b11cd4. Compared the tile order with the PC intro display list. The private review sheet is build/NRHJ-review.png in this worktree. No screenshots or cartridge graphics ship with the profile.

## Follow-up for rank 68

The Japanese game moves area, map and location by -0x20, mode by -0x21f0 and the inventory by +0x1c0. The item names follow the Japanese item records at 0x63cb0. The app decoded the names, headings and locations using the three font banks. Checked the complete proof sheet, including mixed kana and kanji and the Latin abbreviations. The PC cached interpreter repeated the last picture during the letter transition. A private pure interpreter build reached play on the stairs. No device result or live battle check is implied.

## Follow-up for rank 76

Compared decompressed code references for the player and stage (+0x670), objectives (+0x6c0) and selection (+0x700). The file page retains the original English layout. The local Japanese cartridge also shows Japanese lettering over its title animation. Here the model is taken from the matching compressed bank at 0x1377405. Compared every mission and objective string after decoding, including the two banks where other text differs. Played the first solo mission only.
