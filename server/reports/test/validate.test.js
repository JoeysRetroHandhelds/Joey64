import test from "node:test";
import assert from "node:assert/strict";
import { Invalid, MAX_EVENTS, PICKED, validate } from "../src/validate.js";

import { good } from "./fixture.js";

const INSTALL = "3f2b8c1e-9a4d-4e6f-8b2a-1c3d5e7f9a0b";

test("a good report keeps every event, trimmed to the tables", () => {
  const r = validate(good());
  assert.equal(r.install, INSTALL);
  assert.equal(r.gpu, "Adreno 750");
  assert.deepEqual(r.events.map((e) => e.type), ["session", "cover", "cover", "crash", "import"]);
  assert.equal(r.events[0].settings, '{"frameskip":"auto","widescreen":true}');
  assert.equal(r.events[1].kind, "none");
  assert.equal(r.events[2].kind, "replaced");
  assert.equal(r.events[2].cover, "screenscraper:108717:us");
  assert.equal(r.events[3].where_, "core");
  assert.equal(r.events[0].p99_ms, 14);
  assert.equal(r.events[0].rdp_sync, 0);
  assert.equal(r.events[0].from_state, 1);
  assert.equal(r.events[0].cpu_core, "dynarec");
  assert.deepEqual([r.screen_w, r.screen_h, r.screen_dpi], [1920, 1080, 369]);
  assert.equal(r.events[0].driver_rule, "Adreno 6xx-8xx: bundled Turnip");
  assert.equal(r.events[0].renderer_rule, "custom driver: parallel-RDP");
  assert.equal(r.events[0].trial_level, 0);
  assert.equal(r.events[0].work_ms, 9.8);
  assert.equal(r.events[0].driver_id, "turnip");
  assert.equal(r.events[0].picked_by, "auto");
});

test("half Resolution steps are taken as they are", () => {
  for (const scale of [1, 1.5, 2.5, 3.5, 9, null]) {
    const b = good();
    b.events[0].scale = scale;
    assert.equal(validate(b).events[0].scale, scale);
  }
});

test("the device's board and hardware, and the GL renderer when there's no Vulkan, are taken", () => {
  const b = good();
  delete b.device.gpu;
  Object.assign(b.device, { gl: "Mali-G31", glVersion: "OpenGL ES 3.2 v1.r20p0" });
  const r = validate(b);
  assert.deepEqual([r.board, r.hardware, r.gl, r.gl_version], ["pineapple", "qcom", "Mali-G31", "OpenGL ES 3.2 v1.r20p0"]);
});

test("an older app's device, without board, hardware or gl, is taken", () => {
  const b = good();
  for (const k of ["board", "hardware", "gl", "glVersion"]) delete b.device[k];
  const r = validate(b);
  assert.deepEqual([r.board, r.hardware, r.gl, r.gl_version], [null, null, null, null]);
});

test("an older app's device, without the screen, is taken", () => {
  const b = good();
  for (const k of ["screenW", "screenH", "dpi"]) delete b.device[k];
  const r = validate(b);
  assert.deepEqual([r.screen_w, r.screen_h, r.screen_dpi], [null, null, null]);
});

test("an older app's session, without the details, is taken", () => {
  const b = good();
  for (const k of ["frames", "firstFrameMs", "framesTimed", "p95Ms", "p99Ms", "slowFrames", "lagMs", "lagMaxMs", "thermalMax",
    "headroomMax", "thermalDrops", "rdpSync", "cpuCore", "refreshHz", "cheats", "fromState", "driverRule", "rendererRule", "trialLevel",
    "pickedBy", "workMs", "driverId"]) delete b.events[0][k];
  const r = validate(b);
  assert.equal(r.events[0].frames, null);
  assert.equal(r.events[0].cpu_core, null);
  assert.equal(r.events[0].driver_rule, null);
  assert.equal(r.events[0].trial_level, null);
  assert.equal(r.events[0].picked_by, null);
  assert.equal(r.events[0].work_ms, null);
  assert.equal(r.events[0].driver_id, null);
  assert.equal(r.events[0].app_version, null);
  assert.equal(r.events[0].bg_seconds, null);
});

