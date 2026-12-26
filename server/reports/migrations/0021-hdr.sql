-- 2026-12-25: HDR on a screen that takes HDR10: what the screen says about itself and what the calibration picked, as one
-- JSON object of fixed names (validate.js hdr): on, screenPeak, screenAverage, screenMin, types, ratio, peak, white, gone,
-- answer, failed. NULL: no HDR10 screen, or an app from before it. No row is read or changed.
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0021-hdr.sql
ALTER TABLE reports ADD COLUMN hdr TEXT;
