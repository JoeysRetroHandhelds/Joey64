# European cartridge checks, chat M

One-based positions within the Europe even list, using the first occurrence of each code for ownership. Each PC replay uses a big-endian cartridge matched by full SHA-256. Verification includes a wrong-digest rejection and decoding through the app code.

| Row | Code | PC checks |
| --- | --- | --- |
| 70 | NBAP | Compared both palettes and five gameplay banks. Recovered the NBA Pro 98 mark at 0xb8c820. Chicago and Utah, team pair 0x100c in all three slots, clock 2:44 to 2:13, then pause. |
| 71 | NWZP | All 36 banks matched. Checked ten player records and both pointers in San Antonio versus New York. The quarter began at 3000 PAL ticks. At 2853 the display read 2:51, so convert by 12/10 before the existing 20-tick clock. San Antonio scored two. |
| 72 | NQ8P | Denver and St Louis palette keys both resolved. The first quarter clock went from 5:00 to 4:35, first and ten to second and thirteen. Checked the two score pointers and paused at 0 to 0. |
| 73 | N9HP | All 53 compressed banks matched. Washington versus Detroit, first period clock from 10:00 to 9:08 and pause, both club pointers and header checks unchanged. |
| 75 | NH5P | Downhill, phase 6 and pause confirmed at +0x320. Both packed art groups match in full at +0x440. |
| 74 | NH9P | Washington at Detroit, 0–0 in period 1, pause and resume, clock from 600 to 544. Score bytes moved +0x58 and other fields +0x40. Matched rink graphics and team banks. |
| 77 | NHNP | Matched rink, flags and both title panels. Teams 4 and 9, roster pointers +0x7a00, period and digits +0x6c30. Timer matched floating-point seconds from 9:56 to 9:30. |
| 76 | NCEP | Flight HUD matched 1178 guns and 38 rockets, mission map on and off. Both live art blocks match at +0x3c00. All 40 title tiles, palette and three indicators matched, with palette at 0x3d8040. |
| 78 | NEAP | Quick Game, first hole, both map planes match the 41 by 145 green and mask. Verified all 72 packed hole maps, new European logo, grass, clouds, trees and digits. |
| 79 | NYPP | Alphaville opening route only. Verified all 20 title tiles and 48 live chunks. Six stops, 84 to 9 seconds, 0 to 400 points, papers 12 to 8 to 18. Five distinct bike positions landed on the road after rotating its tile and mapping ten units per texel. Same layout and wording. |
| 80 | NPDP | Matched all 120 mission labels, 40 font glyphs and title. Solo mission stage and selection 48, difficulty 0, live objective pointer, weapon 3 with 8 of 8 and 72 spare. |
| 81 | NPNP | Time Zone 2D easy, mode 96, scene 26, checked grid and row 5 cursor moving left then swapping cyan and red. Matched tile and number banks, decoded PAL title from its own BFF2 packet. |
| 82, 83 | NPOP | Both revisions, mode 32 Poké Cup. Verified 151 names and portraits including the changed Jynx image, 165 move labels, title, digits, and 126/126 Charmander in battle. Quit dialog 3 and 4 at 0x285188 and 0x285358 respectively. |
| 84 | NP3P | Matched 251 portraits, names and moves, title and five Yay0 banks. Poké Cup active pointer 0x801453c8, Alakazam 136/136, first move PP 20 to 19. Quit prompt 4 and 8 cleared on return. |
| 85 | NQKP | Slipgate Complex. Health 100, shells 25 to 23 to 19 on firing, five secrets and 24 enemies. Player fields +0x840, level counters and all 24 banks +0x30. |
| 86 | NRZP | Matched the full track in RAM, both marker sprites and all title banks. Map guard 0x27b418, all 12 distinct car IDs with positions in range. |
| 87 | N2PP | Matched 49 banks including shared palettes at +0x1b0. Hero 1, health 68 to 47, lives 4 to 3. Pause marker 42880 during the menu and zero after resuming. |
| 88 | NY2P | Escaped the jail and saw learn_10 activate after the cutscene, area 5, HP 100, 0 of 2 cages and 0 of 5 Lums. Checked both masks, sprites, title pieces, lettering and ROM text at +0x222. |
| 89 | NRDP | Knokimov versus Rivera only. Verified portraits, names and shared lettering against four snapshots. Checked health, round 1 and PAL timer at 50 ticks per second. Four resident title tiles and three indicators matched. |
| 90 | NROP | Thrash 11/11 and all distinct ranks. Matched names and Player 1 against ROM, all road textures, letters, numbers and 40 title pieces. Big Game with 10 riders stays out. |
| 94 | NSFP | Course zero, both grid constants and all eight car positions and ranks verified at +0xd0. Matched track pixels and palette in the 320145-byte European packet, other banks match in full. |
| 93 | NR2P | Course 60456, map 5203, player zero and all eight distinct ranks during the race. Checked shifting positions, repacked fonts, dots, title and 22 routes. One European route starts 16 bytes earlier. |
| 99 | NSVP | Smashing Start zone 1, state 3, active, score and cells zero. Matched the revised US addresses at +0xf0, all ten digits, the orb and both title banks. |
| 96 | NSGP | Empty inventory then item 43 in slot one. Scene and inventory fields +0xde0, directory matched cartridge at 0x21e120. Three live chunks, 71 pictures and all four title pieces matched. |
| 97 | NSGX | French replay of the multilingual cartridge. Checked empty inventory, item 43 in the first slot, directory at 0x2663c8, all 71 pictures, and title pieces and palettes in the 0x13786c bank. |
| 98 | NCYP | Solo Eric. Matched 59 title tiles, six palettes and both indicators. All 22 live chunks and 42 decoded pictures checked during the quiz. Signed score fell to -500, pause flag 1 then 0 at question two. |