test("freeze and hang numbers are kept, each may be missing, out of range refused", () => {
  const b = good();
  Object.assign(b.events[0], { ended: "frozen", hangs: 3, hangMaxMs: 4200, stillMaxSeconds: 41, frozenSeconds: 37 });
  const e = validate(b).events[0];
  assert.equal(e.ended, "frozen");
  assert.equal(e.hangs, 3);
  assert.equal(e.hang_max_ms, 4200);
  assert.equal(e.still_max_seconds, 41);
  assert.equal(e.frozen_seconds, 37);
  const old = validate(good()).events[0];
  for (const k of ["hangs", "hang_max_ms", "still_max_seconds", "frozen_seconds"]) assert.equal(old[k], null);
  for (const bad of [{ hangs: -1 }, { hangs: 1.5 }, { hangMaxMs: 8 * 24 * 3600 * 1000 }, { stillMaxSeconds: "x" }, { frozenSeconds: -3 }]) {
    const c = good(); Object.assign(c.events[0], bad);
    assert.throws(() => validate(c), Invalid);
  }
  const d = good(); d.events[0].ended = "hung";
  assert.throws(() => validate(d), Invalid);
});

test("a session ended in the background keeps how long it had been there", () => {
  const b = good();
  b.events[0].ended = "killed";
  b.events[0].bgSeconds = 7200;
  assert.equal(validate(b).events[0].bg_seconds, 7200);
  b.events[0].bgSeconds = -1;
  assert.throws(() => validate(b), Invalid);
});

test("a session keeps the app version it was played on", () => {
  const b = good();
  b.events[0].appVersion = "0.2.11";
  assert.equal(validate(b).events[0].app_version, "0.2.11");
  b.events[0].appVersion = "x".repeat(33);
  assert.throws(() => validate(b), Invalid);
});

test("fields a report has no business carrying are dropped", () => {
  const b = good();
  b.ip = "1.2.3.4";
  b.device.serial = "ABC";
  b.events[1].path = "/storage/emulated/0/ROMs/x.z64";
  const r = validate(b);
  assert.equal(JSON.stringify(r).includes("1.2.3.4"), false);
  assert.equal(JSON.stringify(r).includes("ABC"), false);
  assert.equal(JSON.stringify(r).includes("/storage"), false);
});

for (const [name, change] of [
  ["unknown format", (b) => { b.format = 2; }],
  ["install not a random id", (b) => { b.install = "player"; }],
  ["no events", (b) => { b.events = []; }],
  ["too many events", (b) => { b.events = Array(MAX_EVENTS + 1).fill(b.events[1]); }],
  ["md5 not an MD5", (b) => { b.events[0].md5 = "x"; }],
  ["header not a game code", (b) => { b.events[1].header = "N$ME"; }],
  ["unknown event type", (b) => { b.events[0].type = "spam"; }],
  ["ended", (b) => { b.events[0].ended = "maybe"; }],
  ["emuFps out of range", (b) => { b.events[0].emuFps = 1e9; }],
  ["scale not a whole or half number", (b) => { b.events[0].scale = 1.25; }],
  ["control characters", (b) => { b.events[1].title = "a\u0000b"; }],
  ["title too long", (b) => { b.events[1].title = "x".repeat(201); }],
  ["setting not a plain value", (b) => { b.events[0].settings = { x: { y: 1 } }; }],
  ["summary too long", (b) => { b.events[3].summary = "x".repeat(2001); }],
  ["where", (b) => { b.events[3].where = "kernel"; }],
  ["p99Ms out of range", (b) => { b.events[0].p99Ms = 101; }],
  ["thermalMax out of range", (b) => { b.events[0].thermalMax = 7; }],
  ["rdpSync not true or false", (b) => { b.events[0].rdpSync = 1; }],
  ["cpuCore", (b) => { b.events[0].cpuCore = "jit"; }],
  ["frames not a whole number", (b) => { b.events[0].frames = 1.5; }],
  ["device not an object", (b) => { b.device = "Thor"; }],
  ["screenW out of range", (b) => { b.device.screenW = 99999; }],
  ["dpi not a whole number", (b) => { b.device.dpi = 369.5; }],
  ["driverRule too long", (b) => { b.events[0].driverRule = "x".repeat(121); }],
  ["workMs too big", (b) => { b.events[0].workMs = 201; }],
  ["driverId not an id", (b) => { b.events[0].driverId = "Turnip R2"; }],
  ["rendererRule not a string", (b) => { b.events[0].rendererRule = 4; }],
  ["trialLevel out of range", (b) => { b.events[0].trialLevel = 3; }],
  ["trialLevel not a whole number", (b) => { b.events[0].trialLevel = 0.5; }],
  ["pickedBy", (b) => { b.events[0].pickedBy = "dev"; }],
  ["netplay not an object", (b) => { b.events[0].netplay = "host"; }],
  ["netplay role", (b) => { b.events[0].netplay = { role: "spectator" }; }],
  ["netplay unknown key", (b) => { b.events[0].netplay = { role: "host", name: "Player" }; }],
  ["netplay ping out of range", (b) => { b.events[0].netplay = { role: "join", pingMax: 99999 }; }],
  ["sound not an object", (b) => { b.events[0].sound = 60; }],
  ["sound unknown key", (b) => { b.events[0].sound = { start: 40, name: "My headset" }; }],
  ["sound out", (b) => { b.events[0].sound = { out: "My headset" }; }],
  ["sound out of range", (b) => { b.events[0].sound = { device: 5001 }; }],
  ["sound a part of a millisecond", (b) => { b.events[0].sound = { start: 40.5 }; }],
  ["sound inside diagnostics", (b) => { b.events[0].diagnostics = { sound: { start: 40 } }; }],
  ["netplay end", (b) => { b.events[0].netplay = { role: "join", end: "boom" }; }],
  ["log too long", (b) => { b.events[0].log = "x".repeat(16001); }],
  ["log control characters", (b) => { b.events[0].log = "a\u0001b"; }],
]) {
  test(`rejected: ${name}`, () => {
    const b = good();
    change(b);
    assert.throws(() => validate(b), Invalid);
  });
}

