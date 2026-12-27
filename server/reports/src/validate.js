/**
 * Checks a report before anything is stored, and returns it trimmed to the fields the tables have.
 * Anything unexpected (a missing field, a wrong type, too long a string, too many events) rejects
 * the whole report: the app is open source, so anyone can post here, and a half-read report is
 * worse than none.
 */

export const MAX_BYTES = 64 * 1024;
export const MAX_EVENTS = 200;

const MD5 = /^[0-9a-f]{32}$/;
const INSTALL = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
const HEADER = /^[A-Za-z0-9 ]{4}$/;

export class Invalid extends Error {}

/** A whole log's id: 32 lower-case hex characters, made by the app (a random UUID without its dashes). */
export function logId(v) {
  if (typeof v !== "string" || !/^[0-9a-f]{32}$/.test(v)) throw new Invalid("logId not 32 hex characters");
  return v;
}

function driverId(v) {
  if (typeof v !== "string" || !/^[a-z0-9]{1,16}$/.test(v)) throw new Invalid("driverId not a driver id");
  return v;
}

function str(v, name, max, { optional = true } = {}) {
  if (v === undefined || v === null) {
    if (optional) return null;
    throw new Invalid(`${name} missing`);
  }
  if (typeof v !== "string") throw new Invalid(`${name} not a string`);
  if (v.length > max) throw new Invalid(`${name} too long`);
  // Control characters have no business in any of these.
  if (/[\u0000-\u001f\u007f]/.test(v)) throw new Invalid(`${name} has control characters`);
  return v;
}

function num(v, name, min, max, { int = false } = {}) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "number" || !Number.isFinite(v)) throw new Invalid(`${name} not a number`);
  if (int && !Number.isInteger(v)) throw new Invalid(`${name} not a whole number`);
  if (v < min || v > max) throw new Invalid(`${name} out of range`);
  return v;
}

const HDR_ANSWERS = ["right", "bright", "dark", "washed", "same"];

/** HDR: the screen's own numbers and the calibration's, as one JSON text of the known names only; null without any. */
function hdr(v) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "object" || Array.isArray(v)) throw new Invalid("hdr not an object");
  const flag = (x, name) => {
    if (x === undefined || x === null) return null;
    if (typeof x !== "boolean") throw new Invalid(`hdr.${name} not true or false`);
    return x;
  };
  const types = v.types ?? null;
  if (types !== null && (!Array.isArray(types) || types.length > 8 || !types.every((t) => Number.isInteger(t) && t >= 0 && t <= 99)))
    throw new Invalid("hdr.types not a list of types");
  const answer = v.answer ?? null;
  if (answer !== null && !HDR_ANSWERS.includes(answer)) throw new Invalid("hdr.answer unknown");
  const all = {
    on: flag(v.on, "on"),
    screenPeak: num(v.screenPeak, "hdr.screenPeak", 0, 100000),
    screenAverage: num(v.screenAverage, "hdr.screenAverage", 0, 100000),
    screenMin: num(v.screenMin, "hdr.screenMin", 0, 100000),
    types,
    ratio: flag(v.ratio, "ratio"),
    peak: num(v.peak, "hdr.peak", 1, 10000, { int: true }),
    white: num(v.white, "hdr.white", 1, 10000, { int: true }),
    gone: flag(v.gone, "gone"),
    answer,
    failed: flag(v.failed, "failed"),
  };
  const kept = Object.entries(all).filter(([, x]) => x !== null);
  return kept.length ? JSON.stringify(Object.fromEntries(kept)) : null;
}

// The internal resolution: 1 to 16, half steps (1.5, 2.5, 3.5) included.
function scale(v) {
  const n = num(v, "scale", 1, 16);
  if (n !== null && !Number.isInteger(n * 2)) throw new Invalid("scale not a whole or half number");
  return n;
}

function bool(v, name) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "boolean") throw new Invalid(`${name} not true or false`);
  return v ? 1 : 0;
}

function md5(v, name) {
  const s = str(v, name, 32, { optional: false });
  if (!MD5.test(s)) throw new Invalid(`${name} not an MD5`);
  return s;
}

