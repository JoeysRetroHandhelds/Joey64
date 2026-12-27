import test from "node:test";
import assert from "node:assert/strict";
import { gzipSync } from "node:zlib";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import worker from "../src/index.js";
import { cleanup } from "../src/cleanup.js";
import { BLOCK_DAY_PROBLEMS, DAY_PROBLEMS, MAX_PICTURE, MAX_PROBLEM_LOG, MAX_TOTAL_PROBLEM_BYTES } from "../src/problem.js";
import { d1 } from "./sqlite-fixture.js";

const TODAY = new Date().toISOString().slice(0, 10);
const PNG = Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.alloc(200, 7)]);
const LOG = gzipSync(Buffer.from("a line of the log\n".repeat(40)));
const id = (n) => n.toString(16).padStart(32, "0");

const facts = (n = 1, more = {}) => ({
  format: 1, id: id(n), what: "picture", app: "0.2.19", core: "main a457ebbb",
  device: { maker: "AYN", model: "Thor", soc: "SM8650", gpu: "Adreno 750", driver: "system 0762.10", android: 34, board: "pineapple", hardware: "qcom" },
  md5: "9feee5da895fb2e115bb15d1c4a9f906", header: "NMQE", title: "Paper Mario (USA)", renderer: "parallel", scale: 1.5, driverId: "system",
  settings: { "video.resolution": "1.5" }, ...more,
});
function bucket() {
  const objects = new Map();
  return {
    objects,
    async put(k, v) { objects.set(k, new Uint8Array(v)); },
    async delete(k) { for (const x of [k].flat()) objects.delete(x); },
    async list({ prefix, delimiter }) {
      const all = [...objects.keys()].filter((k) => k.startsWith(prefix));
      if (delimiter) return { delimitedPrefixes: [...new Set(all.map((k) => prefix + k.slice(prefix.length).split("/")[0] + "/"))], truncated: false };
      return { objects: all.map((key) => ({ key })), truncated: false };
    },
  };
}
const env = () => ({ DB: d1(), LOGS: bucket() });
function post(f, { picture = PNG, log = LOG, ip = "203.0.113.7" } = {}) {
  const form = new FormData();
  if (f !== undefined) form.set("facts", typeof f === "string" ? f : JSON.stringify(f));
  if (picture) form.set("picture", new Blob([picture]), "picture");
  if (log) form.set("log", new Blob([log]), "log");
  return new Request("https://x/v1/problem", { method: "POST", body: form, headers: { "cf-connecting-ip": ip } });
}
const rows = (e) => e.DB.raw.prepare("SELECT * FROM problems ORDER BY id").all();
const total = (e) => e.DB.raw.prepare("SELECT value AS v FROM totals WHERE name = 'problem_bytes'").get()?.v;

test("a problem is stored once, with its picture and log beside it", async () => {
  const e = env();
  assert.equal((await worker.fetch(post(facts()), e)).status, 204);
  const [r] = rows(e);
  assert.equal(r.what, "picture"); assert.equal(r.title, "Paper Mario (USA)"); assert.equal(r.scale, 1.5); assert.equal(r.model, "Thor");
  assert.equal(r.settings, '{"video.resolution":"1.5"}');
  assert.match(r.picture_key, new RegExp(`^problems/${TODAY}/${id(1)}-[0-9a-f]{8}\\.png$`));
  assert.deepEqual([...e.LOGS.objects.keys()].sort(), [r.log_key, r.picture_key].sort());
  assert.equal(total(e), PNG.length + LOG.length);
  assert.equal((await worker.fetch(post(facts()), e)).status, 409);
  assert.equal(rows(e).length, 1); assert.equal(e.LOGS.objects.size, 2);
});

test("no picture and no log is fine", async () => {
  const e = env();
  assert.equal((await worker.fetch(post(facts(), { picture: null, log: null }), e)).status, 204);
  const [r] = rows(e);
  assert.equal(r.picture_key, null); assert.equal(r.picture_bytes, 0); assert.equal(r.log_key, null); assert.equal(e.LOGS.objects.size, 0);
});

test("nothing but the known fields gets in", async () => {
  const e = env();
  const bad = [undefined, "not json", "[]", facts(1, { what: "my own words" }), facts(1, { id: "x" }), facts(1, { md5: "nope" }),
    facts(1, { title: "a\u0007b" }), facts(1, { title: "x".repeat(201) }), facts(1, { device: null }), facts(1, { format: 2 }),
    facts(1, { settings: { a: { b: 1 } } }), facts(1, { app: undefined })];
  for (const f of bad) assert.equal((await worker.fetch(post(f), e)).status, 400, JSON.stringify(f));
  assert.equal((await worker.fetch(post(facts(1, { settings: Object.fromEntries([...Array(200)].map((_, i) => ["k" + i, "v".repeat(60)])) })), e)).status, 413);
  assert.equal((await worker.fetch(post(facts(), { picture: Buffer.from("<html><script>alert(1)</script></html>") }), e)).status, 400);
  assert.equal((await worker.fetch(post(facts(), { log: Buffer.from("plain text") }), e)).status, 400);
  assert.equal((await worker.fetch(post(facts(), { picture: Buffer.concat([PNG, Buffer.alloc(MAX_PICTURE)]) }), e)).status, 413);
  assert.equal((await worker.fetch(post(facts(), { log: Buffer.concat([LOG, Buffer.alloc(MAX_PROBLEM_LOG)]) }), e)).status, 413);
  assert.equal((await worker.fetch(new Request("https://x/v1/problem"), e)).status, 405);
  assert.equal(rows(e).length, 0); assert.equal(e.LOGS.objects.size, 0);
  // An unknown field is left out, not kept.
  assert.equal((await worker.fetch(post(facts(2, { note: "hello", install: "me" })), e)).status, 204);
  assert.ok(!JSON.stringify(rows(e)).includes("hello"));
});