test("new endings, netplay figures and a log excerpt are kept", () => {
  for (const ended of ["next", "stuck", "anr", "killed", "closed", "signal", "gone", "frozen", "gpu"]) {
    const b = good(); b.events[0].ended = ended; assert.equal(validate(b).events[0].ended, ended);
  }
  const b = good();
  b.events[0].netplay = { role: "join", me: 2, players: 2, delay: 4, delayMax: 7, pingAvg: 61, pingMax: 140, seconds: 300, waits: 3, waitSeconds: 4.5, pausedSeconds: 0, outOfStep: 1, left: 0, end: "lost" };
  b.events[0].log = "line 1\n\tline 2";
  const e = validate(b).events[0];
  assert.deepEqual(JSON.parse(e.netplay), b.events[0].netplay);
  assert.equal(e.log, "line 1\n\tline 2");
  assert.equal(validate(good()).events[0].netplay, null);
});

test("the sound's numbers are kept in the diagnostics text; a report without them stays as it was", () => {
  const sound = { start: 60, high: 60, low: 40, end: 45, raisedSlow: 0, raisedNear: 0, raisedFull: 2, mode: 10, burstMs: 20.1, exclusive: false, out: "speaker", changes: 0 };
  const b = good(); b.events[0].sound = sound;
  assert.deepEqual(JSON.parse(validate(b).events[0].diagnostics), { sound });
  b.events[0].diagnostics = { exit: "quit" };
  assert.deepEqual(JSON.parse(validate(b).events[0].diagnostics), { exit: "quit", sound });
  b.events[0].sound = { start: 60, device: null };                                    // unknown: missing, never 0
  assert.deepEqual(JSON.parse(validate(b).events[0].diagnostics).sound, { start: 60 });
  b.events[0].sound = {};
  assert.deepEqual(JSON.parse(validate(b).events[0].diagnostics), { exit: "quit" });
  assert.equal(validate(good()).events[0].diagnostics, undefined);
});

test("the sound's numbers: an unknown field, a wrong value or an output that is not one of the four words rejects the report", () => {
  for (const sound of [{ start: 60, name: "My earbuds" }, { address: "00:11:22:33:44:55" }, { out: "JBL Flip 5" }, { out: "Speaker" }, { out: "other" }, { out: 1 },
    { start: -1 }, { start: 1001 }, { start: 60.5 }, { start: "60" }, { device: 5001 }, { burstMs: NaN }, { exclusive: 1 }, { raisedFull: 1e7 },
    "x", 60, [60], { start: { ms: 60 } }]) {
    const b = good(); b.events[0].sound = sound;
    assert.throws(() => validate(b), Invalid, JSON.stringify(sound));
  }
  for (const out of ["speaker", "wired", "bluetooth", "usb"]) {
    const b = good(); b.events[0].sound = { out }; assert.deepEqual(JSON.parse(validate(b).events[0].diagnostics).sound, { out });
  }
});

