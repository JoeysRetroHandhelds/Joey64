# Second-screen remaps on PC

The ten remapped copies and the CPSJ, NCZJ, NDCJ, NAFJ, NBNJ, NEVJ, NT6J, NS2J and ND6J pages are enabled. New layouts remain in debug until they are finished. The local sheets pair each game frame with a 1240 by 1080 PC rendering of the companion drawing code. Captures and game data stay out of Git.

## Virtual Pro Wrestling 64 (NVPJ)

- The title uses the single 320 by 240 indexed arena picture with both lines of lettering intact. The animated Start prompt is separate. Six title samples matched, and ten intro samples did not enable the clock.
- The clock follows the five texture commands at 0x2a0170 and intervals of 0xa10. It validates the full pointers because the digit bank crosses 0x802a0000 and changes stride. The last two intervals are 0xa0 instead of 0xd0. The profile supplies all ten digits, the colon and three crowd textures. The US page and its revision retain their original ordered address lists.
- The PC reader admitted 23 playing samples and held three paused samples in the long match. The clock advanced from 00:01 to 03:10. A separate replay paused at 00:52, ended the bout through the pause menu and returned to the tournament. Two bracket samples failed the artwork check. The next entrance had no active clock and the next bout read 00:06. This checks ending through the menu, not a pinfall.
- The local comparison sheet uses the 01:23 game frame. The 98:58 width check is synthetic and uses only cartridge glyphs.

## F-1 World Grand Prix II (NF2P)

- The title uses 12 flipped 64 by 32 textures and two 128 by 12 strips from the intro, combined into the complete mark. The 320 by 90 guess from the comparison list was a cockpit texture. The HUD has its own 328 by 10 IA8 font. The profile checks the bank and all 22 names as a single digest.
- The field at 0x120488 contains 22 pointers. Halfword 0 identifies each car, +400 tracks its place and +402 stayed at its starting position. The driver comes from the record at the player pointer. The profile requires a complete permutation and holds the previous table when the player's HUD at 0x15613c trails a change of place. The 1240 by 1080 preview uses the same VI 3434 as the game capture, with the driver in 12th place. Long names fit on both sides.
- Live659 admitted 26 playing samples across five PC runs and held seven paused samples, including sound options. Two runs retired from the Australian exhibition, one under acceleration. The finish flag at 0x12070c rejected all eight results samples despite intact car pointers. The opening and demonstration produced no live table. The race tested the default driver from sixth to 22nd and retirement, without completing four laps.

## Pocket Monsters Stadium (CPSJ)

- The title is the cartridge JPEG at 0x2e2ba0. The match page uses the battle backdrop, the 24 by 20 font and the game's own name and move pointers. The decoder checked all 151 species and 165 moves. The central circle follows the active record. The other five party members stay in selection order. The page is limited to six-member parties. The names are species names, not trainer nicknames. The Japanese portrait bank was not verified, so this is a separate layout for review.
- The six 80-byte records at 0xae910 change during the match. The selection screen's copies at 0x109b18 do not. The live pointer at 0xaf928 followed slots 0, 1 and 5. Player HP dropped from 69 to 43, 27, 17 and zero, then the next two members also fainted. A separate run surrendered through Start and returned to the match menu. Both the battle overlay and the font signature disappeared before the game cleared the old active pointer.
- Live659 rejected 15 title and 14 selection samples, admitted 38 in the long battle, 10 in the surrender run and 22 in the paired capture. It rejected all 11 samples after surrender. The comparison uses VI 8914 with 17 of 69 HP. The width check uses five-character names, seven-character moves and three-digit values. No separate pause screen was reached. Start opened the surrender prompt.

## Jikkyou J.League 1999 Perfect Striker 2 (NPSJ, original and Rev 1)

- Both SHA-256 entries select the same layout and addresses. All 41 title samples matched the complete 320 by 240 bank at 0x33b700. Each strip is inverted vertically before assembly. The flags use independent palettes at 0x29c338 and 0x29c398. The original 112 by 8 digit strip is at 0x326580.
- The paired samples show 3 and 9 on VI 10847 in the original, 21 and 13 on VI 10981 in Rev 1. The two bytes at 0x136570 follow changes of possession. The low halfword at 0x13655e stays 74 through a goal. The upper half changes, so matching the full word would incorrectly reject the next kickoff.
- The reader admitted 35 match samples in four games, held 10 during pauses and goal sequences, and rejected all 16 rematch menu samples. Both copies exited through the pause menu. The attract match did not enable the page. Coverage is limited to the verified default preseason fixture. Other flags fail the complete artwork check.

## Jikkyou World Soccer 3 (NJ3J)

- The CupPitch page uses the title at 0x7ce3fa. The ball and all 22 players use the Japanese position table. The score and the two flags use separate offsets. Only the verified Japan and Korea exhibition match (18 and 19) passes the artwork check.
- The reader rejected all 30 attract samples and all 10 after quitting. It admitted 41 live samples across three runs, including kickoff at VI 6414 and the 0 to 1 score at VI 12049. It held 10 during goals, replays and pauses. Replay at 0x104ac4 clears before the second kickoff. The exhibition check at 0x118f64 excludes the same teams in a demonstration.

