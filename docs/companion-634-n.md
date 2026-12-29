# Second review of the three new pages

The local PC sheet is `build/N618-review2.jpg`. It uses the same six game frames as the first review. These profiles remain in debug assets.

## CPSJ

The first 207 rows of the title JPEG retain the lightning, logo and ball. The page extends the lightning at the top and omits the prompt and copyright. The battle page is unchanged.

## NDCJ

The cartridge banks at 0x604b80, 0x8e8a30 and 0x8c6c80 contain the bridge stage, selection portraits and fight HUD. The name tiles at 0x3aa1a and 0x3aa36 and the stage palette at 0x2a2a8 guard this specific matchup. The HUD moved when selecting another fighter. That run did not admit a play page. Other pairings and stages still need mapping.

At VI 9501 the two life widths were 67 and 110 of 110, with 31 on the clock. The right player's first round tile changed from 0x91 to 0x1eb by VI 7097. The four round slots accept only those observed tiles. The replay and quit runs admitted 25 play frames and held four paused frames. All eight samples after quitting were rejected. The separate width check shows 88 and two full bars.

## NCZJ

The training floor repeats the 64-pixel tile at 0x176738 every 100 world units. Five matrices and their vertex lists give the two corner walls and three straight walls. Only their top faces are projected. The verified snapshot includes the floor, walls and crate texture, and matched all 32 active samples. The two destructible crates use live model submissions and translations. Both models appeared from VI 22194 through 22968 and were absent by VI 23226. The paired picture is VI 28644. The full-health check at VI 22194 also shows both crates.

## Third review of NDCJ

The comparison at `build/N645-review.jpg` supersedes the NDCJ row above. The game moves the clock, names and round marks together through the pointer at 0x20fcd0. The name table at ROM 0x91b2c and selection coordinates at 0xe0ccc supply 20 named fighter slots. The 15 available fighters and random slot were visited on the menu. Other slots use their cartridge coordinates, including shared positions, and were not verified in live fights. Both first-sheet portraits were corrected against the actual selection cursor.

The 36 stage records start at 0x108d94. The 15 distinct nonzero background addresses use tiled images. Each cell has its own palette offset. One blank bank and records with no painted horizon use the record's lighting colours. These are not full 3D stage projections.

The PC reader matched the decoded picture keys on 33 samples from three matchups across the bridge and stadium. Both pauses held, both resume samples returned, and all 16 menu selections were rejected. The new sheet uses VI 6295, 4893 and 7155.
