// POST /v1/problem: one problem a player reported from the pause menu (Report a problem). They pick what is wrong from
// a list, there is nothing to type; the picture can be left out. Independent of Send reports: one post, one problem.
//
// Body: multipart/form-data with facts (JSON, validate.js problem), and optionally picture (a PNG or JPEG of the game as it
// was when paused) and log (that play's cleaned log, gzipped). One row in problems; the files go to the private R2 bucket
// joey64-logs under problems/<day>/<id>, never served back. Everything here is data from strangers: it is only stored
// checked, and devtools/report-problems.py prints it as plain text. Kept 90 days (cleanup.js).
// Answers: 204 stored; 400 a bad field; 409 this problem is here already (sent); 413 too big; 429 with Retry-After when a
// limit is reached; 503 with Retry-After when D1 refuses.
import { blockOf, limiterKeyOf, scramble } from "./address.js";
import { today } from "./store.js";
import { secondsToMidnight } from "./refused.js";
import { Invalid, problem } from "./validate.js";

export const MAX_FACTS = 8 << 10;
export const MAX_PICTURE = 1 << 20;
export const MAX_PROBLEM_LOG = 1 << 20;
/** Problems one /24 or /64 can send in a day, and the whole server. */
export const BLOCK_DAY_PROBLEMS = 10;
export const DAY_PROBLEMS = 300;
/** All pictures and logs of problems: what the states (8 GB) and the session logs (1.5 GB) leave of R2's free 10 GB, less some. */
export const MAX_TOTAL_PROBLEM_BYTES = 400 << 20;
/** Rows one problem writes: its own with three index entries, the day's counts and the total. */
export const PROBLEM_ROWS = 6;

const PNG = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a];
const JPEG = [0xff, 0xd8, 0xff];
const GZIP = [0x1f, 0x8b, 0x08];
const COLUMNS = ["day", "problem_id", "what", "app", "core", "maker", "model", "soc", "gpu", "driver", "android", "board", "hardware",
  "md5", "header", "title", "renderer", "scale", "driver_id", "settings", "picture_key", "picture_bytes", "log_key", "log_bytes", "who"];

/** Sets the running total of the problems' files to the real sum: once a day by the cleanup, and when the row isn't there. */
export function recountProblems(db) {
  return db.prepare("INSERT INTO totals (name, value) SELECT 'problem_bytes', coalesce(sum(picture_bytes + log_bytes), 0) FROM problems WHERE true ON CONFLICT (name) DO UPDATE SET value = excluded.value");
}

async function total(db) {
  const read = () => db.prepare("SELECT value FROM totals WHERE name = 'problem_bytes'").first("value");
  const v = await read();
  if (v !== null && v !== undefined) return v;
  await recountProblems(db).run();
  return await read();
}

/** [f] is a file of the form that starts with [magic]. */
async function starts(f, magic) {
  const head = new Uint8Array(await f.slice(0, magic.length).arrayBuffer());
  return head.length === magic.length && magic.every((b, i) => head[i] === b);
}

/** The request's body, read to its end; null past [max] bytes, whatever its content-length says (the app sends it in chunks). */
async function bodyUpTo(request, max) {
  const parts = [];
  let n = 0;
  const reader = request.body?.getReader();
  while (reader) {
    const { done, value } = await reader.read();
    if (done) break;
    n += value.byteLength;
    if (n > max) { await reader.cancel().catch(() => {}); return null; }
    parts.push(value);
  }
  return new Blob(parts);
}

