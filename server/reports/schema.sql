-- Joey64 reports (D1). One row per report a device sends, and its events in their own tables.
-- Kept on purpose: no IP address, no time finer than the day, no account names, no folder paths.
-- Apply: wrangler d1 execute joey64-reports --remote --file schema.sql (--local for wrangler dev).

CREATE TABLE IF NOT EXISTS reports (
  id        INTEGER PRIMARY KEY,
  install   TEXT NOT NULL,  -- the app's random install id (the user can reset it)
  day       TEXT NOT NULL,  -- yyyy-mm-dd, UTC, when it arrived
  app       TEXT NOT NULL,  -- versionName
  core      TEXT,           -- core commit or md5
  maker     TEXT,
  model     TEXT,
  soc       TEXT,
  gpu       TEXT,           -- "Adreno 750"
  driver    TEXT,           -- the Vulkan driver in use: "system 0512.744" or "Turnip 25.1"
  android   INTEGER,        -- SDK level
  screen_w  INTEGER,        -- the main screen in pixels, long side (migrations/0003-screen.sql)
  screen_h  INTEGER,        -- short side
  screen_dpi INTEGER,       -- its density; dp = px * 160 / dpi
  board     TEXT,           -- Build.BOARD: "rgsp" (migrations/0016-device-chip.sql)
  hardware  TEXT,           -- Build.HARDWARE: "sun50iw9p1"
  gl        TEXT,           -- GL_RENDERER, only when no Vulkan GPU was found: "Mali-G31"
  gl_version TEXT,          -- GL_VERSION with it
  -- HDR (migrations/0021-hdr.sql): the screen's own numbers and the calibration's, one JSON object; null: no HDR10 screen
  hdr TEXT
);
CREATE INDEX IF NOT EXISTS reports_install_day ON reports (install, day);

