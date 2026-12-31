"""Run python devtools/page_text_test.py before packaging second-screen assets."""
import json
import re
import sys
from pathlib import Path

# Complete captions only. A name or mission belongs in a ROM or resident
# string reference. Do not expand this list with titles or dialogue.
LABELS = frozenset("""
% COMPLETE|ALL GOLD|AMMO|ARMOR|ARMOUR|BADGES|BEST COMBO|BLUE|BONUS|BOW|BULLETS
CAGES|CARRIER|CASH|CHALLENGE|CHALLENGE POINTS|CIRCUIT POINTS|COINS|COURSE PROGRESS|CPU|CREDITS|CURRENT AMMO
DAY|DAYS|DOWN|ENEMIES|EXP|FILM LEFT|FL|FR|FRAME|FRUIT|FUSE|GAME TOTALS|GAMES|GEAR|GROUND
KINDS|PHOTOS TAKEN|SPECIAL|KOS|FALLS|BOSS
HEALTH|HIGH SCORE|HP|HP /|ITEMS|JEWELS|KEYS|KILLS|LAP|LASER|LEFT|LEVEL|LIVES
MAGIC|MASKS|MAXIMUM AMMO|MELONS|MINI|MOOD POINTS|OF|OF 10|OF 100|OF 3|OF 75
PAPERS|PEAK|PHOTO|PHOTO 1|PHOTO 2|PHOTO SCORES|PISTOL|PLACE|PLAY TIME|PLAYER|POINTS|POINTS LEFT
POS|POSE|POTIONS|PP|QTR|QUEST STATUS|RACE ORDER|RANK|RED|REMOTES|RESCUED|RESCUES|RESERVE|RL|ROOM 1|RR
SCORE|SCORE 2|SCORE 3|SEA LEVEL|SECRETS|SEEKER|SHELLS|SIZE|SPARES|SPEED|STAGE 1-1
STAMINA|STARS|STATUS|STOPS|STRENGTH|SURVIVORS|TIME|TOTAL|TURBO|TURN OF|VOICE|WAVE|X1|X2|YOU
""".strip().replace("\n", "|").split("|"))
STATUS = {"COMPLETE", "INCOMPLETE", "FAILED", "OK", "FAINTED", "NOT YET", "GOT IT",
          "1ST", "2ND", "3RD", "4TH", "R"}
# Words a page only compares with the game's memory. They are never drawn: each one tells
# whether the thing the page shows is there, and the page waits when it isn't.
COMPARED = {
    ("N3PE", "N9HE", "N9HP"): {
        "visitor0": "head of the visiting team's picture file", "visitor3": "its picture section",
        "home0": "head of the home team's picture file", "home3": "its picture section",
        "awayS": "head of the away team's picture file", "awayG": "its picture section",
        "homeS": "head of the home team's picture file", "homeG": "its picture section"},
    ("NASE",): {name: "which call the scoreboard has loaded" for name in ("BALL", "STRI", "OUTS")},
    ("NBEE", "NBEP"): {"top": "the scoreboard says the top half", "first": "and the first inning"},
    ("NCSE", "NCSP"): {"check0": "colour bytes of a loaded picture that happen to be letters"},
    ("NKGE", "NKGP"): {"mph": "the speed display is loaded"},
    ("NPXE",): {"header": "head of the loaded track file", "type": "the file is a track"},
    ("NSTJ",): {"shot": "the shot display is loaded"},
}
# Filled in from the player's own cartridge before the first comparison, so the profile
# holds the whole range instead of zeros: the game keeps other maps at the same place.
FROM_CARTRIDGE = {"NACE": {"terrain0", "terrain1", "terrain2", "terrain3"}}
TOKEN = re.compile(r"\{([a-zA-Z_]\w*)(?::0?\d+)?\}")


