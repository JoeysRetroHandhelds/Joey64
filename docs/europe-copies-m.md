# European cartridge checks, chat M

One-based positions within the Europe even list, using the first occurrence of each code for ownership. Each PC replay uses a big-endian cartridge matched by full SHA-256. Verification includes a wrong-digest rejection and decoding through the app code.

| Row | Code | PC checks |
| --- | --- | --- |
| 70 | NBAP | Compared both palettes and five gameplay banks. Recovered the NBA Pro 98 mark at 0xb8c820. Chicago and Utah, team pair 0x100c in all three slots, clock 2:44 to 2:13, then pause. |
| 71 | NWZP | All 36 banks matched. Checked ten player records and both pointers in San Antonio versus New York. The quarter began at 3000 PAL ticks. At 2853 the display read 2:51, so convert by 12/10 before the existing 20-tick clock. San Antonio scored two. |
