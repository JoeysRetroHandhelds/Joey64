# Companion pages during loads

After a complete reading, keep the scene at full brightness through missing readings. Only an explicit pause rule or the emulator's pause dims it. Separate known films, dialogue, replays and other interruptions into `holdWhen`. An explicit title takes priority, then pause, then a bright hold. Values can stay unchanged until the next complete reading. A new reading can replace it immediately. A positive title signal still selects the title. If the window changes, the replacement can reuse the last scene without keeping a reference to the previous window.

A state request or timeline jump discards the previous scene and blanks the view. Wait up to three seconds for the new scene and its location. A known title can appear directly. At timeout a valid fallback can appear, or the title if there is no reading. The interval starts on the panel, so initial artwork preparation can take longer. A fresh start begins with the title.

## Portrait startup

Player one's built-in controls, saved controller or unassigned controller taking the phone's built-in slot can start the page without pressing a button. A touch keeps it closed through rotation and controller changes until player one presses again. A controller joining while the touch buttons are up must first hide them with input. The control lookup never claims a player or dismisses a controller card.

For a single upright window with the setting on and a pad present, game preparation checks the normalized cartridge SHA-256 on the file worker before reserving the top edge. This adds a streaming read for candidate games. The page still checks the bytes it actually uses. The rendered picture starts at the reserved edge while artwork loads. Off, no controller, a second display, a room or an unsupported copy leaves the picture where it was. Held save previews never publish a game edge. A timeline change keeps the panel black until the new scene can be read, with the existing bounded timeout.

The 0.3.0 portrait gate required gameplay input even on a supported cartridge. The US NDYE revision 0 matches the released profile. Its title has no live row, the hub is kind 5 (PC island r01421), and a race uses kind 0 (PC lake r01343). The ROM and geometry checks are independent. PC tests used the release display math and Kotlin rules, without Android window or controller hardware.

| Upright window | 4:3 or flat title | 16:9 game |
|---|---:|---:|
| 1080 x 2400 | 1080 x 1590 | 1080 x 1792 |
| 1440 x 1560 | 1440 x 480 | 1440 x 750 |

The table gives page space before navigation and camera insets. A wide game can still send a flat menu. A square or landscape window, Stretch, visible touch controls or another display prevents this layout.

## Local checks

* Harvest Moon 64 US, PC. Both shoulders rotate the view in scene 8 for 90 VI. Quick successive presses also kept the same file. The farmhouse TV showed the forecast in scene 18 from VI 887 through 1766. Closing it returned to scene 1 with file 161, 09:07, 100 stamina and 300 gold unchanged. The old three second timeout expired because only scene 1 passed the play range. Start reached scene 35 via 7 and 20.
* The interaction test uses the first twenty games in the December 27 moments review plus Earthworm Jim. It combines profile boundary checks with recorded PC readings. Examples include Kart battle2 r01320, GoldenEye geseq r01650 and gemturn r00837, DK dkmaps r02009, Diddy lake r01911, Tennis court r00480, Cruis'n cuplay r00510 and Racer podmenu r01083. Some checks use only the fields that select the rule. These are not twenty full playthroughs. Other games can still dim during a movie if it shares a pause signal.

* The US Banjo-Kazooie PC replay started at the lair door. Map 105 was playable through VI 280. Transition and pending flags stopped valid readings for VI 281 through 607, about 5.45 seconds. Mode fell from 3 to 2 at 338, the map changed to 2 at 357 and mode returned to 3 at 429. No title signal occurred. The previous three-second expiry selected the title during this gap.
* Separate pauses in maps 105 and 2 held mode 4 for 454 and 483 VI. Neither signalled title. The PC play did not reproduce a pause-only title. A window recreated during pause used to lose the scene.
* The PC runner checked fresh starts and loads at VI 30 and 250. Super Mario 64 started with level 1 and both loads restored level 16. Banjo-Kazooie started in the opening sequence and both loads restored map 105. Unit tests simulate an incomplete location before a valid one, a second load, a missing reading, a positive title, and ten-minute gaps for NBKE, NSME, NDOE, NFXE and NKIE.
* The isolated dual-screen debug check used the dev state loader at VI 30. A temporary log recorded actual draws and the dev launch supplied the pending flag. Display 1 went from black to map 105 in 100 ms and from black to level 16 in 93 ms. Neither showed a title or fallback in between. Initial cartridge preparation took about 4.2 and 8.2 seconds respectively. These are panel timings on the lab device, not timings from tapping Continue.
* All 30 US Paper Mario fight snapshots sampled in mode 8 had the lock bit set. The old pause rule won over the allowed battle mode. All fields passed their bounds, with location 12, HP 20/20, FP 20/20 and 116 coins. Only apply the overworld lock rule in mode 4 so a battle can supply a normal page even after a state jump. Keep the menu and pause rules.

## Limits of title detection

In this 301-profile checkout, 140 have a pause rule. The following 151 have neither an explicit title rule nor a resident title definition. A missing reading alone cannot distinguish a return to the title from a pause or loading screen. In these profiles a return without a signal can keep the last page until a positive reading or reset. Initial boot still shows the title. This is a metadata audit, not a playthrough of every title.

N2PE N2VE N3PE N8IE N8WE N9FE N9HE NA2J NACE NAGE NAHE NAIE
NAME NARE NASE NAYE NB2E NBAE NBEE NBHE NBIE NBPE NBWE NCBE
NCFE NCKE NCLE NCOE NCRE NCTE NCWE NCXJ ND4E NDKE NDME NDNE
NDUE NDYE NEAE NELE NENE NETE NFBE NFFE NFGE NFHE NFOE NFWE
NFXE NGCE NGEE NGME NGUJ NGVE NGXE NH5E NH9E NHAJ NHCE NHGE
NHLE NHME NHNE NHOE NHTE NICE NJME NJOE NJPE NK2E NKAE NKIE
NKKE NLCE NLGE NLRE NM3E NM6E NMGE NMKE NMLE NMOE NMVE NNAE
NNBE NNCE NNLE NNSE NO7E NOFE NOHE NP3E NP9E NPNE NPQE NPUE
NPWE NPXE NQ8E NQ9E NQBE NQCE NQKE NR3E NR6E NRCE NRGE NRIE
NROE NRPE NRUE NRWE NRXE NSCE NSDE NSGE NSLE NSOE NSPE NSVE
NSXE NSYE NSZE NT2E NTFE NTJE NTKE NTME NTQE NTTE NTUE NV8E
NVGE NW2E NW8E NWDE NWGE NWLE NWME NWOE NWPE NWQE NWTE NWVE
NWZE NX2E NX3E NXFE NXOE NY2E NZOE
