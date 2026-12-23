// Runs inside the local Worker runtime, for local-reads.sh (local-reads.mjs starts it): D1's own counts for a day's posts.
import oldWorker from "../.wrangler/reads/old/src/index.js";
import newWorker from "../src/index.js";
import { rowsOf } from "../src/store.js";
import { validate } from "../src/validate.js";
import { good } from "./fixture.js";

let env, mode, TIMES, LOG, out = [];
const say = (l) => out.push(l);
const assert = {
  ok(v, m) { if (!v) throw new Error("not so: " + (m ?? "")); },
  equal(a, b, m) { if (a !== b) throw new Error(`${a} is not ${b}: ${m ?? ""}`); },
};

export default {
  async fetch(request, e) {
    const q = new URL(request.url).searchParams;
    env = e; mode = q.get("mode"); TIMES = Number(q.get("times"));
    const gz = new Blob(["12-23 09:25:29.030 13115 13315 I joey64host: a line of a log\n".repeat(60)]).stream().pipeThrough(new CompressionStream("gzip"));
    LOG = new Uint8Array(await new Response(gz).arrayBuffer());
    try { await main(); } catch (x) { say(`  FAILED: ${x.stack}`); return new Response(out.join("\n"), { status: 500 }); }
    return new Response(out.join("\n"));
  },
};

/** env.DB with D1's meta added up: what the live database would bill. */
function counted(DB) {
  const n = { read: 0, written: 0 };
  const add = (r) => { n.read += r.meta.rows_read; n.written += r.meta.rows_written; return r; };
  const wrap = (s) => ({
    s, bind: (...a) => wrap(s.bind(...a)),
    run: async () => add(await s.run()), all: async () => add(await s.all()),
    first: async (col) => { const row = add(await s.all()).results[0] ?? null; return row && col ? row[col] : row; },
  });
  return { n, prepare: (sql) => wrap(DB.prepare(sql)), batch: async (l) => (await DB.batch(l.map((x) => x.s))).map(add) };
}
async function cost(worker, req) {
  const DB = counted(env.DB);
  const res = await worker.fetch(req, { DB, LOGS: env.LOGS, STATES: env.STATES });
  return { status: res.status, ...DB.n };
}
async function script(sql) {
  const n = { read: 0, written: 0 };
  const list = sql.replace(/--[^\n]*/g, "").split(";").map((s) => s.trim()).filter(Boolean);
  for (const r of await env.DB.batch(list.map((s) => env.DB.prepare(s)))) { n.read += r.meta.rows_read; n.written += r.meta.rows_written; }
  return n;
}
const one = async (sql) => Object.values((await env.DB.prepare(sql).all()).results[0])[0];

const TODAY = new Date().toISOString().slice(0, 10);
const HEX = "lower(hex(randomblob(16)))";
const upTo = (n) => `WITH RECURSIVE c(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM c WHERE i < ${n})`;
/** 5,000 reports over 45 days before today, 7,000 sessions (2,000 with a log), and the other tables as full as live. */
async function seed() {
  await script(`${upTo(5000)} INSERT INTO reports (id, install, day, app) SELECT i, ${HEX}, date('now', '-' || (45 - i * 44 / 5000) || ' days'), '0.2.18' FROM c;
    ${upTo(7000)} INSERT INTO sessions (report, md5, ended, seconds, settings, event_id, log_id, log_bytes, log_key) SELECT 1 + i * 4999 / 7000, ${HEX}, 'quit', 600, '{}', ${HEX}, CASE WHEN i > 4500 THEN ${HEX} END,
      CASE WHEN i > 5000 THEN 40000 + i END, CASE WHEN i > 5000 THEN 'logs/' || date('now', '-5 days') || '/' || i END FROM c;
    ${upTo(3000)} INSERT INTO covers (report, md5, kind) SELECT i, ${HEX}, 'none' FROM c;
    ${upTo(2500)} INSERT INTO library_scans (report) SELECT i FROM c;
    ${upTo(300)} INSERT INTO crashes (report, where_, summary, event_id) SELECT i, 'core', 'x', ${HEX} FROM c;
    ${upTo(300)} INSERT INTO imports (report, source) SELECT i, 'fz' FROM c;
    ${upTo(100)} INSERT INTO start_failures (report, md5, why) SELECT i, ${HEX}, 'refused' FROM c;
    ${upTo(280)} INSERT INTO states (day, md5, kind, app, state_bytes, save_bytes, r2_key) SELECT date('now', '-9 days'), ${HEX}, 'gameplay', '0.2', 1, 1, 'k' || i FROM c;
    INSERT INTO days (day, written, bytes, salt) VALUES (date('now', '-1 day'), 9000, 9, 's');
    ${upTo(330)} INSERT INTO posters (day, who, written, bytes) SELECT date('now', '-1 day'), ${HEX}, 9, 9 FROM c;
    ${upTo(330)} INSERT INTO logs_sent (day, who) SELECT date('now', '-1 day'), ${HEX} FROM c`);
}