## SD Hiryuu no Ken Densetsu (NDCJ)

- The resident title uses the cartridge's CI4 strips in the 0x232c10 bank. All 24 title indicators across four runs matched the full 75,264-byte digest. The first six tiles above the Japanese lettering share a strip with the subtitle. The 3D mesh in this cartridge belongs to the publisher intro.
- The clock moved to 0x3aa02 and 0x3aa04. The values 52 through 61 stand for 1 through 9 and then 0. Both health bars use the actual HUD fill widths at 0x211600 and 0x211610, from 110 down to 0. The left bar emptied and refilled at the next round. The right bar fell from 110 to 94. The paired picture shows 31 seconds and widths 67 and 110 at VI 9501. The Japanese page uses both bars in place of the original's two fixed names.
- The reader admitted 49 live snapshots, held 6 at the pause prompt and rejected all 8 after selecting quit. The freeze bit can persist on exit, so the pause rule also checks the clock surround. The demonstration never passed the clock check. The width check uses both bars full and two eights.

## J.League Live 64 (NJLJ)

- Four triangle lists in the loaded title supply the league lettering, Japanese text, LIVE and 64. Only the front faces are drawn. The paired view uses the whole logo at VI 1026. The artwork becomes available during the intro and disappears at the menu.
- The two 51 by 34 crests at 0x355490 and 0x355d90 have separate palettes. The paired view at VI 4239 shows the same home and away crests and 00:20 in the game and the page. The clock at 0xf5534 stopped at 48 on pause and resumed from 41 and 54 in a separate test. The longest display check uses 03:58. Only the verified fixture and 240-second limit are admitted.

- The timer and both crests survived returning to game selection. The match flag at 0xdc970 cleared. With that check the reader rejected all 11 post-exit samples, plus 13 in Formation. The final five runs gave 18 verified title samples, 93 live and 24 paused. The player exited using End and Yes.

## Custom Robo V2 (NCZJ)

- The title bank at 0x8f1568 expands from 23,623 to 77,312 bytes. The opening plaza is scripted. The separate play page follows the training duel once both robots load. Each tag and its 10 digits come from the HUD, with red and blue palettes decoded separately.
- The pointers at 0x1fc000 and 0x1fc028 identify the two position records. Their X and Z coordinates drive the overhead markers in fixed world orientation as the game camera rotates. At VI 28644, the HUD showed 1000 and 243. The second bar dropped to 138, 72 and 6 before refilling. The separate direction run reached both edges of the arena. The width check shows 1000 on both sides.
- The reader admitted 58 live samples and held 7 pauses. It rejected the opening movie despite the same two pointers, and rejected all 37 samples after leaving battle. The title and customization screens never enabled the combat page. This check covers the tutorial fight, including the second robot respawning and the transition to configuration.

## Choro Q 64 2 (NCGJ)

- The grandstand and title are separate CI8 images at 0x210138 and 0x2393f8. The first circuit uses the 64 by 64 map at 0x11c220 and the red and purple markers from 0x103d58. The original CountryRun course sign belongs to a different game and is omitted.
- Six sets of wheel coordinates start at 0x1f9390 with a stride of 0x3e4. I compared them with the six texture rectangles drawn after the map at 0x23a140. X increases to the right here. The sheet shows the five rivals rounding the far end while the player drives into the barrier. The second check uses the spread across the course at VI 11568.
- Across three runs the PC reader admitted 51 live samples and held five pauses. Both the map and the wheel positions remained loaded on the main menu. The exit flag at 0x14f89f rejected the fade and the roster pointer at 0x147708 cleared for all nine menu samples. Only the first circuit with this map and six cars is covered.
- Leaving the title idle launched a demonstration on the same circuit with the same roster. Checking 0x14fed4 excluded all six demonstration samples without losing a live sample.

## F1 Racing Championship (NFRE, NFRP)

- The two directories give matching 368 by 272 and 336 by 72 MBM layers with separate 512-byte palettes. Their dimensions are checked individually, including the two original Monaco layers. The HUD reads five 64 by 64 font sheets and the selected palette from memory. Both editions produced the same artwork digest.
- The paired frames show Brazil at 22nd in second gear and Europe at 21st in second gear. Gear fell to first in both. The width check uses 22 and 6. The European game frame retains the PC capture's interlacing.
- The gear changed even during Game Over. I guarded both the active race and the abandon transition. The Brazil reader admitted 12 samples, held 23 and rejected 17 after abandoning. Europe admitted 16, held 23 and rejected 17 after abandoning. Those totals include the quit prompt and a separate run through Game Over on the opening Malaysia race. Neither reader admitted the title, car selection or introductory camera.

## Masters '98 (NM9J)

- The 13-section terrain has a different origin from the 14-section Waialae version. Both tree and target pointers must identify a decoded hole. All 18 course and green pairs were rendered from the cartridge on PC. Only the first hole was reached in live play.
- Seven PC runs admitted 142 samples on that hole. Eight ordinary pause frames, five scorecard or ranking frames and two quit prompts held the map. Play returned after the cards. Confirming quit invalidated the target pointer on all 11 remaining frames, including the menu and match setup. The comparison uses VI 1533 and VI 4395.

