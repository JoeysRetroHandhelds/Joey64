#!/usr/bin/env python3
"""Builds app/src/main/assets/romprints.bin: known ROMs told from 16 pieces of the file, or from a zip's CRC-32, for library
scans on slow storage (RomPrints.kt has the format and why).

  python devtools/make-romprints.py <folder of verified dumps, one .zip or .z64/.n64/.v64 each> [...]
      [--check <folder>]...   more ROMs (hacks, betas, bad dumps) that must not pass for a listed one

Two ROMs with the same pieces but different contents can't be told apart: both are left out. 64DD disks and files under
1 MiB, over 64 MiB or not a multiple of 4 bytes are left out too.
"""
import concurrent.futures as cf, hashlib, os, struct, sys, zipfile, zlib

BLOCKS, BLOCK = 16, 32 * 1024
here = os.path.dirname(os.path.abspath(__file__))
out = os.path.join(here, "..", "app", "src", "main", "assets", "romprints.bin")


def offset(size, i):
    last = size - BLOCK
    return last if i == BLOCKS - 1 else (last * i // (BLOCKS - 1)) & ~4095


def z64(d):
    if d[:4] == b"\x80\x37\x12\x40":
        return d
    if d[:4] == b"\x37\x80\x40\x12":
        b = bytearray(d); b[0::2], b[1::2] = d[1::2], d[0::2]; return bytes(b)
    if d[:4] == b"\x40\x12\x37\x80":
        b = bytearray(d); b[0::4], b[1::4], b[2::4], b[3::4] = d[3::4], d[2::4], d[1::4], d[0::4]; return bytes(b)
    return None


def one(path):
    try:
        if path.lower().endswith(".zip"):
            with zipfile.ZipFile(path) as z:
                got = [z.read(n) for n in z.namelist() if n.lower().endswith((".z64", ".n64", ".v64"))]
        else:
            got = [open(path, "rb").read()]
    except Exception as e:
        return [(path, None, str(e))]
    r = []
    for d in got:
        if not (1 << 20) <= len(d) <= (64 << 20) or len(d) % 4 or (d := z64(d)) is None:
            continue
        p = hashlib.md5(b"".join(d[offset(len(d), i):offset(len(d), i) + BLOCK] for i in range(BLOCKS))).digest()[:8]
        r.append((path, (p, len(d), zlib.crc32(d), hashlib.md5(d).digest()), None))
    return r


def files(folder):
    return [os.path.join(b, n) for b, _, f in os.walk(folder) for n in f if n.lower().endswith((".zip", ".z64", ".n64", ".v64"))]


def main():
    listed, check, a = [], [], sys.argv[1:]
    while a:
        x = a.pop(0)
        if x == "--check":
            check += files(a.pop(0))
        else:
            listed += files(x)
    if not listed:
        sys.exit(__doc__)
    with cf.ProcessPoolExecutor(8) as ex:
        rows = [r for l in ex.map(one, listed, chunksize=4) for r in l]
        more = [r for l in ex.map(one, check, chunksize=4) for r in l]
    for p, r, e in rows + more:
        if r is None:
            print("can't read", os.path.basename(p), e)
    roms = {r[3]: r for _, r, _ in rows if r}
    byprint, bycrc = {}, {}
    for r in roms.values():
        byprint.setdefault(r[0], []).append(r); bycrc.setdefault(r[1:3], []).append(r)
    drop = {r[3] for l in [*byprint.values(), *bycrc.values()] if len(l) > 1 for r in l}
    # a ROM of the check folders that passes for a listed one: the listed one is left out
    for p, r, _ in more:
        for l in ([byprint.get(r[0], []), bycrc.get(r[1:3], [])] if r else []):
            for x in l:
                if x[3] != r[3]:
                    print("passes for a listed ROM:", os.path.basename(p)); drop.add(x[3])
    keep = sorted(r for m, r in roms.items() if m not in drop)
    with open(out, "wb") as f:
        f.write(b"JRP1" + struct.pack(">I", len(keep)))
        for p, size, crc, md5 in keep:
            f.write(p + struct.pack(">II", size, crc) + md5)
    print(f"{len(listed)} files, {len(roms)} different ROMs, {len(drop)} left out as alike, {len(keep)} listed; {len(more)} checked against them")


if __name__ == "__main__":
    main()
