import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { cleanup, cutoff } from "../src/cleanup.js";
import worker from "../src/index.js";

/** D1's calls over a real SQLite with schema.sql, so the cleanup's SQL runs as written. */
function d1() {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("../schema.sql", import.meta.url), "utf8"));
  const stmt = (sql, args = []) => ({
    sql, args,
    bind: (...a) => stmt(sql, a),
    run: async () => db.prepare(sql).run(...args),
    all: async () => ({ results: db.prepare(sql).all(...args) }),
    first: async (col) => { const r = db.prepare(sql).get(...args); return col ? r?.[col] : r; },
  });
  return {
    raw: db,
    prepare: (sql) => stmt(sql),
    batch: async (list) => { db.exec("BEGIN"); try { for (const s of list) db.prepare(s.sql).run(...s.args); db.exec("COMMIT"); } catch (e) { db.exec("ROLLBACK"); throw e; } },
  };
}

/** R2's list (prefix, delimiter, pages of [page]) and delete. */
function r2(keys, page = 2) {
  const set = new Set(keys);
  return {
    set,
    async list({ prefix, delimiter, cursor }) {
      const all = [...set].filter((k) => k.startsWith(prefix)).sort();
      if (delimiter) {
        const dirs = [...new Set(all.map((k) => prefix + k.slice(prefix.length).split(delimiter)[0] + delimiter))];
        const at = Number(cursor ?? 0);
        return { delimitedPrefixes: dirs.slice(at, at + page), truncated: at + page < dirs.length, cursor: String(at + page), objects: [] };
      }
      const at = Number(cursor ?? 0);
      return { objects: all.slice(at, at + page).map((key) => ({ key })), truncated: at + page < all.length, cursor: String(at + page) };
    },
    async delete(k) { for (const x of [].concat(k)) set.delete(x); },
  };
}

const NOW = new Date("2026-12-07T04:17:00Z");

function seed(db) {
  const report = (id, day) => db.raw.prepare("INSERT INTO reports (id, install, day, app) VALUES (?, 'i', ?, '0.2.13')").run(id, day);
  const session = (rep, logId, key) => db.raw.prepare("INSERT INTO sessions (report, md5, ended, log_id, log_key, log_bytes) VALUES (?, 'm', 'quit', ?, ?, ?)")
    .run(rep, logId, key, key ? 100 : null);
  report(1, "2024-12-01"); // past 2 years
  report(2, "2025-06-01"); // a year and a half: kept, its log long gone
  report(3, "2026-12-01"); // this week
  session(1, "a", null);
  session(2, "b", "logs/2025-06-01/b.log.gz");
  session(3, "c", "logs/2026-12-01/c.log.gz");
  db.raw.prepare("INSERT INTO covers (report, md5, kind) VALUES (1, 'm', 'none'), (3, 'm', 'none')").run();
  db.raw.prepare("INSERT INTO crashes (report, where_, summary) VALUES (1, 'core', 'x')").run();
  db.raw.prepare("INSERT INTO imports (report, source) VALUES (1, 'fz')").run();
  db.raw.prepare("INSERT INTO library_scans (report) VALUES (1)").run();
  db.raw.prepare("INSERT INTO start_failures (report, md5, why) VALUES (1, 'm', 'refused')").run();
  const state = (id, day, key) => db.raw.prepare("INSERT INTO states (id, day, md5, kind, app, state_bytes, save_bytes, r2_key) VALUES (?, ?, 'm', 'gameplay', '0.2', 1, 1, ?)").run(id, day, key);
  state(1, "2025-11-30", "states/m/old"); // over a year
  state(2, "2026-01-10", "states/m/new");
}

test("cutoff is the day the period starts", () => {
  assert.equal(cutoff(NOW, 90), "2026-09-08");
  assert.equal(cutoff(NOW, 365), "2025-12-07");
  assert.equal(cutoff(NOW, 730), "2024-12-07");
});

test("cleanup keeps each period and deletes what is past it", async () => {
  const db = d1();
  seed(db);
  const LOGS = r2(["logs/2025-06-01/b.log.gz", "logs/2026-09-07/x.log.gz", "logs/2026-09-08/y.log.gz", "logs/2026-12-01/c.log.gz"]);
  const STATES = r2(["states/m/old.state", "states/m/old.srm.gz", "states/m/new.state", "states/m/new.srm.gz"]);
  const out = await cleanup({ DB: db, LOGS, STATES }, NOW);

  assert.deepEqual(out, { reports: 1, logs: 2, states: 1 });
  assert.deepEqual([...LOGS.set].sort(), ["logs/2026-09-08/y.log.gz", "logs/2026-12-01/c.log.gz"]);
  assert.deepEqual([...STATES.set].sort(), ["states/m/new.srm.gz", "states/m/new.state"]);
  const ids = (t, col = "report") => db.raw.prepare(`SELECT ${col} AS v FROM ${t} ORDER BY 1`).all().map((r) => r.v);
  assert.deepEqual(ids("reports", "id"), [2, 3]);
  for (const t of ["covers", "crashes", "imports", "library_scans", "start_failures"]) assert.ok(!ids(t).includes(1), t);
  assert.deepEqual(ids("sessions"), [2, 3]);
  const logs = db.raw.prepare("SELECT log_id, log_key, log_bytes FROM sessions ORDER BY report").all().map((r) => ({ ...r }));
  assert.deepEqual(logs, [
    { log_id: "b", log_key: null, log_bytes: null },
    { log_id: "c", log_key: "logs/2026-12-01/c.log.gz", log_bytes: 100 },
  ]);
  assert.deepEqual(ids("states", "id"), [2]);

  // A second run the same day finds nothing.
  assert.deepEqual(await cleanup({ DB: db, LOGS, STATES }, NOW), { reports: 0, logs: 0, states: 0 });
});

test("the cron trigger runs the cleanup", async () => {
  const db = d1();
  seed(db);
  await worker.scheduled({ scheduledTime: NOW.getTime() }, { DB: db, LOGS: r2([]), STATES: r2([]) });
  assert.equal(db.raw.prepare("SELECT count(*) AS n FROM reports").get().n, 2);
});