function header(v) {
  const s = str(v, "header", 4);
  if (s !== null && !HEADER.test(s)) throw new Invalid("header not a game code");
  return s;
}

function oneOf(v, name, allowed) {
  const s = str(v, name, 16, { optional: false });
  if (!allowed.includes(s)) throw new Invalid(`${name} not one of ${allowed.join(", ")}`);
  return s;
}

/** A flat object of setting names to strings, numbers or booleans, stored as JSON. */
function settings(v) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "object" || Array.isArray(v)) throw new Invalid("settings not an object");
  const keys = Object.keys(v);
  if (keys.length > 60) throw new Invalid("too many settings");
  const out = {};
  for (const k of keys.sort()) {
    str(k, "setting name", 48);
    const x = v[k];
    if (typeof x === "string") out[k] = str(x, `setting ${k}`, 64);
    else if (typeof x === "number" && Number.isFinite(x)) out[k] = x;
    else if (typeof x === "boolean") out[k] = x;
    else throw new Invalid(`setting ${k} not a plain value`);
  }
  return JSON.stringify(out);
}

function event(e) {
  if (typeof e !== "object" || e === null || Array.isArray(e)) throw new Invalid("event not an object");
  switch (e.type) {
    case "session":
      return {
        type: "session",
        ...evidence(e),
        md5: md5(e.md5, "md5"),
        header: header(e.header),
        renderer: str(e.renderer, "renderer", 16),
        scale: scale(e.scale),
        settings: settings(e.settings),
        seconds: num(e.seconds, "seconds", 0, 7 * 24 * 3600, { int: true }),
        emu_fps: num(e.emuFps, "emuFps", 0, 1000),
        drawn_fps: num(e.drawnFps, "drawnFps", 0, 1000),
        dupes: num(e.dupes, "dupes", 0, 1000),
        underruns: num(e.underruns, "underruns", 0, 100000, { int: true }),
        ended: oneOf(e.ended, "ended", ENDED),
        // Added 2026-11-08 (migrations/0002-session-details.sql); each may be missing (an older app).
        frames: num(e.frames, "frames", 0, 1e9, { int: true }),
        first_frame_ms: num(e.firstFrameMs, "firstFrameMs", 0, 600000, { int: true }),
        frames_timed: num(e.framesTimed, "framesTimed", 0, 1e9, { int: true }),
        p95_ms: num(e.p95Ms, "p95Ms", 0, 100, { int: true }),
        p99_ms: num(e.p99Ms, "p99Ms", 0, 100, { int: true }),
        slow_frames: num(e.slowFrames, "slowFrames", 0, 1e9, { int: true }),
        lag_ms: num(e.lagMs, "lagMs", 0, 1000),
        lag_max_ms: num(e.lagMaxMs, "lagMaxMs", 0, 1000),
        thermal_max: num(e.thermalMax, "thermalMax", 0, 6, { int: true }),
        headroom_max: num(e.headroomMax, "headroomMax", 0, 10),
        thermal_drops: num(e.thermalDrops, "thermalDrops", 0, 1e6, { int: true }),
        rdp_sync: bool(e.rdpSync, "rdpSync"),
        cpu_core: e.cpuCore === undefined || e.cpuCore === null ? null : oneOf(e.cpuCore, "cpuCore", ["dynarec", "interpreter"]),
        refresh_hz: num(e.refreshHz, "refreshHz", 0, 500, { int: true }),
        cheats: num(e.cheats, "cheats", 0, 1000, { int: true }),
        from_state: bool(e.fromState, "fromState"),
        // Added 2026-11-09 (migrations/0004-gpu-rules.sql): why the device ran this driver and renderer. Auto's rule
        // for each (GpuRules: "Adreno 6xx-8xx: bundled Turnip"), the start-up trial's level (GpuTrial: 0 Auto's own
        // pick, 1 the system driver, 2 GLideN64 too; missing when the trial didn't run) and whether Auto picked
        // ("auto") or Settings did ("user", then the rules say what Auto would have picked).
        driver_rule: str(e.driverRule, "driverRule", 120),
        renderer_rule: str(e.rendererRule, "rendererRule", 120),
        trial_level: num(e.trialLevel, "trialLevel", 0, 2, { int: true }),
        picked_by: e.pickedBy === undefined || e.pickedBy === null ? null : oneOf(e.pickedBy, "pickedBy", ["auto", "user"]),
        // Added 2026-11-15 (migrations/0007-driver-speed.sql): the mean work a frame (ms, not fast-forward) and the
        // driver that ran ("turnip", "armsx2", "system", "custom"), for devtools/driver-order.py's ranking.
        work_ms: num(e.workMs, "workMs", 0, 200),
        driver_id: e.driverId === undefined || e.driverId === null ? null : driverId(e.driverId),
        // Added 2026-11-14 (migrations/0006-netplay-log.sql): a netplay room's figures, and the log excerpt the app sends
        // with a session that ended badly or played in a room.
        netplay: netplay(e.netplay),
        log: e.log === undefined || e.log === null ? null : logText(e.log),
        // Added 2026-11-24 (migrations/0008-session-logs.sql): the id the session's whole log is posted under (/v1/log).
        log_id: e.logId === undefined || e.logId === null ? null : logId(e.logId),
        // Added 2026-12-05 (migrations/0013-session-app.sql): the app version the play ran on (the report's app is the
        // sender's: a play sent after an update counted as the new version).
        app_version: str(e.appVersion, "appVersion", 32),
        // Added 2026-12-05 (migrations/0014-session-background.sql): seconds in the background when Android ended it.
        bg_seconds: num(e.bgSeconds, "bgSeconds", 0, 30 * 24 * 3600, { int: true }),
        // Added 2026-12-09 (migrations/0018-session-freezes.sql): frames of 500 ms or more (the hang monitor) and the
        // longest; the longest stretch the game showed one picture at speed (stillMaxSeconds) and the longest it was sure
        // the game had locked up (frozenSeconds: no picture, no controller read, the CPU in one loop, presses ignored).
        hangs: num(e.hangs, "hangs", 0, 1e6, { int: true }),
        hang_max_ms: num(e.hangMaxMs, "hangMaxMs", 0, 7 * 24 * 3600 * 1000, { int: true }),
        still_max_seconds: num(e.stillMaxSeconds, "stillMaxSeconds", 0, 7 * 24 * 3600, { int: true }),
        frozen_seconds: num(e.frozenSeconds, "frozenSeconds", 0, 7 * 24 * 3600, { int: true }),
      };
    case "nocover":
    case "replaced":
      return {
        type: "cover",
        md5: md5(e.md5, "md5"),
        kind: e.type === "nocover" ? "none" : "replaced",
        header: header(e.header),
        title: str(e.title, "title", 200),
        cover: e.type === "replaced" ? str(e.cover, "cover", 64) : null,
      };
    case "import":
      // Added 2026-11-30 (migrations/0009-imports.sql): an M64Plus FZ or RetroArch import's counts, no names.
      return {
        type: "import",
        source: oneOf(e.source, "source", ["fz", "retroarch"]),
        layout: e.layout === undefined || e.layout === null ? null : oneOf(e.layout, "layout", LAYOUTS),
        ...Object.fromEntries(IMPORT_COUNTS.map(([k, col]) => [col, num(e[k], k, 0, 1e6, { int: true })])),
        failed_why: failedWhy(e.failedWhy),
        // Added 2026-12-23 (migrations/0019-import-folder.sql): what the picked folder looked like, in fixed words and
        // numbers. Absent: null (apps before it).
        picked: e.picked === undefined || e.picked === null ? null : oneOf(e.picked, "picked", PICKED),
        ...Object.fromEntries(IMPORT_SEEN.map(([k, col]) => [col, num(e[k], k, 1, 9, { int: true })])),
        unusable: num(e.unusable, "unusable", 0, 1e6, { int: true }),
        read_failed: bool(e.readFailed, "readFailed"),
      };
    case "library":
      // Added 2026-11-30 (migrations/0010-library.sql): the library scan's counts and the names of the files and folders
      // it left out (a player's Ocarina of Time never showed and no report could say why). Names as one JSON text.
      return {
        type: "library",
        ...Object.fromEntries(LIBRARY_COUNTS.map(([k, col]) => [col, num(e[k], k, 0, 1e6, { int: true })])),
        names: libraryNames(e.names),
        // Added 2026-12-07 (migrations/0015): how the scan went. Absent: null (apps before it).
        outcome: e.outcome === undefined || e.outcome === null ? null : oneOf(e.outcome, "outcome", ["done", "failed", "running"]),
        ...Object.fromEntries(LIBRARY_SCAN.map(([k, col, max]) => [col, num(e[k], k, 0, max, { int: true })])),
        error: str(e.error, "error", 200),
      };
    case "startfail":
      // Added 2026-11-30 (migrations/0011-start-failures.sql): a game that didn't start, with its try's log excerpt.
      return {
        type: "startfail",
        md5: md5(e.md5, "md5"),
        header: header(e.header),
        why: oneOf(e.why, "why", ["unreadable", "refused", "stopped"]),
        format: e.format === undefined || e.format === null ? null : oneOf(e.format, "format", ["z64", "v64", "n64", "zip", "7z", "ndd", "d64"]),
        log: e.log === undefined || e.log === null ? null : logText(e.log),
      };
    case "crash":
      return {
        type: "crash",
        ...evidence(e),
        md5: e.md5 === undefined || e.md5 === null ? null : md5(e.md5, "md5"),
        where_: oneOf(e.where, "where", ["core", "launcher", "host"]),
        summary: crashText(e.summary),
      };
    default:
      throw new Invalid("unknown event type");
  }
}