## Doubutsu no Mori (NAFJ)

- The title uses six letter tiles from the Yaz0 bank at 0xcb0100 over the game's grass pattern. The dialogue window and name tab come from 0x675720. The 12 by 16 kana sheet starts at 0x9bb008.
- The message window follows the start and end offsets at 0x1426ac and 0x1426b0. The speaker field contains six cells. Branch targets are skipped, and the separate reply buffer at 0x142700 is used only while the menu is fully open. Unknown controls and incomplete messages are held out.
- Seven PC runs, 388 samples. The reader admitted 141 messages including 19 reply menus. The two-reply cursor moved down and back up. A three-reply menu was checked after entering a name. The final route reached the snowy station. The active flag cleared during both name-entry screens and after the last station message. The comparison shows VI 456 and VI 2888. The extra checks show a four-line date and the three-reply menu.

## Bakuretsu Muteki Bangaioh (NBNJ)

- The star field and logo each use their own CI8 palette. The stage page uses the two pilot portraits, sky, life gauge, charge bar and both sets of digits from the game. Damage changes the gauge palette in place. The ten original segment colors come from the separate copy at 0x1ed194 so damage does not invalidate the artwork.
- Ten PC runs of the opening stage gave 246 live samples, 69 held at the quit prompt, 11 title samples and 85 rejected during startup, menus and dialogue. Both pilots, damage from ten to eight, charge changes and resuming were observed. The runs ended in play or at the prompt. Quitting to the menu and subsequent stages remain unverified.
- Comparison at VI 463 and 3330. The latter had eight segments, 1850 points, 264 seconds and 239 charge. The separate width check used the other pilot and full bars.

## Neon Genesis Evangelion (NEVJ)

- The player and opponent waveforms follow the floating-point gauge widths at 0x1f0f14 and 0x1f2454. The two original name tags and the power panel tag must match. The external supply switches to the internal clock when 0x1fa168 becomes one. Each of five digits reads the seven alpha flags in its own palette, four bytes apart. The cartridge supplies the two sizes of segment artwork, three title words and both power labels.
- Five PC runs on mission one. The reader admitted 47 samples, held both pause frames, found three title frames and rejected 63 other samples including all seven at Continue. The long run covered the second health recovery and the end of the fight. Other missions have not been validated.
- Comparison at VI 5233 and 9605. At the latter capture the clock palette read 4:48:07 while the presented frame showed 4:48:04. The page uses the live palette with no timing correction. The other checks show external power and all segments lit.

## Tetris 64 (NT6J)

- The next piece and its color are separate halfwords at 0x2f28da and 0x2f28dc. Only the seven observed combinations pass. The page uses the darker preview tiles, original alphabet and cyan digits. Sampling four pixels out of every eight fits the game photograph and tiles in 94,976 bytes. Only the two verified opening photographs for A and B play are admitted.
- Seven PC runs on levels 0, 3 and 5 include a line clear. At VI 1905 the total had reached 40 but the displayed score was 38. The page follows the latter at 0x2f2844. By VI 1942 both read 40, with one line. Start paused and resumed play. The active flag cleared before Continue.
- 112 live samples, nine held at pause or startup, 16 title samples, 173 rejected including menu, Ready and end states. The comparison uses VI 431 and 2164. The width check uses the straight piece and eight score digits.

## SimCity 2000 (NS2J)

- The cartridge table at 0xe20d0 references 300 CI8 tiles, including repeated sky tiles. The title leaves out the separately drawn prompt. The terrain and compass use the original palette, tree icon and compass. North is fixed at the top.
- The map samples the central 120 by 120 plots. Water and slopes use every second plot from 0x1211b0 and 0x11d1b0. Tree cover uses every fourth plot from 0x1191b0. The 305 fields fit the current reader. This is a terrain overview. It omits building detail, individual street tiles and the outer four plots on each edge.
- Five PC runs include four different generated sites, confirmation, both name entries and the first city tools. The reader admitted 70 map samples, held 49 dialogue or naming samples, detected eight title samples and rejected 32 startup and film samples. Comparison at VI 455 and 2193. A second generated site was checked at VI 4015.

## Densha de Go! 64 (ND6J)

- The title uses the upper 296 lines of the resident CI8 image. The dial, station passage sign, meters, clock labels and digits use the original indexed textures and palettes. Only the first verified 05:57:40 passage is covered.
- Five PC runs included waiting, accelerating, braking, two pauses and the results. The last three runs gave 36 live samples, four held pause samples and three titles. The gauge pointer, art digest, scheduled time and end flag exclude setup and results.
- At VI 4789 the simulation speed at 0x1bf4b4 gives 65.8 km/h. The needle travels 45 degrees per 20 km/h. Distance fell from 1639 m to 1332 m then 1114 m. Both clocks use 20 ticks per second. The comparison pairs VI 543 and 4789, with the stationary case at VI 2360.

## Fuurai no Shiren 2 (NSIJ)

