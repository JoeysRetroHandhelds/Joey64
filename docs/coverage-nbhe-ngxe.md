# Coverage checks for NBHE and NGXE

PC replays on the US whole-cartridge profiles. No save, test input or level override is included in the app.

## Body Harvest

The world word at 47f90 indexes the game's own list of worlds. The controlled object at 52b20 points to the current X, height and Z at offsets 76, 80 and 84 bytes. The old direct read was the on-foot object. Its coordinates stayed at 25216, 32000, 26982 throughout the Comet vehicle run.

The PC harness selected worlds 2 through 5 in temporary memory at launch, then let each run normally. Samples at VI 7000 in the five ride traces follow.

| World | Object | X | Height | Z |
|---|---|---:|---:|---:|
| Greece | 8004dcd0 | -7141 | 640 | -7921 |
| Java | 8004dcd0 | -3455 | 288 | 26728 |
| America | 8004dcd0 | -20205 | 640 | 14836 |
| Siberia | 8004dcd0 | 12484 | 359 | 25246 |
| Comet | 800505c8 | 25150 | 426 | 25556 |

Only use the cropped Greek map when its bank passes the original digest, the world is Greece, the terrain signature agrees and the player is inside the crop. Else use the same survey frame and position marker on a full coordinate grid. No terrain is inferred from unverified bytes.

## Gauntlet Legends

The HUD begins at 133b38, stride 132. The character attributes begin at fd1d8, stride 496. Inventory icons disappear with zero items. The linked item records change order between loads. Neither decides whether a hero exists. Read the first occupied HUD and its matching character. The numeric HP remains visible even when the optional maximum cannot be matched to that hero.

| Sole controller at the tower | HP | Strength | Speed | Magic | Armour | Experience |
|---|---:|---:|---:|---:|---:|---:|
| 1 Wizard | 500 | 80 | 120 | 160 | 90 | 0 |
| 2 Valkyrie | 500 | 130 | 130 | 100 | 130 | 0 |
| 3 Warrior | 500 | 150 | 115 | 90 | 120 | 0 |
| 4 Archer | 500 | 100 | 145 | 100 | 80 | 0 |

The existing field sample had 5967 HP, 5 keys, 2 potions and 352917 experience. A separate replay from the paused tower through the stained-glass exit into combat had 5967 HP, 5 keys, 3 potions and 352856 experience. Experience rose to 352967 and HP fell to 5631. The maximum was 6960 in both inventory orders. The tower, portal area and combat replay and the separate field sample were checked. These are samples, not exhaustive playthroughs.
