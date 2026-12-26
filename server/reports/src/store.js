// Storing a checked report. Kept out of index.js: a Worker's main module may export only its handlers.
import { newSalt } from "./address.js";

/** Reports one install can send in a day; the app sends one a day, plus retries. */
export const PER_INSTALL_DAY = 6;

/**
 * Rows the whole server writes in a day, under D1's free 100,000 (code audit 3, M23: one address could post 250 full
 * reports in 25 minutes, and every real report then failed until 00:00 UTC). The rest is room for queries.
 */
export const DAY_ROWS = 80_000;
/** One /24 or /64's share of a day: about 270 everyday reports, or 8 first reports with 150 covers each. */
export const BLOCK_DAY_ROWS = 3_000;
/** And of the bytes posted, so one address can't fill the 500 MB database either: 16 full reports. */
export const BLOCK_DAY_BYTES = 1 << 20;

/**
 * Rows a report writes as D1 counts them (README "Free plan limits"): each row and an entry in each of its table's
 * indexes, an empty value's too. The report (1 index) and the day's two counts; a session (4 indexes), a crash (2), a
 * cover or start failure (1), an import or library scan (none). test/local-reads.sh holds these against D1's own count.
 */
const EVENT_ROWS = { session: 5, crash: 3, cover: 2, startfail: 2, import: 1, library: 1 };
export function rowsOf(r) {
  let n = 2 + 2;
  for (const e of r.events) n += EVENT_ROWS[e.type];
  return n;
}

/**
 * The day's row: rows written, bytes posted, logs taken, and the salt its address counts are hashed with. The day's first post
 * makes it with a new random salt and deletes the days before's address counts and salts, so none outlives its day.
 */
export async function today(db, day) {
  const read = () => db.prepare("SELECT written, bytes, salt, logs FROM days WHERE day = ?").bind(day).first();
  const row = await read();
  if (row?.salt) return row;
  await db.batch([
    db.prepare("INSERT INTO days (day, written, bytes, salt) VALUES (?, 0, 0, ?) ON CONFLICT (day) DO NOTHING").bind(day, newSalt()),
    db.prepare("DELETE FROM posters WHERE day < ?").bind(day),
    db.prepare("UPDATE days SET salt = NULL WHERE day < ? AND salt IS NOT NULL").bind(day),
  ]);
  return await read();
}

/**
 * One report row, then its events, in one batch (D1 runs a batch as one transaction), with [count] (rows, bytes, and
 * `who`, the address block's hash) added to the day's and the block's counts in the same batch.
 */