const uuid = () => crypto.randomUUID();
const hex = () => uuid().replaceAll("-", "");
const ip = (i) => `10.${i >> 8}.${i & 255}.7`;
const S = good().events[0], COVER = good().events[1], CRASH = good().events[3], IMPORT = good().events[4];
const LIB = { type: "library", folders: 1, foldersSkipped: 0, files: 3, games: 2, notRoms: 1, failed: 0, otherFiles: 1, names: "{}" };
/** Report [i] of a day, with 2026-12-23's mix: of 380, 496 sessions, 178 covers, 277 library scans, 28 imports, 25 crashes. */
function report(i, ids) {
  const session = () => { const logId = hex(); if (i % 380 < 330) ids.push(logId); return { ...S, eventId: hex(), logId }; };
  const ev = [{ ...S, eventId: hex() }];
  if (i % 380 < 330) ev[0] = session();
  if (i % 380 < 116) ev.push({ ...S, eventId: hex() });
  if (i % 380 >= 202) ev.push(COVER);
  if (i % 380 < 277) ev.push(LIB);
  if (i % 380 < 28) ev.push(IMPORT);
  if (i % 380 < 25) ev.push({ ...CRASH, eventId: hex() });
  return { ...good(ev), install: uuid() };
}
const post = (body, i) => new Request("https://x/v1/report", { method: "POST", body: JSON.stringify(body), headers: { "cf-connecting-ip": ip(i) } });
const log = (id, i) => new Request(`https://x/v1/log?id=${id}`, { method: "POST", body: LOG, headers: { "cf-connecting-ip": ip(i) } });

/** Runs [list] through [fn], 32 at a time. */
async function pool(list, fn) {
  const out = []; let at = 0;
  await Promise.all(Array.from({ length: 32 }, async () => { while (at < list.length) { const i = at++; out[i] = await fn(list[i], i); } }));
  return out;
}
const sum = (l, k) => l.reduce((a, x) => a + x[k], 0);
const n = (x) => Math.round(x).toLocaleString("en-US");
const line = (what, l) => say(`  ${what}: ${n(l.length)}, rows read ${n(sum(l, "read") / l.length)} each, ${n(sum(l, "read"))} in all; written ${(sum(l, "written") / l.length).toFixed(1)} each, ${n(sum(l, "written"))} in all`);
const totals = async () => ({ kept: await one("SELECT value FROM totals WHERE name = 'log_bytes'"), real: await one("SELECT sum(log_bytes) FROM sessions"),
  logs: await one(`SELECT logs FROM days WHERE day = '${TODAY}'`), sent: await one(`SELECT count(*) FROM logs_sent WHERE day = '${TODAY}'`) });

async function day(worker) {
  const ids = [], bodies = Array.from({ length: 380 * TIMES }, (_, i) => report(i, ids));
  const reports = await pool(bodies, (b, i) => cost(worker, post(b, i)));
  const logs = await pool(ids, (id, i) => cost(worker, log(id, i)));
  assert.ok(reports.every((r) => r.status === 204));
  const taken = logs.filter((r) => r.status === 204), full = logs.filter((r) => r.status === 429);
  assert.equal(taken.length + full.length, logs.length);
  const DB = counted(env.DB);
  await worker.scheduled({ scheduledTime: Date.now() }, { DB, LOGS: env.LOGS, STATES: env.STATES });
  line("reports", reports); line("logs taken", taken);
  if (full.length) line("logs refused (3,000 a day)", full);
  line("daily cleanup", [DB.n]);
  const all = [...reports, ...logs, DB.n], r = sum(all, "read"), w = sum(all, "written");
  say(`  DAY: rows read ${n(r)} (${(r / 5e4).toFixed(1)}% of 5,000,000), written ${n(w)} (${(w / 1e3).toFixed(1)}% of 100,000)`);
  return { bodies, reports };
}

