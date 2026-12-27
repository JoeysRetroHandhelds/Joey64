-- 2026-12-26: problems players report from the pause menu (POST /v1/problem, src/problem.js): what they picked from a list,
-- the game, the device facts, and where the picture and the log are in the private R2 bucket joey64-logs. A new table: no
-- row that is there is read or changed, and it doesn't matter which of 0021 and 0022 runs first.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0022-problems.sql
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