- The CI8 mark and its IA16 halo sit over three cloud textures, the roof, and the two walking sprites. The sprite stamp at 0x331e9c selects a stable pose as the other frames relocate the clouds. Both matching snapshots in the first repeat and all 12 in a denser pass verified against the combined digest. The play page uses the dungeon water and stone, the HUD font and the live yellow cursor position and direction. The HUD guard admits the observed single-digit floor, level and gold with two-digit current and maximum HP on the first two floors.
- At 0x143450 the 76-column terrain grid marks explored cells with 0x400 and impassable edges with 0x100. Rows 6 through 47 cover the observed route. Three masks per row per layer fit alongside the title in the 320-row plan. Unexplored rooms stay hidden.
- Nine runs yielded five title samples and 169 gameplay samples. The room and corridor count went from 42 to 86 to 148 walkable cells, then reset to 43 on the next floor. The bridge prompt and transition lost the HUD guard. Comparison at VI 3597 and 8071, with the opening room checked at VI 5380.

## Puyo Puyo Sun 64 (NPYJ)

- The CI8 source panorama at 0x3a8a00, its sky colour and three CI4 clouds sit behind five overlapping sun and logo layers. All 14 title samples in the repeat run matched the full digest. The scrolling copies of the landscape vary each frame and are excluded. A palette check excludes fades. Gameplay shows both upcoming pairs for each side using all five original colours, the central sun, NEXT and the two score palettes.
- The first match uses the shared sequence at 0x163720. The independent indices at 0x163a2a and 0x163e5a select the large pair at -3 and -4 and the small pair at -1 and -2. The reader requires both pointers, valid indices, stage word 356 and the exact art digest. It shows the queued pair during the short slide into position.
- Five PC runs yielded 33 titles with matching digests, 78 match samples, 11 pauses and 131 excluded startup, menu, film and result samples. Checked scores at 0x1632cc and 0x1632d0 through the first match and a seven-digit width case. Comparison at VI 3334 and 2596.

## Puyo Puyoon Party (NPTJ)

- The full 320 by 240 CI8 balloon field from 0x1c8b80 sits behind the five original logo layers. All 14 title samples in the repeat run matched the combined digest. The play page uses the first round's wells, upright borders, original score and clock glyphs, and the settled piles. It leaves out moving pairs and uses the single-piece art for connected cells.
- The colour byte in each 16-bit tile starts at 0xeb265 and 0xebe4d on the bottom row with a stride of -32. Verified red, green, blue and grey nuisance cells. The glyphs follow the simulation count by two ticks, including 50.11 at VI 5736. Scores are the live counters and can lead a rolling digit.
- Four PC runs include 16 title samples, 81 playing, 13 paused and 78 excluded outside the round. The long run passed 60 seconds before results. Comparison at VI 1208 and 5736, plus a width check with two seven-digit scores.

## Rakugakids (NKRP)

- Layer the eleven opening tiles over twelve pieces of the hillside and sky. Three opening samples matched the combined artwork. Only the matching animation frames pass the title digest. Play pairs each player tag and fighter name with the upright portrait and life meter. Green covers the second 160 units and yellow the first. Red shows lost life rather than interpolating the damage animation.
- The European reader checks complete banks and fighter IDs for Clione / Andy and George / Andy. Other pairs stay off. The two counters are at 0xacb88 and 0xacc78. A zero ends the display. At 0x19f29b the active value is 1 and pause is 5.
- Four PC runs include 4 matching opening samples, 102 active, 2 paused and 102 excluded. Checked both rounds, knockouts, the two different name widths and life from 1 to 320. Comparison VI 790 and 5986, additional matchup at 9599. Repeated all four runs with the paper wall, trim, stickers and floor in the two verified banks. The stage moves by 272 bytes between matchups. Counts unchanged.

## Rakugakids (NKRJ)

- The Japanese opening adds a twelfth logo tile for the subtitle over the same hillside layout. Five samples matched the combined artwork. The verified matchup is 2 / 5, with a separate name and portrait bank. Life is at 0xac338 and 0xac428. The pause byte is at 0x18521b.
- Three PC runs include 5 matching opening samples, 45 active and 3 paused. The other 88 include the knockouts, name entry and return to the opening. Comparison VI 798 and 6409, plus a full and near-empty life check. Repeated all three runs with the Japanese stage wall, crate, post and grass in the checked bank. Counts unchanged.

## Mario no Photopie (NMPJ)

- Fill the page with columns 24 through 583 of the 684-pixel-wide title, stopping at row 357 above the credits. The room uses the seven activity signs, door textures including CLOSED, wallpaper and rug from the cartridge.
- The centre door follows the selection at 0x12eb68. Skip window slot 2 while turning. Only the observed room without writable SmartMedia is supported. The page does not infer edits, storage or availability beyond the textures and stops when leaving the room.
- Four PC runs saw 33 title and 168 room samples including all seven doors in both directions. Six window samples and 22 entering or inside options were excluded. Rechecked 12 title and 95 room samples after reframing. Comparison VI 528 and 1103, with the options door also rendered at full size.
- The final 88,192-byte bank keeps the Japanese label strip of each sign and repeats the lower panels for open doors. Reran the complete rotation with this bank, verifying 12 title, 95 room and 3 window samples. The full companion suite passed with the 96 KiB limit unchanged.

## Taz Express (NTXP)

