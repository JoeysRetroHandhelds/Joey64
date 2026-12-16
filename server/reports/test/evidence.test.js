import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { good } from "./fixture.js";
import { validate, Invalid } from "../src/validate.js";
import { store } from "../src/store.js";

function sample() {
  const [s,,, c] = good().events;
  s.eventId = "a".repeat(32);
  s.ended = "crash";
  s.diagnostics = { exit: "crash", action: "render", background: false, history: [{ gpuMs: 7.5, rssMb: 194 }] };
  Object.assign(c, { eventId: "b".repeat(32), sessionId: s.eventId, diagnostics: {
    ...s.diagnostics, kind: "native", frames: [{ module: "libjoey64host.so", buildId: "cd".repeat(20), pc: "ab12" }]
  } });
  return good([s, c]);
}

test("SQLite receives matching sessions and crashes once across retries, preserving legacy rows", async () => {
  const sql = new DatabaseSync(":memory:");
  const schema = readFileSync(new URL("../schema.sql", import.meta.url), "utf8");
  sql.exec(schema);
  const db = {
    prepare: query => ({ bind: (...args) => ({
      first: () => sql.prepare(query).get(...args),
      run: () => sql.prepare(query).run(...args)
    }) }),
    batch: statements => statements.map(s => s.run())
  };
  const data = sample();
  for (const report of [data, data, good(), good()]) await store(db, validate(report), "2026-12-16");
  for (const table of ["sessions", "crashes"]) assert.equal(sql.prepare("SELECT count(*) n FROM " + table).get().n, 3);
  const rows = sql.prepare("SELECT c.diagnostics FROM crashes c JOIN sessions s ON s.event_id=c.session_id").all();
  assert.equal(rows.length, 1);
  assert.deepEqual(JSON.parse(rows[0].diagnostics), data.events[1].diagnostics);
  sql.close();
});

test("0017 migrates populated tables", () => {
  const db = new DatabaseSync(":memory:");
  for (const table of ["sessions", "crashes"]) db.exec("CREATE TABLE "+table+" (report INTEGER); INSERT INTO "+table+" VALUES (1),(1);");
  db.exec(readFileSync(new URL("../migrations/0017-crash-evidence.sql", import.meta.url), "utf8"));
  assert.equal(db.prepare("SELECT count(*) n FROM crashes WHERE event_id IS NULL").get().n, 2);
  db.close();
});

test("reject malformed identifiers, extra text, paths and unbounded diagnostics", () => {
  for (const patch of [{ sessionId: "12" }, { eventId: 42 }, ...[
    { frames: [{ module: "/storage/user.so", pc: "ac" }] }, { history: Array(7).fill({}) },
    { history: [{ rssMb: -1 }] }, { frames: Array(17).fill({ module: "a.so", pc: "a" }) },
    { action: "personal text" }, { pid: 22 }, { status: 999 }, { driverHash: "invalid" }
  ].map(diagnostics => ({ diagnostics }))]) {
    const body = sample();
    Object.assign(body.events[1], patch);
    assert.throws(() => validate(body), Invalid);
  }
});