/** What the pause menu's Report a problem can say. */
export const PROBLEMS = ["picture", "sound", "slow", "frozen", "controls", "other"];

/** The facts of one reported problem (problem.js), checked as a report's fields are. */
export function problem(b) {
  if (typeof b !== "object" || b === null || Array.isArray(b)) throw new Invalid("not an object");
  if (b.format !== 1) throw new Invalid("unknown format");
  const d = b.device;
  if (typeof d !== "object" || d === null || Array.isArray(d)) throw new Invalid("device not an object");
  return {
    problem_id: md5(b.id, "id"),
    what: oneOf(b.what, "what", PROBLEMS),
    app: str(b.app, "app", 32, { optional: false }),
    core: str(b.core, "core", 64),
    maker: str(d.maker, "maker", 64),
    model: str(d.model, "model", 64),
    soc: str(d.soc, "soc", 64),
    gpu: str(d.gpu, "gpu", 64),
    driver: str(d.driver, "driver", 96),
    android: num(d.android, "android", 21, 99, { int: true }),
    board: str(d.board, "board", 64),
    hardware: str(d.hardware, "hardware", 64),
    md5: md5(b.md5, "md5"),
    header: header(b.header),
    title: str(b.title, "title", 200),
    renderer: str(b.renderer, "renderer", 16),
    scale: scale(b.scale),
    driver_id: b.driverId === undefined || b.driverId === null ? null : driverId(b.driverId),
    settings: settings(b.settings),
  };
}