-- One play session: what ran and how it went.
CREATE TABLE IF NOT EXISTS sessions (
  report     INTEGER NOT NULL REFERENCES reports (id),
  md5        TEXT NOT NULL,   -- the ROM's MD5 (the library's game key)
  header     TEXT,            -- the ROM header's game code, "NSME"
  renderer   TEXT,            -- "parallel" or "gliden64"
  scale      INTEGER,         -- internal resolution, 1 = native; a half step is kept as 1.5, 2.5 or 3.5
  settings   TEXT,            -- JSON: the settings that differ from the defaults
  seconds    INTEGER,         -- played
  emu_fps    REAL,            -- averages over the session
  drawn_fps  REAL,
  dupes      REAL,            -- duplicate frames a second
  underruns  INTEGER,         -- audio underruns (the buffer ran dry: a crackle) in the session
  ended      TEXT NOT NULL,   -- quit, next, stuck, crash, anr, killed, closed, signal, gone, frozen, gpu (validate.js ENDED)
  frames          INTEGER,   -- frames drawn; few after 5 s or more is a game that didn't boot
  first_frame_ms  INTEGER,   -- from loading the game to its first frame
  frames_timed    INTEGER,   -- frames in p95_ms / p99_ms
  p95_ms          INTEGER,   -- frame work time (emulation and present, no waits), 95th and 99th percentile, whole ms
  p99_ms          INTEGER,
  slow_frames     INTEGER,   -- frames whose work took over 33 ms (a skipped frame even at normal speed)
  lag_ms          REAL,      -- input poll to display, mean and max (parallel-RDP only)
  lag_max_ms      REAL,
  thermal_max     INTEGER,   -- highest Android thermal status: 0 none .. 6 shutdown
  headroom_max    REAL,      -- highest thermal headroom (1.0 = severe throttling starts)
  thermal_drops   INTEGER,   -- times Thermal fallback lowered the fast-forward speed
  rdp_sync        INTEGER,   -- parallel-RDP synchronous 1 / async 0
  cpu_core        TEXT,      -- "dynarec" or "interpreter"
  refresh_hz      INTEGER,   -- the screen's refresh rate
  cheats          INTEGER,   -- most cheat codes on at once
  from_state      INTEGER,   -- 1: started from a save state (Continue)
  driver_rule     TEXT,      -- Auto's driver rule (GpuRules): "Adreno 6xx-8xx: bundled Turnip" (migrations/0004-gpu-rules.sql)
  renderer_rule   TEXT,      -- Auto's renderer rule, or the per-game one when that won
  trial_level     INTEGER,   -- GpuTrial: 0 Auto's pick, 1 system driver, 2 GLideN64 too; NULL: no trial (Settings picked)
  picked_by       TEXT,      -- "auto" or "user" (driver or renderer set in Settings; the rules then say what Auto would pick)
  netplay         TEXT,      -- JSON: a netplay room's figures (role, players, delay, pings, waits, outOfStep, left, end); NULL: no room
  log             TEXT,      -- the app's log excerpt for a session that ended badly or played in a room (16,000 characters at most)
  work_ms         REAL,      -- mean frame work time (ms, fast-forward left out), for the drivers' ranking (migrations/0007-driver-speed.sql)
  driver_id       TEXT,      -- the driver that ran: a GpuRules id ("turnip", "armsx2"...), "system" or "custom"
  log_id          TEXT,      -- the app's id for the session's whole log (32 hex; migrations/0008-session-logs.sql)
  log_bytes       INTEGER,   -- that log's gzipped size, once POST /v1/log took it (src/logs.js); NULL: not here (yet)
  log_key         TEXT,      -- its R2 key in the bucket joey64-logs
  app_version     TEXT,      -- the app version the play ran on (reports.app is the sender's; migrations/0013-session-app.sql)
  event_id TEXT,
  diagnostics TEXT,
  bg_seconds      INTEGER,   -- seconds in the background when Android ended the process (migrations/0014-session-background.sql)
  hangs           INTEGER,   -- frames of 500 ms or more the hang monitor counted (migrations/0018-session-freezes.sql)
  hang_max_ms     INTEGER,   -- the longest of them, or the longest the core was seen in one frame
  still_max_seconds INTEGER, -- the longest stretch at speed with one picture and no controller read
  frozen_seconds  INTEGER    -- the longest stretch the freeze check was sure the game had locked up (ended frozen)
);
CREATE INDEX IF NOT EXISTS sessions_md5 ON sessions (md5);
CREATE INDEX IF NOT EXISTS sessions_report ON sessions (report);
CREATE INDEX IF NOT EXISTS sessions_log_id ON sessions (log_id);

-- Box art: a library game that got no cover, or one whose downloaded cover the user replaced (a wrong cover, most likely).
CREATE TABLE IF NOT EXISTS covers (
  report  INTEGER NOT NULL REFERENCES reports (id),
  md5     TEXT NOT NULL,
  kind    TEXT NOT NULL,   -- "none" or "replaced"
  header  TEXT,
  title   TEXT,            -- the file name without extension, or the library's title
  cover   TEXT             -- for "replaced": the cover it had, "screenscraper:<game>:<region>"
);
CREATE INDEX IF NOT EXISTS covers_md5 ON covers (md5);

