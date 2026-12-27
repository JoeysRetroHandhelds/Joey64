#!/usr/bin/env python3
"""Builds app/src/main/assets/pakdb.tsv, the Rumble Pak games for Controls' Auto pak (plan, Phase 4).

Reads the core's game list (joey64-core/mupen64plus-core/data/mupen64plus.ini, GPLv2+). The core
treats every pak as supported unless a line says "No", so the explicit lines are what tell which
pak a game uses: "Rumble=Yes" and "Mempak=Yes". Auto picks:
  - the Controller Pak when the game saves only to one (SaveType=None or Controller Pack) and uses it,
  - else the Rumble Pak when the game says Rumble=Yes,
  - else the Controller Pak (the core's default, as before Controls).
So only the Rumble Pak games are written: one MD5 (lower case, .z64 order, as the library keys
games) per line. RefMD5 entries take what they don't set from the entry they point at.

  python devtools/make-pakdb.py [path/to/mupen64plus.ini]
"""
import os, sys

here = os.path.dirname(os.path.abspath(__file__))
ini = sys.argv[1] if len(sys.argv) > 1 else os.path.join(here, "..", "..", "joey64-core", "mupen64plus-core", "data", "mupen64plus.ini")
out = os.path.join(here, "..", "app", "src", "main", "assets", "pakdb.tsv")

entries, cur = {}, None
for line in open(ini, encoding="utf-8", errors="replace"):
    line = line.strip()
    if line.startswith("[") and line.endswith("]"):
        cur = entries.setdefault(line[1:-1].lower(), {})
    elif cur is not None and "=" in line and not line.startswith(";"):
        k, v = line.split("=", 1)
        cur[k.strip()] = v.strip()

def field(md5, key, depth=0):
    e = entries.get(md5, {})
    if key in e or depth > 4: return e.get(key)
    ref = e.get("RefMD5")
    return field(ref.lower(), key, depth + 1) if ref else None

# Games that save in the cartridge and rumble, but have no Rumble line in the ini: they are on Nintendo64EVER's Rumble Pak
# list (rumble-titles.txt) and the N64 library's rumble routine (osMotorInit and the writes to 0xC000) is in their RAM.
RUMBLE_TOO = ("Pokemon Snap", "Pocket Monsters Snap", "Earthworm Jim 3D", "Penny Racers (U", "Choro Q 64 (")
def rumbles(md5):
    name = field(md5, "GoodName") or ""
    return field(md5, "Rumble") == "Yes" or name.startswith(RUMBLE_TOO)

rumble = []
for md5 in entries:
    pak_saves = field(md5, "SaveType") in ("None", "Controller Pack") and field(md5, "Mempak") == "Yes"
    if not pak_saves and rumbles(md5):
        rumble.append(md5)

# No-Intro copies the ini doesn't list (code audit 4, F-M1: its MD5s are GoodN64 dumps, so Paper Mario (Europe),
# GoldenEye 007 (Japan) (Switch Online), the LodgeNet and Wii VC copies and others got a Controller Pak). A copy in
# assets/boxart/n64-names.tsv gets the Rumble Pak when its short title matches ini copies that all say Rumble=Yes:
# one ini copy without it (Super Mario 64 and Wave Race 64 before Shindou) or saving to a Controller Pak (Top Gear
# Rally, Hybrid Heaven) keeps the title out.
import re
def short(name):
    return re.sub(r"[^a-z0-9]", "", re.split(r" \(| \[", name, maxsplit=1)[0].lower())

titles = {}
for md5 in entries:
    name = field(md5, "GoodName")
    # Only GoodN64's verified dumps ("[!]") judge a title: hacks and iQue copies have no Rumble line at all.
    if not name or "[!]" not in name or "(iQue)" in name: continue
    t = titles.setdefault(short(name), {"rumble": False, "plain": False, "paksave": False})
    pak_saves = field(md5, "SaveType") in ("None", "Controller Pack") and field(md5, "Mempak") == "Yes"
    if pak_saves: t["paksave"] = True
    elif rumbles(md5): t["rumble"] = True
    else: t["plain"] = True

names = os.path.join(here, "..", "app", "src", "main", "assets", "boxart", "n64-names.tsv")
added = 0
for line in open(names, encoding="utf-8"):
    parts = line.rstrip("\n").split("\t")
    if len(parts) < 2 or line.startswith("#"): continue
    md5, name = parts[0].lower(), parts[1]
    if md5 in entries: continue
    t = titles.get(short(name))
    if t and t["rumble"] and not t["plain"] and not t["paksave"]:
        rumble.append(md5); added += 1
print(f"{added} No-Intro copies added by title")