/** FZ's game data layout (per-game folders, flat, both) or RetroArch's (files in per-core folders, loose, both). */
export const LAYOUTS = ["pergame", "flat", "mixed", "folders"];

/** The library scan's counts: the app's name, the column's. */
const LIBRARY_COUNTS = [
  ["folders", "folders"], ["foldersSkipped", "folders_skipped"], ["files", "files"], ["games", "games"],
  ["notRoms", "not_roms"], ["failed", "failed"], ["otherFiles", "other_files"],
];

/** How the scan went (migrations/0015): the app's name, the column's, the most it can be. */
const LIBRARY_SCAN = [
  ["read", "read_files", 1e6], ["done", "done_files", 1e6], ["total", "total_files", 1e6], ["readMs", "read_ms", 1e9],
  ["sevenZ", "seven_z", 1e6], ["heapMb", "heap_mb", 1e6],
];

/** The library record's names: a JSON object of string lists (other, dirs, notRom, failed), 8000 characters at most. */
function libraryNames(v) {
  const s = str(v, "names", 8000);
  if (s === null) return null;
  let o;
  try { o = JSON.parse(s); } catch { throw new Invalid("names not JSON"); }
  if (o === null || typeof o !== "object" || Array.isArray(o)) throw new Invalid("names not an object");
  for (const [k, list] of Object.entries(o)) {
    if (!["other", "dirs", "notRom", "failed"].includes(k)) throw new Invalid("names has an unknown list");
    if (!Array.isArray(list) || list.length > 30) throw new Invalid(`names.${k} not a list of 30 at most`);
    for (const n of list) str(n, `names.${k}`, 120, { optional: false });
  }
  return s;
}

