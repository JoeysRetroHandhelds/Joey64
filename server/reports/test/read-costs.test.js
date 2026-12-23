import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";

const read = (p) => readFileSync(new URL(p, import.meta.url), "utf8");
const SCHEMA = read("../schema.sql").replace(/\r/g, "");
/** schema.sql as it was before 0020. */
const BEFORE = SCHEMA.replace(/,( *-- NULL once the day is over\n) *logs +INTEGER[^\n]*/, "$1")
  .replace(/CREATE INDEX IF NOT EXISTS sessions_report[^\n]*\n/, "").replace(/CREATE TABLE IF NOT EXISTS totals \([^;]*;/, "");
const shape = (db) => ["days", "totals", "sessions"].map((t) => [t,
  db.prepare(`PRAGMA table_info(${t})`).all().map((c) => `${c.name} ${c.type} ${c.notnull} ${c.dflt_value} ${c.pk}`),
  db.prepare(`PRAGMA index_list(${t})`).all().map((i) => i.name).sort()]);

test("0020 gives schema.sql's tables, the real sum and the day's logs; a second run changes nothing", () => {
  const db = new DatabaseSync(":memory:");
  db.exec(BEFORE);
  assert.throws(() => db.prepare("SELECT logs FROM days"));
  db.exec(`INSERT INTO reports (id, install, day, app) VALUES (1, 'i', '2026-12-23', 'a');
    INSERT INTO sessions (report, md5, ended, log_bytes) VALUES (1, 'm', 'quit', 70), (1, 'm', 'quit', NULL), (1, 'm', 'quit', 30);
    INSERT INTO days (day, written, bytes, salt) VALUES ('2026-12-22', 5, 5, NULL), ('2026-12-23', 5, 5, 's');
    INSERT INTO logs_sent (day, who) VALUES ('2026-12-23', 'a'), ('2026-12-23', 'b')`);
  const run = () => db.exec(read("../migrations/0020-read-costs.sql"));
  run();
  const fresh = new DatabaseSync(":memory:");
  fresh.exec(SCHEMA);
  assert.deepEqual(shape(db), shape(fresh));
  const state = () => JSON.stringify([db.prepare("SELECT * FROM totals").all(), db.prepare("SELECT day, logs FROM days ORDER BY day").all()]);
  assert.equal(state(), JSON.stringify([[{ name: "log_bytes", value: 100 }], [{ day: "2026-12-22", logs: 0 }, { day: "2026-12-23", logs: 2 }]]));
  const before = state();
  assert.throws(run, /duplicate column/);
  assert.equal(state(), before);
});

test("a report's sessions are found by the index", () => {
  const db = new DatabaseSync(":memory:");
  db.exec(SCHEMA);
  const plan = (q) => db.prepare("EXPLAIN QUERY PLAN " + q).all().map((r) => r.detail).join("; ");
  assert.match(plan("SELECT count(*) FROM sessions WHERE report = 5"), /sessions_report/);
  assert.match(plan("SELECT r.id, count(s.md5) FROM reports r LEFT JOIN sessions s ON s.report = r.id WHERE r.id > 3 GROUP BY r.id"), /sessions_report/);
});