- Use the 128 by 96 RGBA32 mark only in the opening scene. The first beach supplies the water, parcel and red chevron. The pointer follows the HUD bearing from 0x142898 and 0x14289c with the vertical axis reversed. It indicates the same direction as the game, without estimating distance or deliveries.
- Scene 52 and the checked textures limit coverage. The matrix flag at 0x1428a4 drops to zero on pause. Four PC runs include 16 verified title samples, 71 active, 8 paused and 77 excluded. Checked both sides of the crate, the camera turning and returning after falling into water. Comparison VI 1394 and 6408, opposite bearing at 7314.
- Repeated all four runs with beach art behind both pages. Follow the active task at 0x13fe00 to the display list address and size. The three parcel sprites matched the rendered texture in all 71 active samples, including two with an extra message after them. Do not infer a count when the draws disagree.

## Doraemon (NDRJ)

- Nine CI4 strips supply the two lines of the title over the original indexed clouds and wave tile. Ten repeat title samples matched. The final face scanline rounds off the chin above the separate bell. The opening clearing uses the four face tiles, nose detail, bell and live heart digit. Restore the CI8 HUD's exchanged words on odd lines. Read the digit texture address from 0x1d2ed4, aligned to the ten tiles. The observed digit was 2. The portrait rises with world height at 0xfb834, including jumps and slopes.
- Three PC runs include 31 verified title samples, 77 active, 43 held during pauses or dialogue and 89 excluded. Checks include repeated jumps, the fairy conversation and play after closing the menu. Comparison VI 1153 and 3331. Digit 8 was also rendered as a width check.

## Doraemon 2 (ND2J)

- The three independent title palettes supply the main lettering, subtitle and numeral. The daytime panorama at 0x2158e0, two cliff tiles and grass fill the background. The ridge approximates the slope in the opening view. All three repeat title samples matched. The first forest HUD supplies the two dials, needle, star and crystal count. Follow the compass angle at 0x20db52 in degrees and the count at 0x20def8, observed from 000 through 003.
- Four PC runs include 11 title, 77 active, 45 held for dialogue, camera sequences or pause and 85 excluded. The long run returned from two cutscenes and a pause after collecting three crystals. Comparison VI 884 and 9983. Checked a second bearing and 888 at full size.

## Doraemon 3 (N3DJ)

- Town and subtitle use CI8, with two CI4 pieces for the logo and numeral. In the opening street the portrait follows jump displacement at 0xfe878 from ground to 160 and back. The opening street uses its houses, shop, wall, tree, fence and gate. Read the task base at 0x10e350 and length at 0x10e354. Validate all six half-heart commands at 152-byte intervals from 860 bytes before the end, plus the end marker. Only the observed three-full-heart row is supported. Other layouts stay off.
- The repeat run yielded one title, seven street scenes including takeoff and landing, four dialogue or pause holds and one rejected command layout. The other 17 did not match the street or jump bounds. Also checked the original title and street snapshots. Comparison VI 821 and 8931 with a separate grounded render.

## Goemon Mononoke Sugoroku (NGPJ)

- The first hand uses the last three card draws, with the front card at 0x97c34 and its frame or cross at 0x97ca4. The flanking cards follow draw order, which can differ from menu navigation order. Eight verified designs only. The board, die and later hands without these draws stay out.
- Nine PC runs, 45 title frames, 74 hand frames and 631 excluded. Followed five successive selections and the reverse trip to the hammer. Compared VI 970 and 7048, then 7400 for the uncrossed frame. Logo overlays the patterned background in 18 pieces.

## 64 de Hakken!! Tamagotchi (NTWJ)

- Opening board only. The game draws the same case with four palettes. Read all four board counts at 0xb56d6, stride 968, and enlarge the case indexed by 0x108a14. The first circuit moved from 64 each to 61, 62, 64, 61 in the comparison. The first minigame changes the texture bank and the later board is outside this profile.
- Four PC sequences, 19 titles, 83 live, 3 held for instructions and 186 excluded. Compared VI 803 and 10434. Checked 0, 99, 88 and 11 separately.

## Dance Dance Revolution (NDFJ)

- First stage life meter at 0x34ac78, 13 at entry, falling to 1 before failure and increasing from 11 to 12 in the play run. The four stationary arrow textures use the adjacent inverse palette. Light the held pad directions from 0xd0114, including combinations.
- Four PC sequences, 25 title frames including a return after failure, 81 stage frames and 109 excluded. Two repeat runs after adding the first stage backdrop and step ratings gave 64 live, 59 excluded and eight title samples. Compared VI 1335 and 3745. The HUD shows judgements in place of a numeric score. Only draw PERFECT, GREAT, GOOD or MISS when the command points into the matching message bank. Checked 26 segments and four arrows lit at once.

## Dezaemon 3D (CDZJ)

- Solid Gear only. Read spare ships at 0x23648d and score at 0x249f90. The count reaches zero before the score reaches 2400. Use the logo draw to distinguish the title from the editor and game picker which retain the same textures.
- Nine PC runs, 13 title, 41 live, 2 held on Start and 302 excluded. Compared VI 1037 and 4771 and checked all eight digits with zero spare ships. The revised title uses the reflection source at 0x27f020 and all three visible cube faces. It holds the cube still. Three repeat runs with the Solid Gear lettering and tower textures gave five title, 41 live, two paused and 64 excluded samples.