test("an address block, the day and the storage have their limits", async () => {
  const e = env();
  for (let i = 0; i < BLOCK_DAY_PROBLEMS; i++) assert.equal((await worker.fetch(post(facts(i + 1), { ip: `203.0.113.${i}` }), e)).status, 204);
  const no = await worker.fetch(post(facts(50)), e);
  assert.equal(no.status, 429); assert.ok(Number(no.headers.get("retry-after")) > 0);
  assert.equal((await worker.fetch(post(facts(51), { ip: "198.51.100.1" }), e)).status, 204);
  const ins = e.DB.raw.prepare("INSERT INTO problems (day, problem_id, what, app, md5) VALUES (?, ?, 'other', 'a', 'm')");
  for (let i = 0; i < DAY_PROBLEMS; i++) ins.run(TODAY, "fill" + i);
  assert.equal((await worker.fetch(post(facts(52), { ip: "192.0.2.1" }), e)).status, 429);
  const f = env();
  await worker.fetch(post(facts(1)), f);
  f.DB.raw.prepare("UPDATE totals SET value = ? WHERE name = 'problem_bytes'").run(MAX_TOTAL_PROBLEM_BYTES);
  assert.equal((await worker.fetch(post(facts(2)), f)).status, 429);
  assert.equal(rows(f).length, 1);
});

test("posts at the same moment can't pass a limit together", async () => {
  const e = env();
  for (let i = 0; i < BLOCK_DAY_PROBLEMS - 1; i++) assert.equal((await worker.fetch(post(facts(i + 1)), e)).status, 204);
  const both = await Promise.all([50, 51, 52].map((n) => worker.fetch(post(facts(n)), e)));
  assert.deepEqual(both.map((r) => r.status).sort(), [204, 429, 429]);
  assert.equal(rows(e).length, BLOCK_DAY_PROBLEMS); assert.equal(e.LOGS.objects.size, 2 * BLOCK_DAY_PROBLEMS);
  assert.equal(total(e), BLOCK_DAY_PROBLEMS * (PNG.length + LOG.length));
});

test("a body in chunks is stopped at the limit", async () => {
  const e = env();
  let sent = 0;
  const body = new ReadableStream({ pull(c) { sent++; c.enqueue(new Uint8Array(256 * 1024)); } });
  const no = await worker.fetch(new Request("https://x/v1/problem", { method: "POST", body, duplex: "half",
    headers: { "content-type": "multipart/form-data; boundary=x", "cf-connecting-ip": "203.0.113.7" } }), e);
  assert.equal(no.status, 413); assert.ok(sent < 20);
  assert.equal((await worker.fetch(post(facts(1, { settings: Object.fromEntries([...Array(50)].map((_, i) => ["k" + i, "\u00e9".repeat(60)])) })), e)).status < 500, true);
});

test("a database that refuses keeps no files, and the app hears to try again", async () => {
  const e = env();
  e.DB.refuse = (sql) => (/INSERT INTO problems/.test(sql) ? "D1_ERROR: over the daily limit" : null);
  const no = await worker.fetch(post(facts()), e);
  assert.equal(no.status, 503); assert.ok(Number(no.headers.get("retry-after")) > 0);
  assert.equal(e.LOGS.objects.size, 0);
});

test("ninety days, then the row, the picture and the log go; the address hash after its day", async () => {
  const e = env();
  await worker.fetch(post(facts(1)), e);
  await worker.fetch(post(facts(2)), e);
  const old = "2026-01-02", key = `problems/${old}/x`;
  e.DB.raw.prepare("UPDATE problems SET day = ?, picture_key = ?, log_key = ? WHERE problem_id = ?").run(old, key + ".png", key + ".log.gz", id(1));
  for (const x of [".png", ".log.gz"]) await e.LOGS.put(key + x, PNG);
  const later = new Date(Date.parse(TODAY) + 86400000);
  const out = await cleanup(e, later);
  assert.equal(out.problems, 1);
  assert.deepEqual(rows(e).map((r) => [r.problem_id, r.who]), [[id(2), null]]);
  assert.ok(![...e.LOGS.objects.keys()].some((k) => k.includes(old)));
  assert.equal(total(e), PNG.length + LOG.length);
});

test("the cleanup does the rest on a database without the table", async () => {
  const e = env();
  e.DB.raw.exec("DROP TABLE problems");
  const out = await cleanup(e, new Date());
  assert.equal(out.problems, 0);
});

test("0022 runs before or after 0021, and gives the schema's table", () => {
  const sql = (f) => readFileSync(new URL("../" + f, import.meta.url), "utf8");
  const columns = (db) => db.prepare("PRAGMA table_info(problems)").all().map((c) => `${c.name} ${c.type}`);
  const want = new DatabaseSync(":memory:"); want.exec(sql("schema.sql"));
  for (const order of [["0021-hdr", "0022-problems"], ["0022-problems", "0021-hdr"]]) {
    const db = new DatabaseSync(":memory:");
    db.exec("CREATE TABLE reports (id INTEGER PRIMARY KEY)");
    for (const m of order) db.exec(sql(`migrations/${m}.sql`));
    assert.deepEqual(columns(db), columns(want));
    assert.ok(db.prepare("PRAGMA table_info(reports)").all().some((c) => c.name === "hdr"));
  }
});
