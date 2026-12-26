#!/usr/bin/env python3
"""Builds app/src/main/assets/rmgnames.tsv, the names RMG and simple64 give a game's in-game saves.

Both run mupen64plus-core standalone, which names a save file after the ROM's entry in its game list
(data/mupen64plus.ini, GPLv2+): by MD5, else by the header's CRC pair when only one entry has it (rom.c open_rom,
ini_search_by_crc), then main.c get_save_filename. Each line: ROM MD5 (lower case), the CRC pair (16 hex digits,
empty when the entry has none), the GoodName.

  python devtools/make-rmgnames.py [RMG's mupen64plus-core/data/mupen64plus.ini]
"""
import os, re, sys

here = os.path.dirname(os.path.abspath(__file__))
ini = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "..", "watch-src", "RMG", "Source", "3rdParty",
                                                         "mupen64plus-core", "data", "mupen64plus.ini")
out = os.path.join(here, "..", "app", "src", "main", "assets", "rmgnames.tsv")

rows, cur = {}, None
for line in open(ini, encoding="utf-8"):
    line = line.strip()
    m = re.match(r"^\[([0-9A-Fa-f]{32})\]$", line)
    if m:
        cur = rows.setdefault(m.group(1).lower(), ["", ""])
    elif cur is not None and line.startswith("CRC="):
        # rom.c reads it with "%X %X%c" and drops anything else.
        m = re.match(r"^CRC=\s*([0-9A-Fa-f]{1,8})\s+([0-9A-Fa-f]{1,8})$", line)
        cur[0] = "%08X%08X" % (int(m.group(1), 16), int(m.group(2), 16)) if m else ""
    elif cur is not None and line.startswith("GoodName="):
        cur[1] = line[len("GoodName="):]
        assert "\t" not in cur[1]
with open(out, "w", encoding="utf-8", newline="\n") as f:
    f.write("# RMG's and simple64's game names by ROM MD5 and header CRC: made by devtools/make-rmgnames.py from mupen64plus-core's mupen64plus.ini (GPLv2+)\n")
    for md5 in sorted(rows):
        if rows[md5][1]:
            f.write("\t".join([md5] + rows[md5]) + "\n")
print(sum(1 for r in rows.values() if r[1]), "games ->", out)