## Getter Love!! (NGLJ)

- Normal mode. Use the original numbered markers and the two labels from the status screen. Appearance starts at 0x120844 and stamina at 0x120848, one byte per player. All start at 120. The first player reached 220 appearance and the fourth fell to 100 appearance and 115 stamina.
- Four runs, 5 title, 153 live and 282 excluded. Compared VI 1796 and 13947 on the status screen. Checked the bars at 255. The game also shows the same stats on a later visit to this screen. Repeated the opening with its original CI4 static at 0x2d3dc0 under the CI8 logo. Both VI 1732 and 1796 match the combined digest. The other 73 opening-run samples stayed off.

## Last Legion UX (NLLJ)

The opening animation provides a transparent mark and the static title supplies two brushed metal tiles. All 22 tiles matched at VI 550, 600 and 650.

- First story arena. Use the original paired gauge clip edges at 0x323ca8 and 0x3241f8 and the exact pointer for one of nine targeting frames. The top edge moved from 384 through 372 to 312. The enemy bar stayed full in this run.
- Three runs, 6 title, 35 live, 2 paused and 60 excluded. Compared VI 829 and 9021. Also checked both gauges full.

## PD Ultraman Battle Collection 64 (NUBJ)

- The capsule shop displays six digits and the yellow U glyph. Follow the balance at 0xbab30 through three 500 U purchases from 002000 to 000500. The title and machine use 16-bit colour without the low alpha bit. The shop page uses the center three tiles from six rows.
- Four PC runs, 16 title, 27 live and 333 excluded, including capsule openings and corridor visits. Compared VI 552 and 16251. Checked 888888 separately. The revised opening crops to columns 20-299 and rows 0-181, above the copyright line, to fill the page.

NSSJ Super Robot Spirits (debug). Two resident title layers. 64 Mode opening R-1 vs Daitarn 3 only, gated on both name textures. Two opposing HUD clip edges followed damage, KO and round reset. Six PC runs, 130 title/menu, 52 live, 2 held on Start, 53 excluded. NSSJ-compare.jpg uses VIs 1341 and 4233. Repeated 64 Mode with twelve hillside tiles, the three frame strips and two timer texture addresses at 0x2609b4 and 0x260ad4. The 24 clock comparisons included 40 to 60 on round reset and a hold at 52. The revised run had five title, 24 active, two paused and five excluded samples. Only aligned addresses from the digit table pass.

NS4J Super Robot Taisen 64 (debug). The first bay movement view uses terrain from the 512-wide atlas, two ally sprites, the 59 highlighted squares and the cursor. The bank binds the 13 by 11 area to the matching terrain commands and eight observed water palettes. Three map runs yielded 25 movement views, five title samples and 228 exclusions including name entry, dialogue, movement completion and unit details. Compared VI 930 and 18621, and checked cursor travel to VI 19097.


## Centre Court Tennis (NTSP)

The title uses the stadium above the copyright line, with the ball and eighteen lettering tiles. The court shows points in white and completed games in yellow, in the same order as the pause scoreboard. Both counters use the live values. The pause board is drawn at two different offsets during play.

Six PC runs yielded 11 matching titles, 156 active samples, six paused and 125 excluded, including the demo. The pause board showed 15 to 30 at zero games to one, then zero to 40 at zero games to two. Coverage is limited to that range of completed games and standard point values through 40. Compared VI 1148 and 6752.

## Wonder Project J2 (NJ2J)

The opening island scene retains the Japanese title and J2 lettering in memory. The cabin page enlarges the HP and MP sweeps beneath the porthole. The shapes stay fixed while the game cycles 31 colors per trace. Both palettes are read separately.

Two opening runs showed 20 matching title samples and 138 excluded samples. The cabin run showed 30 matching views with 19 distinct palette states. Compared VI 1398 and 17183. Coverage is limited to the opening cabin.

## Famista 64 (NFSJ)

The opening logo sits above the stands and mound. The game page enlarges the two team marks and runs around the strike, ball and out lamps. Four PC runs yielded nine matching titles, 53 matching batting views and 204 excluded samples including the demo and fielding views. Compared VI 1593 and 8046.

The first inning check covers both sides of the opening matchup. The visitors stayed at zero, the home side scored from zero to four, and strikes, balls and outs each reached two. Higher counts are excluded.

## Robot Poncots 64 (NR7J)

The title uses the opening cloud tiles, sea texture and three layers of lettering. The lab shows the active partner strip and gauge above the consoles. The player follows the selected walking texture and the horizontal texture coordinate of its first vertex. Both power readings stayed at 999, so the profile admits only that value and the observed partner strip.

Four PC runs gave 26 matching titles and 25 lab samples across four player textures. The other 400 samples included the menu and story scenes. Compared VI 3109 and 21904, including the second frame of the left walk.

## Chou Kuukan Nighter Pro Yakyuu King (NPKJ)

