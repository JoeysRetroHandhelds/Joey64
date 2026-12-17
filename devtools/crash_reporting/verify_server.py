"""Local synthetic server-to-triage smoke test. Requires Node with node:sqlite."""
import argparse
from pathlib import Path
import sqlite3
import subprocess
import tempfile
from triage import Symbols, analyze

NODE = r"""
import {DatabaseSync} from 'node:sqlite';
import {readFileSync} from 'node:fs';
import {validate} from './src/validate.js';
import {store} from './src/store.js';
import {good} from './test/fixture.js';
const sql = new DatabaseSync(process.argv[1]);
sql.exec(readFileSync('schema.sql','utf8'));
const db = {
  prepare: query => ({bind: (...args) => ({
    first: () => sql.prepare(query).get(...args),
    run: () => sql.prepare(query).run(...args)
  })}),
  batch: stmts => stmts.map(s => s.run())
};
const [s,,,c] = good().events;
s.eventId='a'.repeat(32);
s.appVersion='0.2.16';
s.ended='crash';
c.eventId='b'.repeat(32);
c.sessionId=s.eventId;
c.diagnostics={kind:'native', exit:'crash',frames:[{module:'libretro.so',buildId:'40ec514786258cc39a6e4b58185646cbc8f9f436',pc:'fad78c'}]};
c.summary='native crash\nsignal 11 (SIGSEGV)';
for (const events of [[c],[c],[s],[s]]) await store(db,validate(good(events)),'2026-12-16');
sql.close();
"""

if __name__ == "__main__":
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("server", type=Path)
    p.add_argument("--tools", type=Path)
    p.add_argument("--symbols", type=Path)
    a = p.parse_args()
    with tempfile.TemporaryDirectory() as d:
        file = Path(d)/"synthetic.sqlite"
        subprocess.run(["node","--input-type=module","-e",NODE,file.resolve()], cwd=a.server,check=True)
        db=sqlite3.connect(file.resolve().as_uri()+"?mode=ro",uri=True)
        try:
            r=analyze(db,Symbols(a.symbols,a.tools),None)
        finally:
            db.close()
        g,=r["groups"].values()
        if g["events"]!=1 or g["versions"]!={"0.2.16":1} or r["sessions_by_version"]["0.2.16"]["sessions"]!=1:
            raise RuntimeError("retry or version mismatch")
        if a.symbols and not g["trace"][0]["symbol"].startswith("retro_run libretro.c:"):
            raise RuntimeError("expected the December 16 test archive")
        print("Verified one event and one matching session after four submissions.",g["trace"])
