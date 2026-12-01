-- 2026-11-30: games that didn't start (Joey: "yes", after a player said 3 of 80 games worked on their Retroid Pocket 5 and
-- no report could show it: a session only begins once the core has loaded the game). The game's ID and header code, why
-- it didn't start, and the log excerpt of that try, cleaned as a session's is. No file names.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0011-start-failures.sql
CREATE TABLE IF NOT EXISTS start_failures (
  report  INTEGER NOT NULL REFERENCES reports (id),
  md5     TEXT NOT NULL,
  header  TEXT,
  why     TEXT NOT NULL,  -- "unreadable" (no N64 game read from the file), "refused" (the core wouldn't load it), "stopped" (the core shut down)
  format  TEXT,           -- the file: "z64", "v64", "n64", "zip", "7z", "ndd", "d64"
  log     TEXT            -- the try's log excerpt, packed as a session's (validate.js logText)
);
CREATE INDEX IF NOT EXISTS start_failures_md5 ON start_failures (md5);