/**
 * Why an import's files failed (migrations/0012, 2026-12-05): up to 8 short lines with no names, kept joined by "; ".
 * Absent: null (apps before it).
 */
function failedWhy(v) {
  if (v === undefined || v === null) return null;
  if (!Array.isArray(v) || v.length > 8) throw new Invalid("failedWhy not a list of 8 at most");
  const lines = v.map((s, i) => str(s, `failedWhy[${i}]`, 60, { optional: false }));
  return lines.length ? lines.join("; ") : null;
}

/** An import's counts: the app's name, the column's. */
const IMPORT_COUNTS = [
  ["games", "games"], ["inLibrary", "in_library"], ["savesFound", "saves_found"], ["statesFound", "states_found"],
  ["savesCopied", "saves_copied"], ["statesCopied", "states_copied"], ["already", "already"], ["replaced", "replaced"],
  ["kept", "kept"], ["failed", "failed"], ["unmatched", "unmatched"],
];

/** The kind of folder an import was given: the app's FolderLook.Picked. "other": any folder of no known kind. */
export const PICKED = ["storage", "retroarch", "m64plus", "gamedata", "saves", "states", "game", "other"];

/** How far below the picked folder the nearest folder of each known name was: the app's name, the column's. */
const IMPORT_SEEN = [
  ["seenRetroArch", "seen_retroarch"], ["seenM64Plus", "seen_m64plus"], ["seenGameData", "seen_gamedata"],
  ["seenSaves", "seen_saves"], ["seenStates", "seen_states"],
];

/**
 * How a session ended. quit and crash from the start; since 2026-11-14 also next (Joey64 restarted the process for
 * another game or settings), stuck (the core hung), and Android's record of a process that ended mid-game: anr,
 * killed (memory or resources), closed (swiped away or force stopped), signal, gone (no record). Since 2026-12-09:
 * frozen (the game locked up while the emulator ran on: the app's freeze check was sure) and gpu (the GPU stopped
 * answering and the game screen closed).
 */
export const ENDED = ["quit", "next", "stuck", "crash", "anr", "killed", "closed", "signal", "gone", "frozen", "gpu"];

const NET_ENDS = ["lost", "unreachable", "full", "mismatch", "hostclosed", "outofstep", "left"];
const NET_NUMBERS = {
  me: [1, 4, true], players: [1, 4, true], delay: [0, 60, true], delayMax: [0, 60, true], pingAvg: [0, 10000, true],
  pingMax: [0, 10000, true], seconds: [0, 7 * 24 * 3600, true], waits: [0, 1e6, true], waitSeconds: [0, 7 * 24 * 3600, false],
  pausedSeconds: [0, 7 * 24 * 3600, false], outOfStep: [0, 1e6, true], left: [0, 4, true],
};