The title combines the forty logo tiles with twelve club badges and the stadium light texture. The play page reads the inning, side and runs from four consecutive bytes at 0x379190. The second half label and dash are IA8. The numerals and first half label use I4.

Six PC runs gave 14 matching title samples and 89 scoreboard samples. The stadium and matchup checks kept the alternate clubs off the page. The opening matchup includes the stadium introduction and the pause menu. Only innings one and two, zero visiting runs and zero or one home run were verified. Compared VI 683 and 17840.

## Chou Kuukan Nighter Pro Yakyuu King 2 (NP2J)

The title overlays the four indexed tiles of the numeral on the direct color logo. The field uses the grass texture and base diagram behind the three rows of count lamps. Strikes and balls occupy separate parts of 0x1a1b36. Outs occupy the upper bits of the next byte. The page admits the recorded packed values through the top of the third inning.

Three PC runs gave three matching titles, 62 active counts and 62 excluded samples including two third-out transitions. Compared VI 557 and 15701. At the second frame the game and page show two strikes, one ball and one out.

## J.League Dynamite Soccer 64 (NDSJ)

The title reads the 256-pixel lineup and rearranges the logo strips from two indexed sheets with a 1024-byte row stride. A palette check excludes the fade. The timer uses the original dot-matrix tiles over the pitch diagram and turf. The clock reads minutes and seconds separately for the five-minute setting. The minute word becomes negative when regulation time expires.

Four PC runs gave five matching titles, 247 clock samples including pauses and 44 excluded samples including the black transition, added time and the formation menu. Compared VI 669 and 21923 at 0:12. Near the minute and second boundaries the live counter can advance before the displayed frame.

## J.League Eleven Beat 1997 (NJEJ)

The original title mark sits over the sky texture. The game page uses the goal net and both club flags with the score and timer glyphs. The displayed clock at 0xf7b04 counts 30 ticks per second. A second counter at 0xf7b00 diverges after stoppages. Score checks at 0xea6a4 and 0xea6a5 cover the opening fixture, zero on the left and zero to two on the right.

Three PC runs gave three matching titles and 65 match samples. The two goal replays changed the artwork and were excluded along with 40 samples outside play. Compared VI 632 and 23182 at 0–2 and 1:02.

## Eikou no Saint Andrews (NSTJ)

The opening scene uses twelve rows of ten 64 by 32 tiles. The page crops the scene just below the crest. The first hole uses eight map tiles and the selected golfer portrait. The shot counter advances before the ball lands, so the page reads the displayed shot and remaining distance together at 0x11c324 and 0x11c338. The last reading persists during flight.

Five PC runs gave 26 matching titles and 259 course samples. The other 36 samples included player selection. Verified the first eight shots, including 441Y, 319Y, 196Y, 97Y, 81F, 37F, 34F and 4F. Compared VI 251 and 4711, with a second distance check at 7008.

## 64 Hanafuda Tenshi no Yakusoku (NHFJ)

The brick tile backs three indexed layers of the title. The play page reads only the eight player slots starting at 0xc1a1c, keeping the order and omitting zero slots as cards move onto the table. The deck has 48 images and one shared palette. A deal state check excludes cards that are already assigned but still face down.

Three PC runs gave 14 matching titles and 72 hands, covering one to eight cards. Checked the order against the face-up player textures. The remaining 145 samples included dialogue, incomplete deals, empty hands and results. Compared VI 452 and 5658.

## 64 Oozumou 2 (NO2J)

The title combines the indexed strips, red 2 and waves. The bout uses two 100-unit bars. Their widths come from opposite ends of the two texture rectangles. Each bar also uses its current palette. The label and spectators come from the same arena.

Of 44 PC samples, eight showed the title and 15 the gauges, including the pause overlay. Checked 87 on the right and 74 then 58 on the left. The page drops when a different command layout replaces the pair or only one bar remains.

## 64 Oozumou (NOSJ)

The title uses the complete picture. During a grapple, two floats measure strain from zero to 40. The page shows how much of each 100-unit bar remains. The original three-part label and six spectators come from the arena. The result still contains the final strain, so a depleted bar closes the page.

Of 64 PC samples, three showed the title and 14 the grapple. Checked both sides taking damage and recovering, including 62 and 71 remaining together. Seven depleted samples and 40 other samples stayed out.

## 64 Trump Collection (NTCJ)

The garden title leads into a four-seat scoreboard for the 24-card memory game. The timer must agree with its display copy. The active seat gets a gold frame and each portrait keeps its own score. The game stores its images upside down.

Of 92 PC samples, three showed the title, 20 stayed outside play and 69 showed the round. Compared all 69 against the drawn timer digits, four point totals and foreground player. All four seats took a turn. The two scores on the right reached four and two.

## AI Shougi 3 (NS3J)

The opening logo appears over its stone background. The enlarged board follows the circular list of 99 sprite slots at 0xe406c with its next slot at 0xefbb0. The computer also uses the logical board to evaluate trial moves, so that array can disagree with the display. Reading backwards skips the hands and takes the squares in reverse drawing order. A complete frame has forty pieces including both hands. Both kings must be on the board.

