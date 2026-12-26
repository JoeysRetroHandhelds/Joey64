#!/usr/bin/env python3
"""Builds app/src/main/assets/fznames.tsv, the names M64Plus FZ gives a game's files (FZ import, flat layout).

With FZ's Settings > Data > "Use flat game data folder structure" on, FZ keeps a game's in-game saves
(`<GoodName>.eep/.sra/.fla/.mpk`) and slot states (`<GoodName>.st0`-`.st9`) loose in GameData, not in the game's
own folder (mupen64plus-ae GamePrefs.setGameDirs; the core names them, main.c get_*_path, savestates.c). GoodName
is the ROM's entry in the game list FZ ships (app/src/main/assets/mupen64plus_data/mupen64plus.ini, GPLv2+), so the
import needs that list to tell which game a loose save is. Each line: ROM MD5 (lower case), then the GoodName in
FZ's list, then our core's own when it differs (an FZ build with an older list may use it), then every other name the
file already had: FZ renames entries (15 on 2026-12-25, Donkey Kong 64 (E) among them), and the saves an older FZ made
keep the old name.

  python devtools/make-fznames.py [FZ's mupen64plus.ini] [our core's mupen64plus.ini]
"""
import os, re, sys

here = os.path.dirname(os.path.abspath(__file__))
gh = os.path.join(here, "..", "..")
fz_ini = sys.argv[1] if len(sys.argv) > 1 else os.path.join(gh, "mupen64plus-ae", "app", "src", "main", "assets", "mupen64plus_data", "mupen64plus.ini")
our_ini = sys.argv[2] if len(sys.argv) > 2 else os.path.join(gh, "joey64-core", "mupen64plus-core", "data", "mupen64plus.ini")
out = os.path.join(here, "..", "app", "src", "main", "assets", "fznames.tsv")


def names(path):
    d, cur = {}, None
    for line in open(path, encoding="utf-8", errors="replace"):
        line = line.strip()
        m = re.match(r"^\[([0-9A-Fa-f]{32})\]$", line)
        if m:
            cur = m.group(1).lower()
            continue
        if cur and line.startswith("GoodName="):
            d[cur] = line[len("GoodName="):].strip()
    return d


fz, ours = names(fz_ini), names(our_ini)
had = {}
if os.path.exists(out):
    for line in open(out, encoding="utf-8"):
        p = line.rstrip("\r\n").split("\t")
        if len(p) > 1 and len(p[0]) == 32:
            had[p[0]] = p[1:]
rows = []
for md5 in sorted(set(fz) | set(ours) | set(had)):
    seen = []
    for n in (fz.get(md5), ours.get(md5), *had.get(md5, [])):
        if n and n not in seen and "\t" not in n:
            seen.append(n)
    if seen:
        rows.append(md5 + "\t" + "\t".join(seen))
with open(out, "w", encoding="utf-8", newline="\n") as f:
    f.write("# M64Plus FZ's GoodNames by ROM MD5 (FZ's list, then our core's when different): made by devtools/make-fznames.py from mupen64plus.ini (GPLv2+)\n")
    f.write("\n".join(rows) + "\n")
print(len(rows), "games ->", out)
