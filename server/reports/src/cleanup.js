import { recountLogs } from "./logs.js";
import { recountProblems } from "./problem.js";

/**
 * How long things are kept (2026-12-07, for the privacy policy). The daily cron trigger
 * (wrangler.toml [triggers]) runs [cleanup]; each run deletes what has passed its period, so the policy's periods
 * hold whether or not anything is posted that day.
 */
export const REPORT_DAYS = 730; // reports and every row that belongs to one: 2 years from the day they arrived
export const LOG_DAYS = 90; // whole session logs (R2 joey64-logs, logs/<report day>/<id>.log.gz)
export const PROBLEM_DAYS = 90; // reported problems, with their pictures and logs (R2 joey64-logs, problems/<day>/, D1 problems)
export const STATE_DAYS = 365; // sent save states and in-game saves (R2 joey64-states, D1 states)

/** The yyyy-mm-dd day [days] before [now] (UTC): rows of a day before it are past the period. */
export function cutoff(now, days) {
  return new Date(now.getTime() - days * 86400000).toISOString().slice(0, 10);
}

/** Tables whose rows belong to a report (report = reports.id). */
const CHILDREN = ["sessions", "covers", "crashes", "imports", "library_scans", "start_failures"];

/** Deletes the objects under [prefix]<day>/ of every day before [before]; how many went. */
async function deleteDays(bucket, prefix, before) {
  let gone = 0;
  let cursor;
  do {
    const page = await bucket.list({ prefix, delimiter: "/", cursor });
    for (const dir of page.delimitedPrefixes ?? []) {
      const day = dir.slice(prefix.length, -1);
      if (day >= before) continue;
      let inner;
      do {
        const objs = await bucket.list({ prefix: dir, cursor: inner });
        const keys = objs.objects.map((o) => o.key);
        if (keys.length) { await bucket.delete(keys); gone += keys.length; }
        inner = objs.truncated ? objs.cursor : undefined;
      } while (inner);
    }
    cursor = page.truncated ? page.cursor : undefined;
  } while (cursor);
  return gone;
}

/** One run: deletes reports, logs and states past their period. Returns what it deleted, for the log line. */
export async function cleanup(env, now = new Date()) {
  const out = { reports: 0, logs: 0, states: 0, problems: 0 };
  const logDay = cutoff(now, LOG_DAYS);
  const reportDay = cutoff(now, REPORT_DAYS);
  const stateDay = cutoff(now, STATE_DAYS);

  // Whole logs: the R2 objects of report days before the cutoff, and the sessions' pointers to them (log_bytes also
  // counts toward logs.js's storage cap, so clearing it frees that room).
  if (env.LOGS) out.logs = await deleteDays(env.LOGS, "logs/", logDay);
  // The running total of log_bytes goes with it, as the real sum: whatever put it off (rows deleted by hand, logs taken
  // by a Worker from before the total) is right again the next morning.
  await env.DB.batch([
    env.DB.prepare("UPDATE sessions SET log_key = NULL, log_bytes = NULL WHERE log_key IS NOT NULL AND log_key < ?").bind(`logs/${logDay}/`),
    recountLogs(env.DB),
  ]);

  // Sent save states: their R2 objects, then their rows.
  const { results: states } = await env.DB.prepare("SELECT id, r2_key FROM states WHERE day < ?").bind(stateDay).all();
  for (let i = 0; i < states.length; i += 500) {
    const part = states.slice(i, i + 500);
    if (env.STATES) await env.STATES.delete(part.flatMap((s) => [s.r2_key + ".state", s.r2_key + ".srm.gz"]));
    await env.DB.prepare(`DELETE FROM states WHERE id IN (${part.map(() => "?").join(",")})`).bind(...part.map((s) => s.id)).run();
    out.states += part.length;
  }

  // Reports and their rows, children first, in one batch (one transaction).
  out.reports = await env.DB.prepare("SELECT count(*) AS n FROM reports WHERE day < ?").bind(reportDay).first("n");
  if (out.reports) {
    const old = "SELECT id FROM reports WHERE day < ?";
    await env.DB.batch([
      ...CHILDREN.map((t) => env.DB.prepare(`DELETE FROM ${t} WHERE report IN (${old})`).bind(reportDay)),
      env.DB.prepare("DELETE FROM reports WHERE day < ?").bind(reportDay),
    ]);
  }
  // Reported problems. Last, and on its own: a database without the table yet (0022) mustn't stop the rest.
  try {
    const problemDay = cutoff(now, PROBLEM_DAYS);
    if (env.LOGS) await deleteDays(env.LOGS, "problems/", problemDay);
    out.problems = await env.DB.prepare("SELECT count(*) AS n FROM problems WHERE day < ?").bind(problemDay).first("n");
    await env.DB.batch([
      env.DB.prepare("DELETE FROM problems WHERE day < ?").bind(problemDay),
      env.DB.prepare("UPDATE problems SET who = NULL WHERE who IS NOT NULL AND day < ?").bind(cutoff(now, 0)),
      recountProblems(env.DB),
    ]);
  } catch (e) { console.error(`cleanup: problems: ${e.message}`); }
  return out;
}
