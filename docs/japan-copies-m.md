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
| 78 | NPWJ | Matched the decoded sky, number bank and logo. Inspected all three aircraft and the alphabet, which differs at one pixel in the letter strip. The glider reached speed 58 and altitude 45.1. Flight mode 131072 and active 1 cleared to zero at the results and replay screens. |

### Copies still under investigation

Each row below was checked against the full local image and replayed on the PC. No digest was added for these candidates. A title match alone cannot validate a game page.

| Rank | Code | What remains |
| --- | --- | --- |
| 68 | NMQJ | The HP and FP fields moved by 0x1c0 and read 10 and 5. The location index stayed zero and the lock read 8193. The western caption offsets and the compressed title cannot be reused. |
| 69 | NM8J | The player pictures moved by 0x55d0. The numeral atlas and title did not match, and the original scene, menu and score reads stayed zero. |
| 70 | NMLJ | No match for the required map pointer. 38 of 58 compressed banks differ, including title fragments. |
| 73 | NALJ | The player pointer moved by −0x2040, two other fields by −0x2470. The initial input path produced invalid player reads. Five VPK banks including title art require a separate check. |
| 74 | NOBJ | The stage and camera references moved by −0xfe0. The campaign and practice map require separate checks of the four live chunks and six strongholds. |
| 76 | NPDJ | Portraits move independently. The font and two more banks did not match and the original stage and player fields did not activate. |
| 77 | NPGJ | Both garden references move by 0x6da80, but the device, letters and numerals differ. The helper read 0xa4b3a4a8 instead of the reference word. Mode 19 appeared, play mode 6 did not. |
| 79 | NPFJ | Photo and level reads moved, but the supposed live flag read 58 and the camera callback was invalid. The existing full-width Latin species lookup and island graphic need a Japanese map. |
| 80 | CP2J | The reference team pointer stayed zero. The 151-name list and moves require the Japanese encoding. Two banks including the portrait source did not match. |
| 81 | NP3J | Four party values appeared without an active battle. Two artwork banks differ and the 251-species text source needs another lookup. |
| 82 | NPBJ | Board and reserve data moved by 0x800. The tested mode stayed zero with color 5 present beyond the known range. The title bank and two memory markers also need a new match. |

The board checks include synthetic valid and mismatched scene rows for every board in the three Mario Party profiles. Live regular board play is confirmed only for CLBJ. NMWJ and NMVJ need follow-up regular board captures. The other replay limits above remain open.
