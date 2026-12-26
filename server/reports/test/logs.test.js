import test from "node:test";
import assert from "node:assert/strict";
import { gzipSync } from "node:zlib";
import worker from "../src/index.js";
import { BLOCK_DAY_LOGS, DAY_LOGS, LOG_ROWS, MAX_LOG_GZ, MAX_TOTAL_LOG_BYTES } from "../src/logs.js";
import { validate, Invalid } from "../src/validate.js";
import { good } from "./fixture.js";
import { d1 } from "./sqlite-fixture.js";

const ID = "0123456789abcdef0123456789abcdef";
const OTHER = "fedcba9876543210fedcba9876543210";
const TODAY = new Date().toISOString().slice(0, 10);

/** A database with [sessions] ({ log_id, day, bytes }), each under a report of its day. */
function dbWith(sessions) {
  const db = d1();
  for (const s of sessions) {
    const { lastInsertRowid: id } = db.raw.prepare("INSERT INTO reports (install, day, app) VALUES ('i', ?, '0.2.18')").run(s.day);
    db.raw.prepare("INSERT INTO sessions (report, md5, ended, log_id, log_bytes) VALUES (?, 'm', 'quit', ?, ?)").run(id, s.log_id, s.bytes ?? null);
  }
  return db;
}
const sum = (e) => e.DB.raw.prepare("SELECT coalesce(sum(log_bytes), 0) AS v FROM sessions").get().v;
const total = (e) => e.DB.raw.prepare("SELECT value AS v FROM totals WHERE name = 'log_bytes'").get()?.v;
const dayRow = (e) => e.DB.raw.prepare("SELECT * FROM days WHERE day = ?").get(TODAY);

function fakeR2() {
  const objects = new Map();
  return { objects, async put(k, v) { objects.set(k, new Uint8Array(v)); }, async delete(k) { objects.delete(k); } };
}

const LOG = gzipSync(Buffer.from("11-24 09:25:29.030 13115 13315 I joey64host: Joey64 0.2.7 on RG 476H\n".repeat(50)));

function post(id, body = LOG, ip = "203.0.113.7") {
  return new Request(`https://x/v1/log?id=${id}`, {
    method: "POST", body, headers: { "content-type": "application/gzip", "content-length": String(body.length), "cf-connecting-ip": ip },
  });
}

function env(sessions) { return { DB: dbWith(sessions), LOGS: fakeR2() }; }

test("a session's log is stored under its report's day and counted once", async () => {
  const e = env([{ log_id: ID, day: TODAY }]);
  const res = await worker.fetch(post(ID), e);
  assert.equal(res.status, 204);
  const key = `logs/${TODAY}/${ID}.log.gz`;
  assert.deepEqual([...e.LOGS.objects.keys()], [key]);
  const row = e.DB.raw.prepare("SELECT log_bytes, log_key FROM sessions").get();
  assert.equal(row.log_bytes, LOG.length);
  assert.equal(row.log_key, key);
  assert.equal((await worker.fetch(post(ID), e)).status, 409);
});

test("ids no session has, bad ids, junk and old sessions are refused", async () => {
  const e = env([{ log_id: ID, day: "2026-01-01" }]);
  assert.equal((await worker.fetch(post(OTHER), e)).status, 404);
  assert.equal((await worker.fetch(post("nope"), e)).status, 400);
  assert.equal((await worker.fetch(post(ID), e)).status, 410);
  const e2 = env([{ log_id: ID, day: TODAY }]);
  assert.equal((await worker.fetch(post(ID, Buffer.from("plain text, not gzip, long enough to check")), e2)).status, 400);
  assert.equal((await worker.fetch(post(ID, Buffer.alloc(MAX_LOG_GZ + 1, 0x1f)), e2)).status, 413);
  assert.equal(e2.LOGS.objects.size, 0);
  assert.equal((await worker.fetch(new Request(`https://x/v1/log?id=${ID}`), e2)).status, 405);
});

test("one address block gets its day's share of logs", async () => {
  const ids = Array.from({ length: BLOCK_DAY_LOGS + 1 }, (_, i) => i.toString(16).padStart(32, "0"));
  const e = env(ids.map((id) => ({ log_id: id, day: TODAY })));
  for (const id of ids.slice(0, BLOCK_DAY_LOGS)) assert.equal((await worker.fetch(post(id), e)).status, 204);
  const res = await worker.fetch(post(ids[BLOCK_DAY_LOGS]), e);
  assert.equal(res.status, 429);
  assert.ok(Number(res.headers.get("retry-after")) >= 60);
  assert.equal((await worker.fetch(post(ids[BLOCK_DAY_LOGS], LOG, "198.51.100.9"), e)).status, 204);
});

test("a session event's logId is checked", () => {
  const r = good();
  const s = r.events.find((e) => e.type === "session");
  s.logId = ID;
  const v = validate(r);
  const vs = v.events.find((e) => e.type === "session");
  assert.equal(vs.log_id, ID);
  s.logId = "ABC";
  assert.throws(() => validate(r), Invalid);
});

