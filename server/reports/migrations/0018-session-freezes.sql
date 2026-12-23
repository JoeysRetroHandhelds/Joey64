-- 2026-12-09: crash and freeze capture. New session endings "frozen" (the app's freeze check was sure the game locked
-- up while the emulator ran on) and "gpu" (the GPU stopped answering) need no schema change (ended is TEXT); the
-- numbers below are new. NULL from apps before them.
-- Run once on the live database, before deploying the Worker that writes them.
-- wrangler d1 execute joey64-reports --remote --file migrations/0018-session-freezes.sql
ALTER TABLE sessions ADD COLUMN hangs INTEGER;              -- frames of 500 ms or more (the hang monitor)
ALTER TABLE sessions ADD COLUMN hang_max_ms INTEGER;        -- the longest, or the longest the core was seen in one frame
ALTER TABLE sessions ADD COLUMN still_max_seconds INTEGER;  -- longest stretch at speed with one picture and no controller read
ALTER TABLE sessions ADD COLUMN frozen_seconds INTEGER;     -- longest stretch the freeze check was sure of
