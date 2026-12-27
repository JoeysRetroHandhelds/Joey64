-- 2026-12-27: the host's Joey64 version, which everyone in a room must share. Run once on the live database, before
-- deploying the Worker that writes it: ADD COLUMN can't run twice.
-- wrangler d1 execute joey64-rooms --remote --file migrations/0003-version.sql
ALTER TABLE rooms ADD COLUMN version TEXT NOT NULL DEFAULT '';
