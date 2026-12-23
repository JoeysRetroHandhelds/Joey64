-- 2026-12-23: fewer rows read (D1's free plan: 5 million a day, used up that day). Run once on the live database, before
-- deploying the Worker that uses them; the Worker before it works on with them.
-- wrangler d1 execute joey64-reports --remote --file migrations/0020-read-costs.sql

-- Logs taken that day, so the day's limit is read with the day's row instead of counting logs_sent. First here: ADD
-- COLUMN can't run twice, so a second run stops before it changes anything.
ALTER TABLE days ADD COLUMN logs INTEGER NOT NULL DEFAULT 0;
UPDATE days SET logs = (SELECT count(*) FROM logs_sent l WHERE l.day = days.day) WHERE day = (SELECT max(day) FROM days);

-- A report's sessions: every lookup by report read the whole table, and so does each report deleted (foreign key).
CREATE INDEX IF NOT EXISTS sessions_report ON sessions (report);

-- Sums kept as one row each: log_bytes is sum(sessions.log_bytes), which every log upload used to add up again
-- (src/logs.js; src/cleanup.js sets it to the real sum once a day).
CREATE TABLE IF NOT EXISTS totals (
  name  TEXT PRIMARY KEY,
  value INTEGER NOT NULL
) WITHOUT ROWID;
INSERT INTO totals (name, value) SELECT 'log_bytes', coalesce(sum(log_bytes), 0) FROM sessions WHERE log_bytes IS NOT NULL
  ON CONFLICT (name) DO UPDATE SET value = excluded.value;
