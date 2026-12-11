#!/usr/bin/env python3
"""Builds app/src/main/assets/savetypes.tsv: the save type the core gives each game when Settings › Emulation › Save type
is Automatic, so the row can say what Automatic picks and why (approved savetype mockup, 2026-12-11).

It mirrors the core's choice (mupen64plus-core/src/main/rom.c, open_rom): the ROM list by MD5, then by the header's
CRC pair (the last entry with that pair, as the core's prepended lists find it); an entry with no SaveType takes its
RefMD5's, else EEPROM 4 Kbit. A ROM the list doesn't know: the homebrew header's save type when its cartridge ID is "ED",
else its game ID's type (rom_savetype_from_game_id), else EEPROM 4 Kbit. The list is the one the core builds in
(custom/mupen64plus-core/main/mupen64plus.ini.h, GPLv2+), not data/mupen64plus.ini, which differs.

Lines:  m TAB md5 TAB type        (lower-case MD5 of the .z64-order bytes, as the library keys games)
        c TAB CRC1-CRC2 TAB type  (upper-case hex, as LibraryGame.headerKey starts)
        i TAB ID TAB type TAB name   (3-character game ID; the name says which game the ID belongs to)
Types: 4k, 16k, sram, flash, none; 'rule' for the IDs rom.c decides by region and revision. Game IDs and names: ares (mia/medium/nintendo-64.cpp, ISC license), the same
table the core's lists come from; IDs with no cartridge save are left out (the core gives them 4 Kbit, the default).

  python devtools/make-savetypedb.py [path/to/joey64-core] [path/to/ares]
"""
import os, re, sys

here = os.path.dirname(os.path.abspath(__file__))
core = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "..", "joey64-core")
ares = sys.argv[2] if len(sys.argv) > 2 else os.path.join(here, "..", "..", "ares")
out = os.path.join(here, "..", "app", "src", "main", "assets", "savetypes.tsv")

h = open(os.path.join(core, "custom", "mupen64plus-core", "main", "mupen64plus.ini.h"), encoding="latin-1").read()
text = "".join(re.findall(r'^"(.*)"\s*$', h, re.M)).replace("\\n", "\n").replace('\\"', '"').replace("\\\\", "\\")
MAP = {"Eeprom 4KB": "4k", "Eeprom 16KB": "16k", "SRAM": "sram", "Flash RAM": "flash", "Controller Pack": "none", "None": "none"}
db, order, cur = {}, [], None
for line in text.split("\n"):
    line = line.strip()
    m = re.match(r"^\[([0-9A-Fa-f]{32})\]$", line)
    if m:
        cur = m.group(1).lower(); db[cur] = {}; order.append(cur)
    elif cur and "=" in line and not line.startswith(";"):
        k, v = line.split("=", 1); db[cur][k.strip()] = v.strip()


def save(md5):
    e = db[md5]
    if "SaveType" in e:
        return MAP[e["SaveType"]]
    ref = db.get(e.get("RefMD5", "").lower())
    return MAP[ref["SaveType"]] if ref and "SaveType" in ref else "4k"


crc = {}
for md5 in order:  # a later entry wins, as the core's prepended lists find it first
    c = db[md5].get("CRC")
    if c and len(c.split()) == 2:
        crc["-".join(x.upper().zfill(8) for x in c.split())] = md5

src = open(os.path.join(ares, "mia", "medium", "nintendo-64.cpp"), encoding="latin-1").read()
ids = {}
for m in re.finditer(r'^\s*if\(id == "(\w{3})"\)\s*\{([^}]*)\}\s*//\s*(.*)$', src, re.M):
    b = m.group(2)
    t = "4k" if "eeprom = 512" in b else "16k" if "eeprom = 2_KiB" in b else "sram" if "sram" in b else "flash" if "flash" in b else None
    name = re.sub(r"\s*\[.*?\]", "", m.group(3)).strip()
    if t:
        ids[m.group(1)] = (t, name)
# rom.c keeps ares' per-region cases in code (NK4, ND3, ND4, N3H): written as "rule", SaveTypes.kt applies rom.c's rules.
RULES = {"NK4": "Kirby 64: The Crystal Shards", "ND3": "Akumajou Dracula Mokushiroku", "ND4": "Akumajou Dracula Mokushiroku Gaiden",
         "N3H": "Ganbare! Nippon! Olympics 2000"}
rc = open(os.path.join(core, "mupen64plus-core", "src", "main", "rom.c"), encoding="latin-1").read()
def lst(n): return re.findall(r'"(\w{3})"', re.search(n + r"\[\] = \{(.*?)\};", rc, re.S).group(1))
corelist = {**{i: "16k" for i in lst("kGameIdEeprom16K")}, **{i: "sram" for i in lst("kGameIdSram")}, **{i: "flash" for i in lst("kGameIdFlash")}}
for i, (t, n) in list(ids.items()):  # the core's own lists decide the type; ares only adds 4 Kbit IDs and names
    if i in corelist:
        ids[i] = (corelist[i], n)
    elif t != "4k":
        ids[i] = ("4k", n)  # not in the core's lists: the core gives it the default
# ares writes these two as blocks (a Rumble Pak case each), always EEPROM 4 Kbit: the core's default, named for the row's line.
ids.setdefault("NSM", ("4k", "Super Mario 64")); ids.setdefault("NWR", ("4k", "Wave Race 64"))
for i, n in RULES.items():
    ids[i] = ("rule", ids.get(i, (None, n))[1])
with open(out, "w", encoding="utf-8", newline="\n") as f:
    f.write("# Built by devtools/make-savetypedb.py from the core's built-in ROM list and ares' game IDs. Don't edit by hand.\n")
    for md5 in sorted(db):
        f.write(f"m\t{md5}\t{save(md5)}\n")
    for k in sorted(crc):
        f.write(f"c\t{k}\t{save(crc[k])}\n")
    for i in sorted(ids):
        f.write(f"i\t{i}\t{ids[i][0]}\t{ids[i][1]}\n")
print(len(db), "MD5s,", len(crc), "CRC pairs,", len(ids), "game IDs ->", out)
