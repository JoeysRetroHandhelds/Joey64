# Exact cartridge copies

The cartridge code chooses the file. The SHA-256 of the complete big-endian cartridge selects the drawing and reads. A different code needs its own file and entry in companion-whole.tsv.

For a second digest with the same code, put the lowercase digest in the optional copies object. Its value is an array of triples [path, original, replacement]. Each path starts at the base page and uses slash-separated keys and zero-based array indices. Only replace number or string leaves. Both the original value and replacement type are checked. Patches never stack. Recheck the alternate on edits to the base drawing, fields or banks.

## NDYE USA revision 1

Matched the 48 play and 11 title art blocks by content and the relocated reads by code. Verified the title and menu transition, race and hub with the PC core. At VI 5720 the paused race held 1605 ticks (26.75 s), eighth of eight, lap one of three, two bananas. It resumed at 5885. The hub at VI 7412 had one racer and zero balloons. The intervening movie was excluded. The RP5 showed the title page on portrait startup and restored it after touch controls.

## CZLE USA revisions 1 and 2

All 70 banks including the title matched the original data. The font moved to another archive entry in revision 2. Offsets used by the optional instrument layer are also selected per copy. Compared the save reads in decompressed code and located the player record in play. The shift for the save is 0x1c0 and 0x6b0 respectively. The running scene shifts by 0x1c0 and 0x8c0.

PC verification covered title, file list, file confirmation, normal movement, pause map and resume in scene 52. The temporary lab save used the same character with the intro cleared and a distinctive 17 rupees. Both HUDs and the page read 17 and three full hearts. A separate intro check held the page during the movie. No saves or diagnostic hooks ship.

## NBKE USA revision 1

Compared archive images and materials, both model blocks and title data by content. Checked relocated game reads in code. PC replay covered title, file select, movie, Spiral Mountain play, pause and resume. Map 1 showed three lives, five full honeycombs and zero notes. Mode changed from 3 to 4 during pause and returned to 3.

## NFXE USA revision 1

All four MIO0 banks matched after decoding. Game reads moved by 0xa190, including the player pointer, with unchanged member offsets. PC replay covered title, menu, mission intro, flight and two pause and resume cycles. In Corneria the shield fell from 255 through 235 to 215 and held there on pause. The HUD showed two lives, three bombs and zero hits.

## NKIE USA revision 2

Checked all eleven fighter labels and the logo, relocated timer image data and swizzle rows by 288 bytes, and verified the three display lists after a three-byte insertion. Compared code references and both HUD name widths. PC replay showed title, selection, Jago against Sabrewulf and pause at 83 seconds. The timer held at tick 10 and Jago at 86 on his second bar from VI 2555 through 2660. At VI 2730 the timer had resumed to 82 and Jago had 74.

## NCUE USA revision 2

Compared all title and dashboard textures and palettes, including the slope with its separate shift. The resident font stayed in place and the course names moved. The full resident art digest matched. PC replay from title through transmission selection showed tenth of ten. The race clock held at 26.73 seconds (27 displayed) from VI 7400 to 7600 in pause and fell to 24.23 by VI 7800.

## NW4E USA revision 1

Checked all title and match banks. The title texture signature stayed at 0x1b21b0, present at VI 699 through 2799 and gone at 3149. PC replay covered title, exhibition setup, fighter selection, match and two pauses. The first held 816 frames (0:27) and spirit 54 and 55, the second held 1400 frames (0:46) and 43 and 61. Match time advanced on each resume.

## NRSE USA revision 1

Matched the title and mission banks, the entire resident briefing and the overlay change from 2 to 1 and 0. PC replay covered game selection, name entry, mission selection and the Mos Eisley flight. The page read three lives and four goals. Pause and panel both changed to 1 at VI 18400 and returned to 0 by VI 19000. The resident digest matched throughout flight.

## NSWE USA revision 2

Compared the cockpit data and decoded both compressed title banks with the app decoder. The title palette and every stripe matched. The resident HUD digest matched at 0xdb2a0. PC replay covered title, name entry, Hoth and three pauses. Scene 3 showed three lives and three challenge points available. The HUD flag changed from 128 to 255 in pause and back to 128 on resume.

## NPOE USA revision 2