/** A netplay room's figures (the app's reports/NetStats): known keys only, stored as JSON. */
function netplay(v) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "object" || Array.isArray(v)) throw new Invalid("netplay not an object");
  const out = { role: oneOf(v.role, "netplay role", ["host", "join"]) };
  for (const k of Object.keys(v)) {
    if (k === "role") continue;
    if (k === "end") { out.end = oneOf(v.end, "netplay end", NET_ENDS); continue; }
    const r = NET_NUMBERS[k];
    if (!r) throw new Invalid(`netplay ${k} unknown`);
    out[k] = num(v[k], `netplay ${k}`, r[0], r[1], { int: r[2] });
  }
  return JSON.stringify(out);
}

/** A log excerpt: line breaks and tabs, nothing else below space; at most 16,000 characters. */
function logText(v) {
  if (typeof v !== "string") throw new Invalid("log not a string");
  if (v.length > 16000) throw new Invalid("log too long");
  if (/[\u0000-\u0008\u000b-\u001f\u007f]/.test(v)) throw new Invalid("log has control characters");
  return v;
}

/** Crash text may have line breaks and tabs, nothing else below space; at most 2,000 characters. */
function crashText(v) {
  if (typeof v !== "string") throw new Invalid("summary not a string");
  if (v.length > 2000) throw new Invalid("summary too long");
  if (/[\u0000-\u0008\u000b-\u001f\u007f]/.test(v)) throw new Invalid("summary has control characters");
  return v;
}

/** The report as stored: `device` and the events, each checked. Throws [Invalid]. */
export function validate(body) {
  if (typeof body !== "object" || body === null || Array.isArray(body)) throw new Invalid("not an object");
  if (body.format !== 1) throw new Invalid("unknown format");
  const install = str(body.install, "install", 36, { optional: false });
  if (!INSTALL.test(install)) throw new Invalid("install not a random id");
  const d = body.device;
  if (typeof d !== "object" || d === null || Array.isArray(d)) throw new Invalid("device not an object");
  if (!Array.isArray(body.events)) throw new Invalid("events not a list");
  if (body.events.length === 0) throw new Invalid("no events");
  if (body.events.length > MAX_EVENTS) throw new Invalid("too many events");
  return {
    install,
    app: str(body.app, "app", 32, { optional: false }),
    core: str(body.core, "core", 64),
    maker: str(d.maker, "maker", 64),
    model: str(d.model, "model", 64),
    soc: str(d.soc, "soc", 64),
    gpu: str(d.gpu, "gpu", 64),
    driver: str(d.driver, "driver", 96),
    android: num(d.android, "android", 21, 99, { int: true }),
    // Added 2026-11-08 (migrations/0003-screen.sql); each may be missing (an older app).
    screen_w: num(d.screenW, "screenW", 100, 10000, { int: true }),
    screen_h: num(d.screenH, "screenH", 100, 10000, { int: true }),
    screen_dpi: num(d.dpi, "dpi", 60, 1000, { int: true }),
    // Added 2026-12-09 (migrations/0016-device-chip.sql): the chip on Android 10-11, which has no soc. Each may be missing.
    board: str(d.board, "board", 64),
    hardware: str(d.hardware, "hardware", 64),
    gl: str(d.gl, "gl", 96),
    gl_version: str(d.glVersion, "glVersion", 96),
    // Added 2026-12-25 (migrations/0021-hdr.sql): a screen that takes HDR10, missing on any other.
    hdr: hdr(d.hdr),
    events: body.events.map(event),
  };
}