test("the sound's numbers fit under the diagnostics limit next to the fullest evidence a play can carry", () => {
  const n = 0.12345678901234567;                                                  // as long as a number gets here
  const sound = { start: 1000, high: 1000, low: 1000, end: 1000, raisedSlow: 1e6, raisedNear: 1e6, raisedFull: 1e6, device: 5000, deviceMax: 5000,
    mode: 100, burstMs: 999.1234567890123, exclusive: false, out: "bluetooth", changes: 1e6 };
  const row = Object.fromEntries(["seconds", "frameMs", "gpuMs", "rssMb", "trim", "underruns", "p95Ms", "frames"].map(k => [k, 1e-5 * n]));
  const d = { frames: Array(16).fill({ module: "a".repeat(92) + ".so", buildId: "ab".repeat(64), pc: "f".repeat(16) }), history: Array(6).fill(row),
    exit: "planned", restart: "swapWatch", reason: "unsupported", action: "background", lifecycle: "background", driverId: "a".repeat(16),
    driverHash: "a".repeat(32), core: "a".repeat(64), appVersion: "1".repeat(32), appBuild: "a".repeat(40), kind: "native",
    background: false, exitMatched: false, status: 255 };
  const b = good(); b.events[0].diagnostics = d; b.events[0].sound = sound;
  const text = validate(b).events[0].diagnostics;
  assert.ok(text.length < 8192, `${text.length}`);
  assert.deepEqual(JSON.parse(text), { ...d, sound });
});

test("a field this server does not know at the top of a play is ignored, so a newer app's report still arrives", () => {
  const plain = validate(good()).events[0];
  const b = good(); b.events[0].addedLater = { start: 60 };
  assert.deepEqual(validate(b).events[0], plain);
});

test("an import keeps its counts and nothing else; a wrong source, layout or count rejects the report", () => {
  const imp = (x) => good([{ type: "import", source: "fz", layout: "mixed", games: 3, inLibrary: 2, savesFound: 2, statesFound: 5, ...x }]);
  const e = validate(imp({ folder: "GameData/Kirby64 (U)" })).events[0];
  assert.deepEqual(e, { type: "import", source: "fz", layout: "mixed", games: 3, in_library: 2, saves_found: 2, states_found: 5,
    saves_copied: null, states_copied: null, already: null, replaced: null, kept: null, failed: null, unmatched: null, failed_why: null,
    picked: null, seen_retroarch: null, seen_m64plus: null, seen_gamedata: null, seen_saves: null, seen_states: null,
    unusable: null, read_failed: null });
  assert.equal(validate(imp({ source: "retroarch", layout: null })).events[0].layout, null);
  assert.equal(validate(imp({ failed: 3, failedWhy: ["state: state not readable x2", "save: write failed"] })).events[0].failed_why,
    "state: state not readable x2; save: write failed");
  for (const x of [{ source: "dolphin" }, { source: undefined }, { layout: "GameData" }, { games: -1 }, { kept: 1.5 }, { failed: "2" },
    { failedWhy: "x" }, { failedWhy: [1] }, { failedWhy: Array(9).fill("x") }, { failedWhy: ["x".repeat(61)] }])
    assert.throws(() => validate(imp(x)), Invalid);
});

test("an import's folder: known kinds, depths and counts; any other word or number rejects the report", () => {
  const imp = (x) => good([{ type: "import", source: "retroarch", games: 0, ...x }]);
  const e = validate(imp({ picked: "other", seenRetroArch: 2, seenSaves: 3, unusable: 4, readFailed: true })).events[0];
  assert.equal(e.picked, "other"); assert.equal(e.seen_retroarch, 2); assert.equal(e.seen_saves, 3); assert.equal(e.seen_m64plus, null);
  assert.equal(e.unusable, 4); assert.equal(e.read_failed, 1);
  for (const p of PICKED) assert.equal(validate(imp({ picked: p })).events[0].picked, p);
  for (const x of [{ picked: "My saves" }, { picked: "" }, { picked: 1 }, { seenRetroArch: 0 }, { seenSaves: 10 }, { seenStates: "2" },
    { seenGameData: 1.5 }, { unusable: -1 }, { unusable: "A.srm" }, { readFailed: "yes" }, { readFailed: 1 }])
    assert.throws(() => validate(imp(x)), Invalid);
});