export async function handleProblem(request, env, text) {
  if (request.method !== "POST") return text(405, "POST only");
  const ip = request.headers.get("cf-connecting-ip") || "unknown";
  if (env.PER_IP) {
    const { success } = await env.PER_IP.limit({ key: limiterKeyOf(ip) });
    if (!success) return text(429, "slow down", { "retry-after": "60" });
  }
  const length = Number(request.headers.get("content-length") || "0");
  const most = MAX_FACTS + MAX_PICTURE + MAX_PROBLEM_LOG + 16 * 1024;
  if (length > most) return text(413, "too big");
  const type = request.headers.get("content-type") || "";
  if (!type.startsWith("multipart/form-data")) return text(400, "multipart only");

  let form;
  try {
    const body = await bodyUpTo(request, most);
    if (!body) return text(413, "too big");
    form = await new Response(await body.arrayBuffer(), { headers: { "content-type": type } }).formData();
  } catch { return text(400, "bad form"); }
  const facts = form.get("facts"), picture = form.get("picture"), log = form.get("log");
  if (typeof facts !== "string") return text(400, "no facts");
  if (new TextEncoder().encode(facts).length > MAX_FACTS) return text(413, "facts too big");
  let p;
  try { p = problem(JSON.parse(facts)); } catch (e) {
    if (e instanceof SyntaxError) return text(400, "facts not JSON");
    if (e instanceof Invalid) return text(400, e.message);
    throw e;
  }
  let ext = null;
  if (picture !== null) {
    if (typeof picture === "string") return text(400, "bad picture");
    if (picture.size > MAX_PICTURE) return text(413, "picture too big");
    ext = (await starts(picture, PNG)) ? "png" : (await starts(picture, JPEG)) ? "jpg" : null;
    if (!ext) return text(400, "picture not a PNG or JPEG");
  }
  if (log !== null) {
    if (typeof log === "string") return text(400, "bad log");
    if (log.size > MAX_PROBLEM_LOG) return text(413, "log too big");
    if (!(await starts(log, GZIP))) return text(400, "log not gzip");
  }

  const day = new Date().toISOString().slice(0, 10);
  // Before any file is written, so a second post of the same id never replaces the first one's.
  if (await env.DB.prepare("SELECT 1 AS n FROM problems WHERE problem_id = ?").bind(p.problem_id).first("n")) return text(409, "have it");
  const bytes = (picture?.size ?? 0) + (log?.size ?? 0);
  if ((await total(env.DB)) + bytes > MAX_TOTAL_PROBLEM_BYTES) return text(429, "storage full", { "retry-after": "86400" });
  const t = await today(env.DB, day);
  const full = { "retry-after": String(secondsToMidnight()) };
  const all = await env.DB.prepare("SELECT count(*) AS n FROM problems WHERE day = ?").bind(day).first("n");
  if (all >= DAY_PROBLEMS) return text(429, "full for today", full);
  const who = await scramble(t.salt, blockOf(ip));
  const mine = await env.DB.prepare("SELECT count(*) AS n FROM problems WHERE who = ? AND day = ?").bind(who, day).first("n");
  if (mine >= BLOCK_DAY_PROBLEMS) return text(429, "enough from this address today", full);

  // A key of our own, not the sender's id alone: two posts at once can't write over each other's files.
  const key = `problems/${day}/${p.problem_id}-${crypto.randomUUID().slice(0, 8)}`;
  const row = { ...p, day, who, picture_key: ext ? `${key}.${ext}` : null, picture_bytes: picture?.size ?? 0,
    log_key: log ? `${key}.log.gz` : null, log_bytes: log?.size ?? 0 };
  const files = [row.picture_key, row.log_key].filter(Boolean);
  try {
    if (ext) await env.LOGS.put(row.picture_key, await picture.arrayBuffer(), { httpMetadata: { contentType: ext === "png" ? "image/png" : "image/jpeg" } });
    if (log) await env.LOGS.put(row.log_key, await log.arrayBuffer(), { httpMetadata: { contentType: "application/gzip" } });
    // The limits again, in the insert itself: posts at the same moment all passed the look above.
    await env.DB.batch([
      env.DB.prepare(`INSERT INTO problems (${COLUMNS.join(", ")}) SELECT ${COLUMNS.map(() => "?").join(", ")}
        WHERE (SELECT count(*) FROM problems WHERE day = ?) < ? AND (SELECT count(*) FROM problems WHERE who = ? AND day = ?) < ?
          AND (SELECT value FROM totals WHERE name = 'problem_bytes') + ? <= ?`)
        .bind(...COLUMNS.map((c) => row[c] ?? null), day, DAY_PROBLEMS, who, day, BLOCK_DAY_PROBLEMS, bytes, MAX_TOTAL_PROBLEM_BYTES),
      env.DB.prepare("UPDATE totals SET value = value + ? WHERE name = 'problem_bytes' AND EXISTS (SELECT 1 FROM problems WHERE problem_id = ?)").bind(bytes, p.problem_id),
      // An address block's hash is only for its own day's count (the day's salt is deleted with it).
      env.DB.prepare("UPDATE problems SET who = NULL WHERE who IS NOT NULL AND day < ?").bind(day),
      env.DB.prepare("UPDATE days SET written = written + ? WHERE day = ?").bind(PROBLEM_ROWS, day),
    ]);
    if (!(await env.DB.prepare("SELECT 1 AS n FROM problems WHERE problem_id = ?").bind(p.problem_id).first("n"))) {
      if (files.length) await env.LOGS.delete(files);
      return text(429, "a limit was reached meanwhile", full);
    }
  } catch (e) {
    // No row, no files: nothing would ever delete them before their 90 days.
    if (files.length) await env.LOGS.delete(files);
    if (/UNIQUE/i.test(String(e?.message))) return text(409, "have it");
    throw e;
  }
  return text(204, null);
}