Verified the decoded font, both JPEG blocks and the 151-slot portrait series. Slot 124 is the revised Jynx artwork from this cartridge. Matched the battle tag 0x801234b0 in play, team data and the pause menu separately. PC replay from title through Battle Now selected Squirtle (124 HP), Pikachu (115) and Bulbasaur (125). The pre-battle team selector had a zero battle tag. The battle menu held ask 3 and menu 4 from VI 5599 through 7349, then both returned to 1.

## NSMP and NWRP Europe

Super Mario 64 stores the English names separately from the one-bit dialog atlas. Checked all 24 course labels and 90 star titles against the US labels and compared the castle and logo renders in the JVM. Both pixel arrays returned the same hashes as the US renders. PC replay from title and language settings through file selection reached the castle grounds with four lives and zero stars. The pause flag went from 0 to 2 and back twice. The page uses English text for this multilingual copy.

Wave Race 64 retained the same rider labels, HUD images and title pixels. PC replay covered title, selection, warm-up, the first championship round at Sunny Beach and pause. All four riders had zero points. The active flag changed to 0 at pause and returned to 3 in play.

## NFUP, NGEP and NZLP Europe

Conker's Bad Fur Day matched every source bank. Compared both address shifts against code. From power-on through new game, the intro had film 256. In play on level 41 the flag cleared with three lives, three health and no cash. Pause set the pause flag and resume cleared it.

GoldenEye matched all referenced text, including three recompressed banks. The European clock counts 50 ticks per second. The player weapon, magazine and reserve fields move eight bytes within the structure. The Dam replay had 7 and 93 rounds. Opening the watch stopped the clock, closing it resumed it, then switching to unarmed returned the seven rounds to reserve. A second watch pause held at 2073 ticks.

Ocarina of Time revision 1 uses save fields 0x21c0 earlier and scene fields 0x1f80 earlier. Verified the item series, the HUD, the English card in each three-language group, the title and instrument sources. The same temporary lab character reached scene 52 at 48/48 and 17 rupees. The pause map and return to play were repeated.

## Combined check

The 16 reported cartridge MD5s each resolve to a page via their exact whole-cartridge SHA-256. This set represents 1,252 plays in the report. The PC sheet shows the game screens. The numbers beside them come from the live field reads. Hardware verification was limited to Diddy Kong Racing.

## Separate caption banks

Banjo's compressed world names and Stadium's two name lists move separately from their graphics. Ran the app's PageCopies.select and PageCaptions.prepare on each original and revision in the PC JVM. All 103 map labels, 151 species names and 165 move names decoded identically. The test suite also checks selection of their new offsets.

## Remaining US retail revisions

The local cartridge catalog yielded another 33 US releases in 30 existing page files. All 33 resolve by full ROM digest. Rechecking that catalog against the page files found no remaining unmatched retail revisions. This excludes previews, prototypes and rereleases for other consoles.

| US release | Cartridge codes |
| --- | --- |
| Original | NWRE NPDE NBCE NBIE NRWE NSYE NT2E NTFE NWLE |
| Revision 1 | NCUE NKIE NPOE NSWE N9ME NAYE NCTE ND3E NDME NISE NMKE NMXE NOBE NREE NSFE NSVE NTHE NTME NTUE NWGE NWNE |
| Revision 2 | ND3E NMKE NTUE |

Replayed each release from power-on on PC. The sheet pairs game screens with live field readings. Coverage follows the existing drawings and mode checks. Examples include the default Alaron in Aidyn, Simian Acres in Blast Corps, and the first trial in Rage Wars. Rage Wars uses the original field addresses and image bytes, so its alternate digest has an empty change list.

All 27 Excitebike routes matched after decoding. Four need an additional archive block. Wayne Gretzky reads its menu and rink positions from the selected bank. World Tour reads five HUD commands and uses the colon as the anchor for the reverse digit sequence. Its Exhibition clock stayed at 0:23 during pause.

Ogre Battle moved the practice map, its six strongholds and the title graphics by 32 bytes. All four practice artwork ranges matched. The first campaign battle has eight strongholds with different coordinates, so the practice map remains hidden there. Mischief Makers reached stage 1-1 with 30 red gems.
