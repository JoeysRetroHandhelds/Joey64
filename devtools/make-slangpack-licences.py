"""Which licence each file of RetroArch's shader pack names: app/src/main/assets/slangpack-licences.tsv.

  python devtools/make-slangpack-licences.py <checkout or unpacked pack>

A text search of every shader file, so it is a list to look things up in and no legal statement: the file's own words
count. A file can name several licences and is then under each. One that names none is under its folder's LICENSE or
COPYING file when there is one, else under "none". Run it again when SlangPack.CURRENT moves to another commit.
"""
import collections
import os
import re
import sys

CODE = ("slang", "inc", "h", "glsl", "fxh")
NAMES = [
    ("Creative Commons, not for commercial use", r"BY-NC|Attribution-NonCommercial|was noncommercial"),
    ("Creative Commons", r"Creative Commons|CC[- ]BY|creativecommons"),
    ("GNU LGPL", r"LGPL|Lesser General"),
    ("GNU GPL", r"(?<!Lesser )(?<!Library )General Public License|(?<!L)GPL"),
    ("MIT", r"(?-i:\bMIT\b)|Permission is hereby granted, free of charge"),
    ("BSD, ISC or Apache", r"BSD|\bISC\b|Apache|Redistribution and use in source"),
    ("Public domain", r"public domain|unlicense|CC0|commercial or\W+non-commercial, and by any means"),
]
# Said beside most licences too, so it counts only where no licence is named.
RESERVED = "Only says all rights reserved"


def main(root):
    files = collections.defaultdict(list)
    own = set()
    for d, dirs, names in os.walk(root):
        dirs[:] = sorted(x for x in dirs if x != ".git")
        if any(n.lower().startswith(("license", "copying")) for n in names):
            own.add(os.path.relpath(d, root).replace("\\", "/"))
    for d, dirs, names in os.walk(root):
        dirs[:] = sorted(x for x in dirs if x != ".git")
        for n in sorted(names):
            if n.rsplit(".", 1)[-1].lower() not in CODE:
                continue
            p = os.path.relpath(os.path.join(d, n), root).replace("\\", "/")
            text = open(os.path.join(d, n), encoding="utf-8", errors="replace").read()
            hits = [name for name, r in NAMES if re.search(r, text, re.I)]
            if not hits and re.search(r"all rights reserved", text, re.I):
                hits = [RESERVED]
            if not hits:
                q = p
                while "/" in q and not hits:
                    q = q.rsplit("/", 1)[0]
                    if q in own:
                        hits = ["The licence file in its folder"]
            for h in hits or ["none"]:
                files[h].append(p)
    order = ["none"] + [n for n, _ in NAMES] + ["The licence file in its folder", RESERVED]
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "slangpack-licences.tsv")
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        for name in order:
            for p in files[name]:
                f.write(f"{name}\t{p}\n")
    for name in order:
        print(len(files[name]), name)


main(sys.argv[1])
