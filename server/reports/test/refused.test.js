import test from "node:test";
import assert from "node:assert/strict";
import { gzipSync } from "node:zlib";
import worker from "../src/index.js";
import { refusedFor, secondsToMidnight } from "../src/refused.js";
import { good } from "./fixture.js";
import { d1 } from "./sqlite-fixture.js";

// D1's own words (developers.cloudflare.com/d1/observability/debug-d1, read 2026-12-23).
const limit = (what) => `D1_ERROR: Your account has exceeded D1's free tier daily row ${what} limit. Upgrade to a paid plan or wait until tomorrow (midnight UTC) to continue.`;
const TODAY = new Date().toISOString().slice(0, 10);
const ID = "0123456789abcdef0123456789abcdef";
const LOG = gzipSync(Buffer.from("a line of a log\n".repeat(50)));
const isWrite = (sql) => !sql.startsWith("SELECT");

const report = () => new Request("https://x/v1/report", { method: "POST", body: JSON.stringify(good()), headers: { "cf-connecting-ip": "1.2.3.4" } });
const log = () => new Request(`https://x/v1/log?id=${ID}`, { method: "POST", body: LOG, headers: { "cf-connecting-ip": "1.2.3.4" } });
const bucket = () => { const m = new Map(); return { m, put: async (k, v) => { m.set(k, v); }, delete: async (k) => { m.delete(k); } }; };

function env() {
  const DB = d1();
  DB.raw.exec(`INSERT INTO reports (id, install, day, app) VALUES (1, 'i', '${TODAY}', '0.2.18'); INSERT INTO sessions (report, md5, ended, log_id) VALUES (1, 'm', 'quit', '${ID}')`);
  return { DB, LOGS: bucket() };
}

/** What the app looks at: 503 keeps it; Retry-After; and a body ending in "today" would be our own day's limit. */
async function check(res, atLeast, atMost) {
  assert.equal(res.status, 503);
  const wait = Number(res.headers.get("retry-after"));
  assert.ok(wait >= atLeast && wait <= atMost, `retry-after ${wait}`);
  assert.ok(!(await res.text()).trim().endsWith("today"));
}

for (const what of ["read", "write"]) {
  for (const [name, req] of [["report", report], ["log", log]]) {
    test(`D1's daily ${what} limit: a ${name} gets a 503 until 00:00 UTC and nothing is kept`, async () => {
      const e = env();
      e.DB.refuse = (sql) => (what === "read" || isWrite(sql) ? limit(what) : null);
      const left = secondsToMidnight();
      await check(await worker.fetch(req(), e), Math.max(60, left - 5), left + 5);
      const n = (t) => e.DB.raw.prepare(`SELECT count(*) AS n FROM ${t}`).get().n;
      assert.equal(n("reports"), 1);
      assert.equal(n("logs_sent"), 0);
      assert.equal(e.LOGS.m.size, 0);
      // The limit is over: the same post is taken.
      e.DB.refuse = () => null;
      assert.equal((await worker.fetch(req(), e)).status, 204);
    });
  }
}

test("the limit reached between a report's row and its events: a 503, and the next try stores it all", async () => {
  const e = env();
  let row = false;
  e.DB.refuse = (sql) => { if (row && isWrite(sql)) return limit("write"); if (sql.startsWith("INSERT INTO reports")) row = true; return null; };
  await check(await worker.fetch(report(), e), 60, 86400);
  assert.equal(e.DB.raw.prepare("SELECT count(*) AS n FROM sessions").get().n, 1);
  e.DB.refuse = () => null;
  assert.equal((await worker.fetch(report(), e)).status, 204);
  assert.equal(e.DB.raw.prepare("SELECT count(*) AS n FROM sessions").get().n, 2);
});

test("D1 overloaded or gone for a moment: a 503 for ten minutes", async () => {
  for (const m of ["D1_ERROR: D1 DB is overloaded. Too many requests queued.", "D1_ERROR: Network connection lost."]) {
    const e = env();
    e.DB.refuse = () => m;
    await check(await worker.fetch(report(), e), 600, 600);
  }
});

test("our own mistakes stay errors", async () => {
  for (const m of ["D1_ERROR: no such column: x: SQLITE_ERROR", "D1_ERROR: FOREIGN KEY constraint failed: SQLITE_CONSTRAINT", "D1_TYPE_ERROR: Type 'undefined' not supported", "x is not a function"]) {
    const e = env();
    e.DB.refuse = () => m;
    await assert.rejects(worker.fetch(report(), e));
  }
});

test("the wait runs to 00:00 UTC, a minute at least", () => {
  assert.equal(refusedFor(new Error(limit("read")), new Date("2026-12-23T22:00:00Z")), 7200);
  assert.equal(refusedFor(new Error(limit("write")), new Date("2026-12-23T23:59:50Z")), 60);
  assert.equal(refusedFor(new Error("other")), null);
});
