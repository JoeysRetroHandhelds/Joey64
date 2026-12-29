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