In three PC runs the reader found 8 matching titles and 158 boards. It held 33 transitional positions and excluded 70 other samples including the editor. Checked pawn advances, a bishop capture, drops and promotions in a computer match through VI 23782. At VI 6758 the displayed board has 40 pieces while the search array has 41. Compared VI 426 and 3912.

## Bakushou Jinsei 64 (NBJJ)

The board with a 30,000 G goal has four balances at 52-byte intervals from 0x1a209c. The current player at 0x1a207e runs from zero to three. The money strips use the two ends of the original counter, skipping the digits the game replaces.

PC checks covered 109 board samples and 47 others including setup and changes to the background. Starting at 5,000 G each, purchases cost 860, 245 and 230 G. Player four then paid player three 11 G. The balances were 4,140, 4,755, 4,781 and 4,989 G when the turn returned to player one. The title is unchanged.

## Bass Rush (NVBJ)

The fishing clock reads seconds at 0x1c84a4 during the 06:00 to 18:00 session in 12-degree water. The lake shore, lure and clock digits come from the cartridge. The lure decorates the clock and does not track equipment.

Three PC runs gave 15 matching titles, 64 fishing samples and five paused samples. Compared the clock with the HUD from 06:00 through 06:23, including casting, retrieving and returning to the boat. One sample preceded the HUD and one changed a minute before the HUD refreshed. Compared VI 9215 at 06:13. The other 109 samples stayed out.

## Derby Stallion 64 (NDAJ)

The title layers the logo over the clouds and pasture. The stallion page enlarges the photograph and distance line for two entries. Each has a different field, horse and placement of the distance commands. All ten positions in the line must agree with that pair.

Four PC runs gave eight matching titles, 20 matching selections and 280 other samples. Both ranges appeared again after leaving the list and selecting a different entry. Compared VI 469 and 3743.

## Hamster Monogatari 64 (NHSJ)

The forest title includes the six hamsters. In the cage, the map shows the pet and hand positions relative to the food and water. The hamster is a fixed marker for position, independent of the pose. The hand moves from the first to the last drawing command as it comes forward, moving the pet from last to middle. Coordinates are quarter pixels relative to the screen, with the cage starting near (22,24).

Five consecutive PC segments gave one title, 60 excluded samples and 45 matching cage samples. The hand was behind in 35 and in front in ten. The bank check includes the bedding, right edge, bottle, bowl and both markers.

## Heiwa Pachinko World 64 (NHPJ)

The title uses the two facing machines. The hall menu enlarges the date, clock and balance on the blue menu surface. It covers the first Tuesday in April with the starting balance, from ten through noon on the hour. The time preview has a different display command.

Four PC runs gave ten matching titles, 12 matching hall menus and 122 other samples. The clock agreed with the hour digits before and after advancing twice. Compared VI 685 and 3911.

## Ide Yosuke no Mahjong Juku (NIMJ)

The title retains the sky and hill. In a match the blue tray, tile faces and counter come from the game's own three palettes and textures. Only the player's visible bottom rack is read, from 0xb527d through 0xb528a. A value of 255 in the last position means there is no separate draw.

Three PC runs gave 30, 55 and 50 accepted samples. Each rack matched all 13 or 14 tile commands and the remaining count at 0xb526b matched both displayed digits, from 68 down to 27. The initial 69 is excluded because the deal can be in memory before the rack appears. Only the two observed table variants are enabled.

## Itoi Shigesato no Bass Tsuri No. 1 Kettei Ban! (NIBJ)

The original three lines sit between the seven figures from the underwater introduction. The water and figures are read from the cartridge, with the figures turned upright. The clubhouse page follows the four equipment cards. The last tile identifies the visible card even if the script has advanced to the next item. A partially visible card has a different final tile.

Three PC runs gave eight matching titles, 16 complete equipment cards and 146 other samples. Verified the displayed texture for all four cards. Compared VI 911 and 5781.

## J.League Tactics Soccer (NSJJ, both revisions)

The title uses the flags and players. In the clubhouse the training calendar reads the month, week, weekday and weather from both display lists. The two dates must agree. A new week, an unknown weather tile or a room change can hide the page until the commands settle. The revised cartridge moves the club photo and display lists separately.

PC training runs admitted 16 of 26 samples on the original and eight of 30 on the revision, all with matching art. Checked the weekday changes from Monday through Thursday. The page covers the clubhouse, not matches or club selection.

## Human Grand Prix (NHGJ)

The Japanese cartridge has a single compressed title picture. The Melbourne map uses the first driver's car and the other 21 positions at 1,208-byte intervals. The race must have started. The course texture changes on retirement even though the race pointer stays set.

Two PC runs gave 18 race samples, seven pauses and 150 other samples. Checked the start, resume, second pause and exit to the results. Compared VI 462 and 10137.

## Hybrid Heaven (NHYJ)

Creature Battle reads the two fighters at 0x1bf2cc and 0x1bf668. Both the title tiles in memory and the battle graphics match the US pictures. The title tiles moved by 0x3140 and the fighter data by 0x3290.

PC checks gave 44 matching title samples, 52 battle samples and 60 samples outside the battle limits, including the tunnel. Player health fell from 100 to 93. A second run showed both power meters rising from 0 to 48. Compared VI 3579 and 6852. The meters remain visible during battle help.
