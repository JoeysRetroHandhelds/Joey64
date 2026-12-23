-- 2026-12-23: what an import's picked folder looked like, to tell why one found nothing. Fixed words and numbers only:
-- never a folder or file name; a folder of no known kind is "other". NULL from apps before these.
-- Run once on the live database, before deploying the Worker that writes them.
-- wrangler d1 execute joey64-reports --remote --file migrations/0019-import-folder.sql
ALTER TABLE imports ADD COLUMN picked TEXT;  -- the kind of folder picked: storage (a whole storage), retroarch, m64plus, gamedata, saves, states, game (one M64Plus FZ game's), other
ALTER TABLE imports ADD COLUMN seen_retroarch INTEGER;  -- folders below the picked one to the nearest RetroArch folder seen, 1: right in it; null: none seen
ALTER TABLE imports ADD COLUMN seen_m64plus INTEGER;  -- the same for M64Plus
ALTER TABLE imports ADD COLUMN seen_gamedata INTEGER;  -- the same for GameData
ALTER TABLE imports ADD COLUMN seen_saves INTEGER;  -- the same for saves
ALTER TABLE imports ADD COLUMN seen_states INTEGER;  -- the same for states
ALTER TABLE imports ADD COLUMN unusable INTEGER;  -- saves seen of a format or size the import can't use (RetroArch: other systems' .srm too)
ALTER TABLE imports ADD COLUMN read_failed INTEGER;  -- 1: the picked folder, or one looked at in it, couldn't be read
