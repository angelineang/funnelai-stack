-- telemetry_log.action was created as varchar(64). The entity later allows 128,
-- and Hibernate ddl-auto update does not widen an existing column.
-- A Facebook comment reply name is longer than 64, so the insert was rejected.
-- Safe to repeat.
ALTER TABLE telemetry_log ALTER COLUMN action TYPE varchar(128);