test("library scan: counts and the names left out, as one JSON text", () => {
  const names = JSON.stringify({ other: ["Zelda OoT.rar"], dirs: [], notRom: ["Ocarina.z64"], failed: [] });
  const lib = (x) => good([{ type: "library", folders: 1, foldersSkipped: 0, files: 3, games: 2, notRoms: 1, failed: 0, otherFiles: 1, names, ...x }]);
  const e = validate(lib({})).events[0];
  assert.deepEqual(e, { type: "library", folders: 1, folders_skipped: 0, files: 3, games: 2, not_roms: 1, failed: 0, other_files: 1, names,
    outcome: null, read_files: null, done_files: null, total_files: null, read_ms: null, seven_z: null, heap_mb: null, error: null });
  assert.equal(validate(lib({ names: undefined })).events[0].names, null);
  const run = validate(lib({ outcome: "failed", read: 4, done: 40, total: 1356, readMs: 61000, sevenZ: 1356, heapMb: 192,
    error: "OutOfMemoryError: Failed to allocate a 33554448 byte allocation" })).events[0];
  assert.equal(run.outcome, "failed"); assert.equal(run.total_files, 1356); assert.equal(run.read_ms, 61000); assert.equal(run.heap_mb, 192);
  for (const x of [{ outcome: "stuck" }, { readMs: -1 }, { done: 1.5 }, { error: "x".repeat(201) }, { error: "a\u0001b" }])
    assert.throws(() => validate(lib(x)), Invalid);
  for (const x of [{ games: -1 }, { files: 1.5 }, { names: "{" }, { names: "[]" }, { names: JSON.stringify({ paths: [] }) },
    { names: JSON.stringify({ other: ["a\u0001b"] }) }, { names: JSON.stringify({ other: Array(31).fill("x") }) }, { names: "x".repeat(8001) }])
    assert.throws(() => validate(lib(x)), Invalid);
});

test("a start failure: ID, header, why, the file's format and the log excerpt; a wrong why or format rejects the report", () => {
  const md5 = "0123456789abcdef0123456789abcdef";
  const sf = (x) => good([{ type: "startfail", md5, header: "NSME", why: "refused", format: "z64", log: "core: refused", ...x }]);
  assert.deepEqual(validate(sf({ name: "Mario.z64" })).events[0],
    { type: "startfail", md5, header: "NSME", why: "refused", format: "z64", log: "core: refused" });
  const bare = validate(sf({ header: undefined, format: undefined, log: undefined })).events[0];
  assert.equal(bare.header, null); assert.equal(bare.format, null); assert.equal(bare.log, null);
  for (const x of [{ md5: undefined }, { md5: "x" }, { why: "crashed" }, { why: undefined }, { format: "rar" }])
    assert.throws(() => validate(sf(x)), Invalid);
});

test("hdr: known names only, null without, bad values refused", () => {
  const b = good();
  assert.equal(validate(b).hdr, null);
  const all = { on: true, screenPeak: 420.5, screenAverage: 400, screenMin: 0.0005, types: [2, 3], ratio: false, peak: 480, white: 120, gone: true, answer: "right", failed: false };
  b.device.hdr = { ...all, other: "x" };
  assert.deepEqual(JSON.parse(validate(b).hdr), all);
  b.device.hdr = { on: false, screenPeak: 420 };
  assert.deepEqual(JSON.parse(validate(b).hdr), { on: false, screenPeak: 420 });
  for (const bad of ["x", [], { on: 1 }, { answer: "nice" }, { types: ["a"] }, { peak: 0 }, { peak: 1.5 }, { white: 20000 }, { gone: "yes" }]) {
    b.device.hdr = bad;
    assert.throws(() => validate(b), `${JSON.stringify(bad)}`);
  }
});

test("a session with interpolation's settings is kept whole", () => {
  const b = good();
  const interp = { "interp.engine": "own", "interp.asked": 120, "interp.rate": 60, "interp.to60": "waits", "interp.to60At": 5,
    "interp.off": "notFilled", "interp.offAt": 31, "interp.retry": "offAgain", "video.interp": "own", "video.interp_to": "120" };
  const others = Object.fromEntries(Array.from({ length: 60 - Object.keys(interp).length }, (_, i) => [`video.other${i}`, "x".repeat(64)]));
  b.events[0].settings = { ...others, ...interp };
  const kept = JSON.parse(validate(b).events[0].settings);
  for (const [k, v] of Object.entries(interp)) assert.equal(kept[k], v);
});