-- A crash the app noticed (a session that didn't end, or a caught fatal error).
CREATE TABLE IF NOT EXISTS crashes (
  report   INTEGER NOT NULL REFERENCES reports (id),
  md5      TEXT,
  where_   TEXT NOT NULL,  -- "core", "launcher", "host"
  event_id TEXT,
  session_id TEXT,
  diagnostics TEXT,
  summary  TEXT NOT NULL   -- the first lines of the error, at most 2,000 characters
);

-- An M64Plus FZ or RetroArch import (migrations/0009-imports.sql): counts only, no file or folder names.
CREATE TABLE IF NOT EXISTS imports (
  report        INTEGER NOT NULL REFERENCES reports (id),
  source        TEXT NOT NULL,  -- "fz", "retroarch"
  layout        TEXT,           -- FZ: "pergame", "flat", "mixed"; RetroArch: "folders", "flat", "mixed"; null: nothing found
  games         INTEGER,        -- games found (RetroArch: names its saves and states go by)
  in_library    INTEGER,        -- of those, games in the Joey64 library
  saves_found   INTEGER,
  states_found  INTEGER,
  saves_copied  INTEGER,        -- written by this import (new, or over Joey64's after Use FZ's / Use RetroArch's)
  states_copied INTEGER,
  already       INTEGER,        -- the same file already in Joey64
  replaced      INTEGER,        -- clashes answered with the other app's file
  kept          INTEGER,        -- clashes that kept Joey64's file
  failed        INTEGER,
  unmatched     INTEGER,        -- loose files no game was found for (FZ), or games not in the library (RetroArch)
  failed_why    TEXT,           -- why the failed ones failed, "; "-joined: "state: state not readable x2" (0012, 2026-12-05)
  -- What the picked folder looked like (0019, 2026-12-23), fixed words and numbers; NULL from apps before it.
  picked        TEXT,           -- the kind of folder picked: storage (a whole storage), retroarch, m64plus, gamedata, saves, states, game (one M64Plus FZ game's), other
  seen_retroarch INTEGER,       -- folders below the picked one to the nearest RetroArch folder seen, 1: right in it; null: none seen
  seen_m64plus  INTEGER,        -- the same for M64Plus
  seen_gamedata INTEGER,        -- the same for GameData
  seen_saves    INTEGER,        -- the same for saves
  seen_states   INTEGER,        -- the same for states
  unusable      INTEGER,        -- saves seen of a format or size the import can't use (RetroArch: other systems' .srm too)
  read_failed   INTEGER         -- 1: the picked folder, or one looked at in it, couldn't be read
);

-- The day's totals (code audit 3, M23): rows written, kept under D1's free plan (store.js DAY_ROWS), bytes posted, and
-- the random salt the day's address counts are hashed with. The day's first post makes the row; the next day's first
-- post sets its salt to NULL, so the day's hashes can't be matched to an address after it.
CREATE TABLE IF NOT EXISTS days (
  day      TEXT PRIMARY KEY,  -- yyyy-mm-dd, UTC
  written  INTEGER NOT NULL,  -- rows written by the day's reports, as D1 counts them (store.js rowsOf)
  bytes    INTEGER NOT NULL,  -- the reports' size as posted
  salt     TEXT,              -- NULL once the day is over
  logs     INTEGER NOT NULL DEFAULT 0  -- logs taken that day (migrations/0020-read-costs.sql)
) WITHOUT ROWID;

-- One address block's share of the day (an IPv4 /24 or an IPv6 /64), under its hash with the day's salt, never the
-- address. Rows of earlier days are deleted by the next day's first post.
CREATE TABLE IF NOT EXISTS posters (
  day      TEXT NOT NULL,
  who      TEXT NOT NULL,     -- SHA-256 of the day's salt and the block, first 16 bytes in hex
  written  INTEGER NOT NULL,
  bytes    INTEGER NOT NULL,
  PRIMARY KEY (day, who)
) WITHOUT ROWID;

-- States players sent for games on the wanted list (POST /v1/state, src/state.js; 2026-11-12). The files are in the
-- R2 bucket joey64-states under r2_key (.state, and .srm.gz when a save came with it); who is the address block's hash,
-- for that day's count only (NULL after the day).
CREATE TABLE IF NOT EXISTS states (
  id INTEGER PRIMARY KEY,
  day TEXT NOT NULL,
  md5 TEXT NOT NULL,
  kind TEXT NOT NULL,
  app TEXT NOT NULL,
  state_bytes INTEGER NOT NULL,
  save_bytes INTEGER NOT NULL,
  who TEXT,
  r2_key TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS states_md5 ON states (md5);
CREATE INDEX IF NOT EXISTS states_day ON states (day, who);

-- Whole session logs taken today (POST /v1/log, src/logs.js; 2026-11-24), by address block's hash, for that day's limits
-- only: rows from days before are deleted as logs come in. The logs themselves are in the R2 bucket joey64-logs, under
-- sessions.log_key.
CREATE TABLE IF NOT EXISTS logs_sent (
  day TEXT NOT NULL,
  who TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS logs_sent_day ON logs_sent (day, who);

-- Sums kept as one row each (migrations/0020-read-costs.sql): log_bytes is sum(sessions.log_bytes), for the storage cap
-- (src/logs.js). The daily cleanup sets it to the real sum, and so does the first log when the row isn't there.
CREATE TABLE IF NOT EXISTS totals (
  name  TEXT PRIMARY KEY,
  value INTEGER NOT NULL
) WITHOUT ROWID;

-- The library scan (migrations/0010-library.sql): counts and the names of what it left out, file names only.
CREATE TABLE IF NOT EXISTS library_scans (
  report          INTEGER NOT NULL REFERENCES reports (id),
  folders         INTEGER,  -- ROM folders picked
  folders_skipped INTEGER,  -- of those, not readable this scan (permission gone, card out)
  files           INTEGER,  -- files with ROM names (.z64 .n64 .v64 .ndd .d64 .zip .7z)
  games           INTEGER,  -- games in the library
  not_roms        INTEGER,  -- files read that aren't N64 ROMs
  failed          INTEGER,  -- files that couldn't be read
  other_files     INTEGER,  -- files without a ROM name, left out
  names           TEXT,     -- JSON: {"other": [...], "dirs": [...], "notRom": [...], "failed": [...]}, 30 names each at most
  -- How the scan went (migrations/0015-library-scan-time.sql); null from apps before it
  outcome         TEXT,     -- done, failed, running
  read_files      INTEGER,  -- files read whole this scan
  done_files      INTEGER,  -- of the files to read, how many were done
  total_files     INTEGER,  -- files this scan had to read
  read_ms         INTEGER,  -- time spent reading so far
  seven_z         INTEGER,  -- 7z files among the files with ROM names
  heap_mb         INTEGER,  -- the launcher's Java heap limit
  error           TEXT      -- a failed scan's error, no names
);

-- A game that didn't start (migrations/0011-start-failures.sql): ID, header, why, the try's log excerpt.
CREATE TABLE IF NOT EXISTS start_failures (
  report  INTEGER NOT NULL REFERENCES reports (id),
  md5     TEXT NOT NULL,
  header  TEXT,
  why     TEXT NOT NULL,  -- "unreadable" (no N64 game read from the file), "refused" (the core wouldn't load it), "stopped" (the core shut down)
  format  TEXT,           -- the file: "z64", "v64", "n64", "zip", "7z", "ndd", "d64"
  log     TEXT            -- the try's log excerpt, packed as a session's (validate.js logText)
);
CREATE INDEX IF NOT EXISTS start_failures_md5 ON start_failures (md5);

CREATE UNIQUE INDEX IF NOT EXISTS sessions_event ON sessions(event_id);
CREATE UNIQUE INDEX IF NOT EXISTS crashes_event ON crashes(event_id);
CREATE INDEX IF NOT EXISTS crashes_session ON crashes(session_id);

-- Problems players report from the pause menu (migrations/0022-problems.sql; POST /v1/problem, src/problem.js). Kept 90 days.
CREATE TABLE IF NOT EXISTS problems (
  id            INTEGER PRIMARY KEY,
  day           TEXT NOT NULL,
  problem_id    TEXT NOT NULL UNIQUE,  -- made by the app, so a second try isn't a second problem
  what          TEXT NOT NULL,         -- picture, sound, slow, frozen, controls, other
  app           TEXT NOT NULL,
  core          TEXT,
  maker         TEXT, model TEXT, soc TEXT, gpu TEXT, driver TEXT, android INTEGER, board TEXT, hardware TEXT,
  md5           TEXT NOT NULL,
  header        TEXT,
  title         TEXT,
  renderer      TEXT,
  scale         REAL,
  driver_id     TEXT,
  settings      TEXT,                  -- JSON, those that differ from the defaults
  picture_key   TEXT,
  picture_bytes INTEGER NOT NULL DEFAULT 0,
  log_key       TEXT,
  log_bytes     INTEGER NOT NULL DEFAULT 0,
  who           TEXT                   -- the address block's hash, for that day's count only (NULL after the day)
);
CREATE INDEX IF NOT EXISTS problems_day ON problems (day);
CREATE INDEX IF NOT EXISTS problems_who ON problems (who, day) WHERE who IS NOT NULL;
