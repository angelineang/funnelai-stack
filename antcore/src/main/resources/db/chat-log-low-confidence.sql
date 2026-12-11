-- Adds chat_log.low_confidence for dashboard activity queries.
-- Safe when the column already exists. Existing rows get false.
ALTER TABLE chat_log
    ADD COLUMN IF NOT EXISTS low_confidence boolean NOT NULL DEFAULT false;
