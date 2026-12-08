-- 2026-12-07: how the library scan went, not only what it found (Joey: "Our reports should also catch something like
-- this", after a Retroid Pocket 2S's scan ran out of memory on 7z files and started over at every resume, "4 hours or
-- more", and no report said so: the record was only kept when a scan finished). A scan that fails, or is still reading
-- after 2 minutes, now keeps a record too.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0015-library-scan-time.sql
ALTER TABLE library_scans ADD COLUMN outcome TEXT;        -- done, failed, running (null: apps before it)
ALTER TABLE library_scans ADD COLUMN read_files INTEGER;  -- files read whole this scan
ALTER TABLE library_scans ADD COLUMN done_files INTEGER;  -- of the files to read, how many were done (failed, running)
ALTER TABLE library_scans ADD COLUMN total_files INTEGER; -- files this scan had to read
ALTER TABLE library_scans ADD COLUMN read_ms INTEGER;     -- time spent reading so far
ALTER TABLE library_scans ADD COLUMN seven_z INTEGER;     -- 7z files among the files with ROM names
ALTER TABLE library_scans ADD COLUMN heap_mb INTEGER;     -- the launcher's Java heap limit
ALTER TABLE library_scans ADD COLUMN error TEXT;          -- a failed scan's error, no names