test("the running total is the real sum after uploads, repeats and refusals", async () => {
  // Two sessions of one process share an id, and so a log: both rows are filled, and the sum counts both.
  const e = env([{ log_id: ID, day: TODAY }, { log_id: ID, day: TODAY }, { log_id: OTHER, day: TODAY }, { log_id: "a", day: TODAY, bytes: 5000 }]);
  assert.equal(total(e), undefined);
  assert.equal((await worker.fetch(post(ID), e)).status, 204);
  assert.equal(total(e), 5000 + 2 * LOG.length, "the first log made the row from the real sum");
  assert.equal((await worker.fetch(post(ID), e)).status, 409);
  assert.equal((await worker.fetch(post(OTHER, Buffer.from("not gzip, but long enough to be looked at")), e)).status, 400);
  assert.equal((await worker.fetch(post(OTHER), e)).status, 204);
  assert.equal(total(e), sum(e));
  assert.equal(dayRow(e).logs, 2);
  assert.equal(dayRow(e).written, 2 * LOG_ROWS);
});

test("two uploads of the same log at once count once", async () => {
  const e = env([{ log_id: ID, day: TODAY }]);
  // Both are past the "have it" check before either writes.
  let waiting = 0, go;
  const both = new Promise((r) => { go = r; });
  const put = e.LOGS.put.bind(e.LOGS);
  e.LOGS.put = async (...a) => { if (++waiting === 2) go(); await both; return put(...a); };
  const res = await Promise.all([worker.fetch(post(ID), e), worker.fetch(post(ID), e)]);
  assert.deepEqual(res.map((r) => r.status), [204, 204]);
  assert.equal(sum(e), LOG.length);
  assert.equal(total(e), sum(e));
});

test("a batch that fails leaves the total, the day and the bucket as they were", async () => {
  const e = env([{ log_id: ID, day: TODAY }, { log_id: OTHER, day: TODAY }]);
  await worker.fetch(post(OTHER), e);
  const before = total(e);
  // The last statement of the batch, after the total and the session were written.
  e.DB.refuse = (sql) => (sql.startsWith("UPDATE days SET written") ? "disk I/O error" : null);
  await assert.rejects(worker.fetch(post(ID), e));
  assert.equal(total(e), before);
  assert.equal(sum(e), before);
  assert.equal(dayRow(e).logs, 1);
  assert.equal(e.LOGS.objects.size, 1);
  e.DB.refuse = () => null;
  assert.equal((await worker.fetch(post(ID), e)).status, 204);
  assert.equal(total(e), sum(e));
});

test("the storage cap and the day's cap read the kept counts", async () => {
  const e = env([{ log_id: ID, day: TODAY }]);
  e.DB.raw.prepare("INSERT INTO totals VALUES ('log_bytes', ?)").run(MAX_TOTAL_LOG_BYTES - LOG.length + 1);
  const full = await worker.fetch(post(ID), e);
  assert.equal(full.status, 429);
  assert.equal(await full.text(), "storage full");
  e.DB.raw.exec("UPDATE totals SET value = 0");
  e.DB.raw.prepare("INSERT INTO days (day, written, bytes, salt, logs) VALUES (?, 0, 0, 's', ?) ON CONFLICT (day) DO UPDATE SET logs = excluded.logs").run(TODAY, DAY_LOGS);
  const day = await worker.fetch(post(ID), e);
  assert.equal(day.status, 429);
  assert.equal(await day.text(), "full for today");
  e.DB.raw.prepare("UPDATE days SET logs = ?").run(DAY_LOGS - 1);
  assert.equal((await worker.fetch(post(ID), e)).status, 204);
});

test("a report with a longest freeze line and one without both arrive, their logs unchanged", async () => {
  const old = "I joey64host: stats: 59.0 emu fps, run 30.1 ms\nI joey64host: slow frames: 12.0 s 45.0 ms\nI joey64host: clocks: cpu 1843/3187, gpu 401/680\n...\nline 201";
  const line = "I joey64host: longest freeze: 350 ms at 123 s, graphics chip: processor 28, graphics chip 310, code ?, shaders ?, picture 4, " +
    "saving 0, sound 0, other 8 ms; loop 360, frame 349, 3 sound gaps; starting; just resumed";
  const db = d1();
  for (const [ip, log] of [["203.0.113.7", old], ["203.0.114.8", old.replace("\n...", `\n${line}\n...`)]]) {
    const session = { ...good().events[0], log };
    const r = await worker.fetch(new Request("https://x/v1/report", {
      method: "POST", body: JSON.stringify(good([session])), headers: { "content-type": "application/json", "cf-connecting-ip": ip },
    }), { DB: db, LOGS: fakeR2() });
    assert.equal(r.status, 204);
  }
  const logs = db.raw.prepare("SELECT log FROM sessions ORDER BY report").all().map((x) => x.log);
  assert.deepEqual(logs, [old, old.replace("\n...", `\n${line}\n...`)]);
});
