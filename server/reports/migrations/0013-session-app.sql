-- 2026-12-05: the app version each play ran on. reports.app is the sender's, so a play recorded on 0.2.11 and sent after
-- updating counted as 0.2.12 (the Conker black plays). Missing (NULL) from apps before it.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0013-session-app.sql
ALTER TABLE sessions ADD COLUMN app_version TEXT;