export async function store(db, r, day, count) {
  const row = await db.prepare(
    "INSERT INTO reports (install, day, app, core, maker, model, soc, gpu, driver, android, screen_w, screen_h, screen_dpi, board, hardware, gl, gl_version, hdr) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id",
  ).bind(r.install, day, r.app, r.core, r.maker, r.model, r.soc, r.gpu, r.driver, r.android, r.screen_w, r.screen_h, r.screen_dpi,
    r.board, r.hardware, r.gl, r.gl_version, r.hdr).first();
  const id = row.id;
  const statements = r.events.map((e) => {
    switch (e.type) {
      case "session":
        return db.prepare(
          "INSERT INTO sessions (report, md5, header, renderer, scale, settings, seconds, emu_fps, drawn_fps, dupes, underruns, ended, frames, first_frame_ms, frames_timed, p95_ms, p99_ms, slow_frames, lag_ms, lag_max_ms, thermal_max, headroom_max, thermal_drops, rdp_sync, cpu_core, refresh_hz, cheats, from_state, driver_rule, renderer_rule, trial_level, picked_by, netplay, log, work_ms, driver_id, log_id, app_version, bg_seconds, event_id, diagnostics, hangs, hang_max_ms, still_max_seconds, frozen_seconds) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(event_id) DO NOTHING",
        ).bind(id, e.md5, e.header, e.renderer, e.scale, e.settings, e.seconds, e.emu_fps, e.drawn_fps, e.dupes, e.underruns, e.ended,
            e.frames, e.first_frame_ms, e.frames_timed, e.p95_ms, e.p99_ms, e.slow_frames, e.lag_ms, e.lag_max_ms, e.thermal_max, e.headroom_max, e.thermal_drops, e.rdp_sync, e.cpu_core, e.refresh_hz, e.cheats, e.from_state,
            e.driver_rule, e.renderer_rule, e.trial_level, e.picked_by, e.netplay, e.log, e.work_ms, e.driver_id, e.log_id ?? null, e.app_version ?? null, e.bg_seconds ?? null, e.event_id ?? null, e.diagnostics ?? null,
            e.hangs ?? null, e.hang_max_ms ?? null, e.still_max_seconds ?? null, e.frozen_seconds ?? null);
      case "cover":
        return db.prepare("INSERT INTO covers (report, md5, kind, header, title, cover) VALUES (?, ?, ?, ?, ?, ?)")
          .bind(id, e.md5, e.kind, e.header, e.title, e.cover);
      case "import":
        return db.prepare(
          "INSERT INTO imports (report, source, layout, games, in_library, saves_found, states_found, saves_copied, states_copied, already, replaced, kept, failed, unmatched, failed_why, picked, seen_retroarch, seen_m64plus, seen_gamedata, seen_saves, seen_states, unusable, read_failed) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).bind(id, e.source, e.layout, e.games, e.in_library, e.saves_found, e.states_found, e.saves_copied, e.states_copied, e.already, e.replaced, e.kept, e.failed, e.unmatched, e.failed_why ?? null,
          e.picked ?? null, e.seen_retroarch ?? null, e.seen_m64plus ?? null, e.seen_gamedata ?? null, e.seen_saves ?? null, e.seen_states ?? null,
          e.unusable ?? null, e.read_failed ?? null);
      case "library":
        return db.prepare(
          "INSERT INTO library_scans (report, folders, folders_skipped, files, games, not_roms, failed, other_files, names, outcome, read_files, done_files, total_files, read_ms, seven_z, heap_mb, error) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        ).bind(id, e.folders, e.folders_skipped, e.files, e.games, e.not_roms, e.failed, e.other_files, e.names,
          e.outcome ?? null, e.read_files ?? null, e.done_files ?? null, e.total_files ?? null, e.read_ms ?? null, e.seven_z ?? null, e.heap_mb ?? null, e.error ?? null);
      case "startfail":
        return db.prepare("INSERT INTO start_failures (report, md5, header, why, format, log) VALUES (?, ?, ?, ?, ?, ?)")
          .bind(id, e.md5, e.header, e.why, e.format, e.log);
      case "crash":
        return db.prepare("INSERT INTO crashes (report, md5, where_, summary, event_id, session_id, diagnostics) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(event_id) DO NOTHING")
          .bind(id, e.md5, e.where_, e.summary, e.event_id ?? null, e.session_id ?? null, e.diagnostics ?? null);
    }
  });
  if (count) {
    statements.push(
      db.prepare("UPDATE days SET written = written + ?, bytes = bytes + ? WHERE day = ?").bind(count.rows, count.bytes, day),
      db.prepare("INSERT INTO posters (day, who, written, bytes) VALUES (?, ?, ?, ?) ON CONFLICT (day, who) DO UPDATE SET written = written + excluded.written, bytes = bytes + excluded.bytes")
        .bind(day, count.who, count.rows, count.bytes),
    );
  }
  try {
    await db.batch(statements);
  } catch (e) {
    // The events didn't go in: take the report row back out, so a retry isn't counted twice.
    try { await db.prepare("DELETE FROM reports WHERE id = ?").bind(id).run(); } catch { /* D1 refuses this too */ }
    throw e;
  }
}