async function main() {
  await script(mode === "new" ? env.SCHEMA : env.OLD_SCHEMA);
  await seed();
  if (mode !== "rollout") {
    if (mode === "new") await script(env.RECOUNT.replace("UPDATE totals SET value = (", "INSERT OR REPLACE INTO totals SELECT 'log_bytes', (").replace(" WHERE name = 'log_bytes'", ""));
    say(`${mode} Worker, ${TIMES}x today's traffic`);
    const { bodies, reports } = await day(mode === "new" ? newWorker : oldWorker);
    if (mode === "new") {
      const t = await totals();
      assert.equal(t.kept, t.real); assert.equal(t.logs, t.sent);
      // rowsOf is what the day's cap counts: D1's own count, but for the first posts, which delete yesterday's too.
      for (let i = 20; i < bodies.length; i++) assert.equal(reports[i].written, rowsOf(validate(bodies[i])), `report ${i}`);
      say("  rowsOf is D1's own count for every report");
    }
    const DB = counted(env.DB);
    await DB.prepare("SELECT count(*) AS n FROM sessions WHERE report = 4000").first();
    say(`  one report's sessions looked up: ${n(DB.n.read)} rows read`);
    const DEL = counted(env.DB);
    const { id } = await env.DB.prepare("INSERT INTO reports (install, day, app) VALUES ('x', '2026-12-01', 'x') RETURNING id").first();
    await DEL.prepare("DELETE FROM reports WHERE id = ?").bind(id).run();
    say(`  a report row deleted: ${n(DEL.n.read)} rows read`);
  } else {
    say("rollout order");
    const step = async (what, worker, k, from) => {
      const ids = [], bodies = Array.from({ length: k }, (_, i) => report(i, ids));
      const a = await pool(bodies, (b, i) => cost(worker, post(b, from + i))), b = await pool(ids, (id, i) => cost(worker, log(id, from + i)));
      assert.ok([...a, ...b].every((r) => r.status === 204), what);
      say(`  ${what}: ${k} reports and ${ids.length} logs, all 204`);
    };
    const show = async (what, exact) => {
      const t = await totals();
      say(`  ${what}: total ${n(t.kept)}, real sum ${n(t.real)}; day's logs ${t.logs}, really ${t.sent}`);
      if (exact) { assert.equal(t.kept, t.real); assert.equal(t.logs, t.sent); }
      return t;
    };
    const cleanup = (w) => w.scheduled({ scheduledTime: Date.now() }, { DB: env.DB, LOGS: env.LOGS, STATES: env.STATES });
    await step("old Worker, old schema", oldWorker, 40, 0);
    const m = await script(env.MIGRATION);
    say(`  migration 0020: ${n(m.read)} rows read, ${n(m.written)} written`);
    await show("after the migration", true);
    await step("old Worker, new schema (the gap)", oldWorker, 40, 100);
    const gap = await show("after the gap");
    assert.ok(gap.kept < gap.real && gap.logs < gap.sent, "the gap's logs are missing from the counts");
    await step("new Worker", newWorker, 40, 200);
    const after = await show("before the recount");
    assert.equal(after.real - after.kept, gap.real - gap.kept, "the new Worker adds exactly its own");
    const c = await script(env.RECOUNT);
    say(`  recount: ${n(c.read)} rows read, ${n(c.written)} written`);
    await show("after the recount", true);
    await step("new Worker", newWorker, 40, 300);
    await show("new Worker goes on", true);
    await step("rolled back: old Worker, new schema", oldWorker, 40, 400);
    await cleanup(oldWorker);
    await show("after the rollback");
    await step("new Worker again", newWorker, 40, 500);
    await cleanup(newWorker);
    const t = await show("after the next daily cleanup, no recount");
    assert.equal(t.kept, t.real);
    await script("DROP INDEX sessions_report; DROP TABLE totals; ALTER TABLE days DROP COLUMN logs");
    await step("schema undone, old Worker", oldWorker, 40, 600);
  }
}
