"""What a game keeps when a quick look at its file took it for another ROM (LibrarySchema.becomes in LibraryDb.kt).

    python devtools/library_move_test.py

Takes the tables and the statements out of LibraryDb.kt as they are and runs them in SQLite, so nothing here copies them.
"""
from pathlib import Path
import re, sqlite3

src = (Path(__file__).resolve().parent.parent / 'app/src/main/java/com/joeysretro/joey64/launcher/data/LibraryDb.kt').read_text(encoding='utf-8')
schema = []
for v in re.search(r'for \(sql in (LibrarySchema\.V1 [^)]*)\)', src)[1].split(' + '):
    name = v.split('.')[1]
    body = src[src.index(f'val {name} = listOf('):]
    body = body[:body.index('\n    )\n')]
    body = re.sub(r'^\s*//.*$', '', body, flags=re.M)
    schema += [a or b for a, b in re.findall(r'"""(.*?)"""|"([^"\n]+)"', body, flags=re.S)]
body = src[src.index('fun becomes(there: Boolean)'):]
fresh, there = body[:body.index('/** Tables the cache owns')].split(') else listOf(')
def moves(text):
    out = []
    for m in re.finditer(r'Move\(((?:"[^"]*"\s*\+?\s*)+),\s*"([mcwt]+)"\)', text):
        out.append((''.join(re.findall(r'"([^"]*)"', m[1])), m[2]))
    assert len(out) == text.count('Move('), 'a statement this script can\'t read'
    return out
fresh, there = moves(fresh), moves(there)

W, T = 1, 2   # the game as it was taken for, the one the library had
def run(w_art, t_art, known=True):
    db = sqlite3.connect(':memory:'); db.execute('PRAGMA foreign_keys = ON')
    for s in schema: db.execute(s)
    for i, md5 in ((W, 'aa'), (T, 'bb')) if known else ((W, 'aa'),):
        db.execute('INSERT INTO games (id, md5, crc32, title, added_at) VALUES (?, ?, ?, ?, 0)', (i, md5, md5, md5))
    for i, art in (W, w_art), (T, t_art):
        if art: db.execute('INSERT INTO box_art (game_id, kind, cover, checked_at) VALUES (?, ?, ?, ?)', (i, *art))
    for sql, args in there if known else fresh:
        db.execute(sql, [{'w': W, 't': T, 'm': 'bb', 'c': 'bb'}[a] for a in args])
    games = db.execute('SELECT id, md5 FROM games').fetchall()
    return games, db.execute('SELECT game_id, kind, cover, checked_at FROM box_art').fetchall()

looked = (None, ('libretro', 'Its cover', 9), ('none', 'screenscraper', 9))
own = (('custom', None, 0), ('custom', 'Wrong cover', 5), ('hidden', None, 0), ('hidden', 'Wrong cover', 5))
bad = 0
def check(what, got, want):
    global bad
    if got != want: bad += 1; print(f'FAILED {what}\n  got  {got}\n  want {want}')
for w in own:
    for t in looked:   # the choice goes along; what was looked up for the ROM itself stays under it
        check(f'{w} to a game with {t}', run(w, t), ([(T, 'bb')], [(T, w[0], *(t[1:] if t else (None, 0)))]))
    for t in own:      # a choice made for the game itself wins
        check(f'{w} to a game with its own {t}', run(w, t), ([(T, 'bb')], [(T, *t)]))
for w in looked:       # what was looked up for the wrong ROM goes with it
    for t in looked + own:
        check(f'{w} to a game with {t}', run(w, t), ([(T, 'bb')], [(T, *t)] if t else []))
for w in looked + own: # the ROM is new to the library: as before
    check(f'{w}, a new ROM', run(w, None, known=False), ([(W, 'bb')], [(W, *w)] if w in own else []))
print('FAILED' if bad else 'all right'); raise SystemExit(bad > 0)
