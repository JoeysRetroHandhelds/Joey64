# Exact cartridge copies

The cartridge code chooses the file. The SHA-256 of the complete big-endian cartridge selects the drawing and reads. A different code needs its own file and entry in companion-whole.tsv.

For a second digest with the same code, put the lowercase digest in the optional copies object. Its value is an array of triples [path, original, replacement]. Each path starts at the base page and uses slash-separated keys and zero-based array indices. Only replace number or string leaves. Both the original value and replacement type are checked. Patches never stack. Recheck the alternate on edits to the base drawing, fields or banks.

## NDYE USA revision 1

Matched the 48 play and 11 title art blocks by content and the relocated reads by code. Verified the title and menu transition, race and hub with the PC core. At VI 5720 the paused race held 1605 ticks (26.75 s), eighth of eight, lap one of three, two bananas. It resumed at 5885. The hub at VI 7412 had one racer and zero balloons. The intervening movie was excluded. The RP5 showed the title page on portrait startup and restored it after touch controls.