def check(spec, code):
    for name, field in spec["fields"].items():
        width, low, high = field[1:4]
        if name in spec.get("cartridgeChecks", {}):
            wide = name in FROM_CARTRIDGE.get(code, ()) and field[2:] == [0, 0xffffffff]
            if (field[2:] != [0, 0] and not wide) or not re.fullmatch("[0-9a-fA-F]+", spec["cartridgeChecks"][name]):
                yield f"invalid cartridge check for {name}"
        if width == 4 and low == high and isinstance(low, int) and 0 <= low <= 0xffffffff:
            word = low.to_bytes(4, "big").rstrip(b"\0")
            if len(word) >= 2 and re.fullmatch(rb"[ -~]+", word) and re.search(rb"[a-zA-Z]", word):
                shown = any("{" + name in json.dumps(row) for row in spec["page"])
                if shown or not any(code in codes and name in names for codes, names in COMPARED.items()):
                    yield f"fixed printable word in {name}"
    computed = spec.get("compute", {})
    keys = set(spec["fields"]) | set(computed)
    tables = spec.get("captions", [])
    for index, table in enumerate(tables):
        if ("partyNames" not in table and table.get("field") not in keys) or "decoded" in table:
            yield f"caption {index} invalid selector or embedded text"
        if any(name not in spec["fields"] for name in table.get("live", [])):
            yield f"caption {index} missing live source"
        for name in table.get("live", []):
            field = spec["fields"].get(name)
            if field and field[2] == field[3]:
                yield f"caption {index} fixed live word"
        # A table of names in the cartridge: where it starts, the size of a row, how many.
        names = table.get("partyNames")
        if names is not None:
            if len(names) != 3 or not all(type(v) is int for v in names) or "kana" not in spec:
                yield f"caption {index} expected a name table and its letters"
            continue
        for selector, entry in table.get("entries", {}).items():
            if not selector.isdecimal() or not isinstance(entry, list) or not all(type(n) is int for n in entry):
                yield f"caption {index} expected an offset and length"
    moments = [row for moment in spec.get("moments", []) for row in moment["page"]]
    for index, row in enumerate(spec["page"] + moments):
        if row[0] == "caption" and (type(row[4]) is not int or not 0 <= row[4] < len(tables)):
            yield f"page[{index}] missing caption table"
        if row[0] == "word":
            if not any(row[4] in spec.get(k, {}) for k in ("words", "residentWords")) and row[4] not in spec.get("packedWords", {}).get("labels", {}):
                yield f"page[{index}] missing word reference"
        if row[0] not in ("text", "scorecard"):
            continue
        value = row[4]
        if any(k not in keys for k in TOKEN.findall(value)):
            yield f"page[{index}] unknown field"
        caption = " ".join(TOKEN.sub(" ", value).split())
        if not caption.isascii() and caption:
            yield f"page[{index}] non-ASCII caption"
        elif not (caption.upper() in LABELS or re.fullmatch(r"[0-9 +.$%:/-]*|[ABLMPRXx]", caption)
                  or (code == "NHTE" and caption == "ab")):
            yield f"page[{index}] unexpected caption"
    for key, expr in computed.items():
        if expr[0] != "label":
            continue
        for number, value in expr[2].items():
            if value.upper() in STATUS or re.fullmatch(r"[0-9]+", value):
                continue
            # Alternate digit atlases and rank/item sprites are addressed by glyph ID.
            if code in ("NCLE", "NWQE") and value == number.translate(str.maketrans("0123456789", "ABCDEFGHIJ")):
                continue
            if code in ("NK2E", "NSKE") and re.fullmatch("[A-Da-r]", value):
                continue
            yield f"compute.{key}[{number}] unexpected label"


def main(folders):
    files = sorted(path for folder in folders for path in folder.glob("????.json"))
    if not files:
        raise SystemExit("No second-screen profiles found")
    failures = []
    for path in files:
        spec = json.loads(path.read_text(encoding="utf-8"))
        failures.extend(f"{path.name} {msg}" for msg in check(spec, path.stem))
    if failures:
        raise SystemExit("\n".join(failures))
    print(f"{len(files)} second-screen profiles passed the caption check")


if __name__ == "__main__":
    main([Path(sys.argv[1])] if len(sys.argv) > 1 else
         [Path(__file__).resolve().parents[1] / f"app/src/{build}/assets/companion" for build in ("main", "debug")])
