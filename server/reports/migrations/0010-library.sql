-- 2026-11-30: the library scan (Joey: "yes add it", after a player's Ocarina of Time never showed in the library and no
-- report could say why). Counts, and the names of what the scan left out: files that aren't ROM names, files read that
-- aren't N64 ROMs, files that couldn't be read, and the picked folder's subfolders not scanned. File names only, no paths.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0010-library.sql
CREATE TABLE IF NOT EXISTS library_scans (
  report          INTEGER NOT NULL REFERENCES reports (id),
  folders         INTEGER,  -- ROM folders picked
  folders_skipped INTEGER,  -- of those, not readable this scan (permission gone, card out)
  files           INTEGER,  -- files with ROM names (.z64 .n64 .v64 .ndd .d64 .zip .7z)
  games           INTEGER,  -- games in the library
  not_roms        INTEGER,  -- files read that aren't N64 ROMs
  failed          INTEGER,  -- files that couldn't be read
  other_files     INTEGER,  -- files without a ROM name, left out
  names           TEXT      -- JSON: {"other": [...], "dirs": [...], "notRom": [...], "failed": [...]}, 30 names each at most
);
