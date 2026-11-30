-- 2026-11-30: each M64Plus FZ or RetroArch import (Joey: "No report field records FZ imports - why not?", then "just do
-- it"): where from, FZ's layout, the games and files it found and what became of them. Counts only, no file or folder
-- names. Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0009-imports.sql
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
  unmatched     INTEGER         -- loose files no game was found for (FZ), or games not in the library (RetroArch)
);
