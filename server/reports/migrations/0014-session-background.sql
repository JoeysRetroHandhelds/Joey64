-- 2026-12-05: how long the game screen had been in the background when Android ended its process (killed, signal,
-- gone): those are Android tidying up, not a problem in play (reports 909 and 1102: a Thor in the background two hours
-- before the kill). NULL when it was in front or from apps before it.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0014-session-background.sql
ALTER TABLE sessions ADD COLUMN bg_seconds INTEGER;