# The Pokemon Stadium games: Auto is the Transfer Pak, their only pak (tpakauto.tsv; the ini marks only Transferpak=Yes).
# The original Nintendo64EVER list names both, but neither uses one: on a Rumble Pak (Odin 2 Portal 2026-11-17, a core
# logging every pak write) Pokemon Stadium (USA) and Stadium 2 (USA) wrote only the Transfer Pak's 0xFE / 0x84 at 0x8000
# through boot, the Game Pak Check and a whole mini-game, never the Rumble Pak's 0x80 or a motor write at 0xC000.
# Japan's titles are shifted: "Pocket Monsters Stadium 2" / No-Intro "Pokemon Stadium 2 (Japan)" is the West's Pokemon
# Stadium, "Kin Gin" the West's Stadium 2, and "Pocket Monsters Stadium" / "Pokemon Stadium (Japan)" the 1998 original,
# which keeps the Controller Pak (not known either way).
def stadium(name):
    if re.match(r"Pokemon Stadium 2? ?\((?!Japan|J\))", name) or re.match(r"(Pocket Monsters|Pokemon) Stadium 2 \((Japan|J)\)", name) \
            or re.match(r"(Pocket Monsters|Pokemon) Stadium Kin Gin \(", name):
        return "transfer"
    return None

transfer_auto = set()
for md5 in entries:
    s = stadium(field(md5, "GoodName") or "")
    if s == "transfer": transfer_auto.add(md5)
for line in open(names, encoding="utf-8"):
    parts = line.rstrip("\n").split("\t")
    if len(parts) < 2 or line.startswith("#"): continue
    md5, s = parts[0].lower(), stadium(parts[1])
    if s == "transfer": transfer_auto.add(md5)
rumble = [m for m in rumble if m not in transfer_auto]
tauto_out = os.path.join(here, "..", "app", "src", "main", "assets", "tpakauto.tsv")
with open(tauto_out, "w", newline="\n") as f:
    f.write("# Games whose Auto pak is the Transfer Pak (Pokemon Stadium): made by devtools/make-pakdb.py\n")
    for md5 in sorted(transfer_auto): f.write(md5 + "\n")
print(f"{len(transfer_auto)} Transfer Pak Auto games -> {tauto_out}")

with open(out, "w", newline="\n") as f:
    f.write("# Rumble Pak games for Auto pak: made by devtools/make-pakdb.py from mupen64plus.ini (GPLv2+)\n")
    for md5 in sorted(rumble): f.write(md5 + "\n")
print(f"{len(rumble)} Rumble Pak games of {len(entries)} -> {out}")

# Controller-Pak-only games (2026-11-16: a game without Rumble Pak support, such as Cruis'n, gets only the Controller
# Pak): games the ini says use the Controller Pak (Mempak=Yes) and not the Rumble Pak, whose title isn't in
# rumble-titles.txt (Nintendo64EVER's Rumble Pak list: the ini misses rumble on Rayman 2, Castlevania, Gex 64...).
# They read any pak as a Controller Pak (Cruis'n USA: "ERROR ACCESSING PAK!" with a Rumble Pak), so a picked Rumble
# Pak becomes the Controller Pak there (PakDb.resolve). No-Intro copies the ini doesn't list join by title as above.
def norm(t):
    return re.sub(r"[^a-z0-9]", "", t.lower())
rumble_titles = {norm(l) for l in open(os.path.join(here, "rumble-titles.txt"), encoding="utf-8")
                 if l.strip() and not l.startswith("#")}
def cp_only(md5):
    name = field(md5, "GoodName") or ""
    # A listed title that starts the name counts too ("Rugrats in Paris" for "Rugrats in Paris - The Movie"): wrongly
    # leaving a game out only keeps the Rumble Pak choice it has today.
    s = short(name)
    return (field(md5, "Mempak") == "Yes" and field(md5, "Rumble") != "Yes"
            and not any(s.startswith(t) for t in rumble_titles))
only = [m for m in entries if cp_only(m)]
only_titles = {}
for md5 in entries:
    name = field(md5, "GoodName")
    if not name or "[!]" not in name or "(iQue)" in name: continue
    t = only_titles.setdefault(short(name), {"only": False, "other": False})
    t["only" if cp_only(md5) else "other"] = True
added = 0
for line in open(names, encoding="utf-8"):
    parts = line.rstrip("\n").split("\t")
    if len(parts) < 2 or line.startswith("#"): continue
    md5, name = parts[0].lower(), parts[1]
    if md5 in entries: continue
    t = only_titles.get(short(name))
    if t and t["only"] and not t["other"]:
        only.append(md5); added += 1
only_out = os.path.join(here, "..", "app", "src", "main", "assets", "pakonly.tsv")
with open(only_out, "w", newline="\n") as f:
    f.write("# Controller-Pak-only games (no Rumble Pak support): made by devtools/make-pakdb.py from mupen64plus.ini (GPLv2+)"
            " and rumble-titles.txt\n")
    for md5 in sorted(only): f.write(md5 + "\n")
print(f"{len(only)} Controller-Pak-only games ({added} No-Intro copies by title) -> {only_out}")
print("titles: " + "; ".join(sorted({short(field(m, 'GoodName') or '?') for m in only if field(m, 'GoodName')})))