// Never pass through arbitrary context, stack arguments, file paths or local process identifiers.
const fields = {
  exit: /^(planned|crash|anr|memory|closed|self|signal|killed|unknown|stuck|quit|next|frozen|gpu)$/,
  restart: /^(swapWatch|trial|settings)$/,
  reason: /^(swapchain|load|unsupported|missing|noPicture|speed|settings|hardcore|display|refused|unknown)$/,
  action: /^(driver|core|startup|shader|stateLoad|stateSave|recovery|render|pause|resume|background|restart)$/,
  lifecycle: /^(foreground|paused|background)$/,
  driverId: /^[a-z0-9]{1,16}$/, driverHash: /^[a-f0-9]{32}$/, core: /^[a-f0-9]{7,64}$/,
  appVersion: /^[0-9][0-9.]{0,31}$/, appBuild: /^[a-f0-9]{7,40}$/,
  kind: /^(java|native|anr)$/,
};
const sampleKeys = ["seconds", "frameMs", "gpuMs", "rssMb", "trim", "underruns", "p95Ms", "frames"];
function check(ok) { if (!ok) throw new Invalid("invalid crash evidence"); }
function shape(obj) { check(obj && typeof obj === "object" && !Array.isArray(obj)); }
/**
 * How late a play's sound ran (`sound`, added 2026-12-25), kept inside the diagnostics text, so no column of its own.
 * All ms unless said: our own target at the start, highest, lowest and at the end; how often it was raised in a 5 s window
 * under 97.5% speed (raisedSlow), up to 99% (raisedNear), 99% and more (raisedFull); the device's part, typical and highest;
 * AAudio's performance mode (12 low latency, 10 none), its burst, exclusive or shared; the kind of output
 * (missing too when it is another one, a TV say); how often path or output changed. A field not known is missing, never 0. An unknown field refuses the report, as everywhere here.
 */
const SOUND = { start: 1000, high: 1000, low: 1000, end: 1000, raisedSlow: 1e6, raisedNear: 1e6, raisedFull: 1e6,
  device: 5000, deviceMax: 5000, mode: 100, burstMs: 1000, changes: 1e6 };
const SOUND_OUT = ["speaker", "wired", "bluetooth", "usb"];
function soundPart(v) {
  if (v === undefined || v === null) return null;
  if (typeof v !== "object" || Array.isArray(v)) throw new Invalid("sound not an object");
  const out = {};
  for (const k of Object.keys(v)) {
    if (v[k] === null) continue;
    if (k === "out") out.out = oneOf(v.out, "sound out", SOUND_OUT);
    else if (k === "exclusive") { bool(v.exclusive, "sound exclusive"); out.exclusive = v.exclusive; }
    else if (Object.hasOwn(SOUND, k)) out[k] = num(v[k], `sound ${k}`, 0, SOUND[k], { int: k !== "burstMs" });
    else throw new Invalid(`sound ${k} unknown`);
  }
  return Object.keys(out).length ? out : null;
}

function evidence(e) {
  const out = {};
  if (e.eventId != null) out.event_id = logId(e.eventId);
  if (e.type === "crash" && e.sessionId != null) out.session_id = logId(e.sessionId);
  const sound = e.type === "session" ? soundPart(e.sound) : null;
  const d = e.diagnostics;
  if (d == null) {
    if (sound) out.diagnostics = JSON.stringify({ sound });
    return out;
  }
  shape(d);
  for (const [k, v] of Object.entries(d)) {
    if (Object.hasOwn(fields, k)) check(typeof v === "string" && fields[k].test(v));
    else if (k === "background" || k === "exitMatched") check(typeof v === "boolean");
    else if (k === "status") check(Number.isInteger(v) && v >= 0 && v <= 255);
    else if (k === "frames") {
      check(Array.isArray(v) && v.length <= 16);
      for (const f of v) {
        shape(f);
        check(Object.keys(f).every(x => ["module", "buildId", "pc"].includes(x)));
        check(typeof f.module === "string" && /^[a-zA-Z0-9_+.-]{1,92}\.so$/.test(f.module));
        check(typeof f.pc === "string" && /^[a-f0-9]{1,16}$/.test(f.pc));
        if (f.buildId !== undefined) check(typeof f.buildId === "string" && /^(?:[0-9a-f]{2}){1,64}$/.test(f.buildId));
      }
    } else if (k === "history") {
      check(Array.isArray(v) && v.length <= 6);
      for (const row of v) {
        shape(row);
        for (const [name, n] of Object.entries(row)) check(sampleKeys.includes(name) && Number.isFinite(n) && n >= 0 && n <= 1e9);
      }
    } else throw new Invalid("unknown diagnostic field");
  }
  out.diagnostics = JSON.stringify(sound ? { ...d, sound } : d);
  check(out.diagnostics.length <= 8192);
  return out;
}
