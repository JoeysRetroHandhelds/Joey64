-- 2026-12-05: why an import's failed files failed (report 784: an M64Plus FZ import with 1 failed file and no way to tell
-- which or why). The app's ImportRecords.reasons: up to 8 short lines such as "state: state not readable x2", no names,
-- kept as one text joined by "; ". Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0012-import-failed-why.sql
ALTER TABLE imports ADD COLUMN failed_why TEXT;
