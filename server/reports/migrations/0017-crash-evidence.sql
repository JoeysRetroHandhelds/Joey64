-- Nullable additions keep legacy sessions and crash summaries readable.
ALTER TABLE sessions ADD COLUMN event_id TEXT;
ALTER TABLE sessions ADD COLUMN diagnostics TEXT;
ALTER TABLE crashes ADD COLUMN event_id TEXT;
ALTER TABLE crashes ADD COLUMN session_id TEXT;
ALTER TABLE crashes ADD COLUMN diagnostics TEXT;
CREATE UNIQUE INDEX sessions_event ON sessions(event_id);
CREATE UNIQUE INDEX crashes_event ON crashes(event_id);
CREATE INDEX crashes_session ON crashes(session_id);
