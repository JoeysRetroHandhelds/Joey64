-- 2026-12-09: the device's board and hardware names, and the GL renderer when there's no Vulkan GPU, so the chip
-- shows on Android 10-11 too (Build.SOC_MODEL is Android 12 and up; an Android 10 RG CubeXX's report had no chip,
-- its log said board rgsp, hardware sun50iw9p1).
-- Run once on the live database, before deploying the Worker that writes it.
-- wrangler d1 execute joey64-reports --remote --file migrations/0016-device-chip.sql
ALTER TABLE reports ADD COLUMN board TEXT;       -- Build.BOARD
ALTER TABLE reports ADD COLUMN hardware TEXT;    -- Build.HARDWARE
ALTER TABLE reports ADD COLUMN gl TEXT;          -- GL_RENDERER, only when no Vulkan GPU was found
ALTER TABLE reports ADD COLUMN gl_version TEXT;  -- GL_VERSION with it
