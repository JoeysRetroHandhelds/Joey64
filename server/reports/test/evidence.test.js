import { database } from "./sqlite-fixture.js";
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
  const { sql, db } = database();
  const data = sample();
  for (const report of [data, data, good(), good()]) await store(db, validate(report), "2026-12-16");
  for (const table of ["sessions", "crashes"]) assert.equal(sql.prepare("SELECT count(*) n FROM " + table).get().n, 3);
  const rows = sql.prepare("SELECT c.diagnostics FROM crashes c JOIN sessions s ON s.event_id=c.session_id").all();
  assert.equal(rows.length, 1);
  assert.deepEqual(JSON.parse(rows[0].diagnostics), data.events[1].diagnostics);
  sql.close();
});

test("0.3.0 crash-only delivery accepts full diagnostics before the session arrives", async () => {
  const { sql, db } = database();
  const [session, crash] = sample().events;
  const history = Array.from({ length: 6 }, (_, i) => ({
    seconds: i + 1, frameMs: 16.7, gpuMs: 7.5, rssMb: 194, trim: 0, underruns: 0, p95Ms: 17, frames: 60
  }));
  Object.assign(crash.diagnostics, {
    appVersion: "0.3.0", appBuild: "92d78d249c", core: "0e3c6451".repeat(5),
    lifecycle: "foreground", driverId: "system", driverHash: "dc".repeat(16),
    exitMatched: true, status: 11, history
  });
  for (const event of [crash, crash, session]) {
    await store(db, validate({ ...good([event]), app: "0.3.0" }), "2026-12-28");
  }
  const rows = sql.prepare("SELECT c.diagnostics FROM crashes c JOIN sessions s ON c.session_id=s.event_id").all();
  assert.equal(rows.length, 1);
  assert.deepEqual(JSON.parse(rows[0].diagnostics), crash.diagnostics);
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

test("background ANR preserves its own kind and session link across independent retries", async () => {
  const { sql, db } = database();
  const [session, crash] = sample().events;
  session.ended = "anr";
  session.diagnostics = { exit: "anr", kind: "anr", exitMatched: true, background: true, action: "recovery" };
  crash.diagnostics = { ...session.diagnostics };
  crash.where = "host";
  crash.summary = "not responding (ANR)\nat app.Game.waitForFrame(Game.kt:9)";
  for (const event of [crash, crash, session, session]) {
    await store(db, validate(good([event])), "2026-12-16");
  }
  const joined = sql.prepare("SELECT s.ended, c.summary, c.diagnostics FROM crashes c " +
      "JOIN sessions s ON s.event_id=c.session_id").all();
  assert.equal(joined.length, 1);
  assert.equal(joined[0].ended, "anr");
  assert.equal(joined[0].summary, crash.summary);
  assert.deepEqual(JSON.parse(joined[0].diagnostics), session.diagnostics);
  sql.close();
});
