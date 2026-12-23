import { recountLogs } from "./logs.js";

/**
 * How long things are kept (2026-12-07, for the privacy policy: "Yes, those periods"). The daily cron trigger
 * (wrangler.toml [triggers]) runs [cleanup]; each run deletes what has passed its period, so the policy's periods
 * hold whether or not anything is posted that day.
 */
export const REPORT_DAYS = 730; // reports and every row that belongs to one: 2 years from the day they arrived
export const LOG_DAYS = 90; // whole session logs (R2 joey64-logs, logs/<report day>/<id>.log.gz)
export const STATE_DAYS = 365; // sent save states and in-game saves (R2 joey64-states, D1 states)

/** The yyyy-mm-dd day [days] before [now] (UTC): rows of a day before it are past the period. */
export function cutoff(now, days) {
  return new Date(now.getTime() - days * 86400000).toISOString().slice(0, 10);
}

/** Tables whose rows belong to a report (report = reports.id). */
const CHILDREN = ["sessions", "covers", "crashes", "imports", "library_scans", "start_failures"];

/** One run: deletes reports, logs and states past their period. Returns what it deleted, for the log line. */
export async function cleanup(env, now = new Date()) {
  const out = { reports: 0, logs: 0, states: 0 };
  const logDay = cutoff(now, LOG_DAYS);
  const reportDay = cutoff(now, REPORT_DAYS);
  const stateDay = cutoff(now, STATE_DAYS);

  // Whole logs: the R2 objects of report days before the cutoff, and the sessions' pointers to them (log_bytes also
  // counts toward logs.js's storage cap, so clearing it frees that room).
  if (env.LOGS) {
    let cursor;
    do {
      const page = await env.LOGS.list({ prefix: "logs/", delimiter: "/", cursor });
      for (const dir of page.delimitedPrefixes ?? []) {
        const day = dir.slice("logs/".length, -1);
        if (day >= logDay) continue;
        let inner;
        do {
          const objs = await env.LOGS.list({ prefix: dir, cursor: inner });
          const keys = objs.objects.map((o) => o.key);
          if (keys.length) { await env.LOGS.delete(keys); out.logs += keys.length; }
          inner = objs.truncated ? objs.cursor : undefined;
        } while (inner);
      }
      cursor = page.truncated ? page.cursor : undefined;
    } while (cursor);
  }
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
  return out;
}
