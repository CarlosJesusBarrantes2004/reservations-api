-- Manual, idempotent migration for an existing SQL Server database created by spec 001
-- (table dbo.bookings with id, resource_id, start_at, end_at, status).
-- Run once before deploying spec 002. The application does not execute this script.
-- H2 tests create the schema from the JPA annotations (ddl-auto: create-drop).

-- 1. Add new nullable columns first so existing rows can be backfilled.
IF COL_LENGTH(N'dbo.bookings', N'client_name') IS NULL
    ALTER TABLE dbo.bookings ADD client_name NVARCHAR(100) NULL;

IF COL_LENGTH(N'dbo.bookings', N'email') IS NULL
    ALTER TABLE dbo.bookings ADD email NVARCHAR(150) NULL;

IF COL_LENGTH(N'dbo.bookings', N'email_normalized') IS NULL
    ALTER TABLE dbo.bookings ADD email_normalized NVARCHAR(150) NULL;

IF COL_LENGTH(N'dbo.bookings', N'phone') IS NULL
    ALTER TABLE dbo.bookings ADD phone NVARCHAR(30) NULL;

IF COL_LENGTH(N'dbo.bookings', N'note') IS NULL
    ALTER TABLE dbo.bookings ADD note NVARCHAR(500) NULL;

IF COL_LENGTH(N'dbo.bookings', N'expires_at') IS NULL
    ALTER TABLE dbo.bookings ADD expires_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'expired_at') IS NULL
    ALTER TABLE dbo.bookings ADD expired_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'created_at') IS NULL
    ALTER TABLE dbo.bookings ADD created_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'updated_at') IS NULL
    ALTER TABLE dbo.bookings ADD updated_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'confirmed_at') IS NULL
    ALTER TABLE dbo.bookings ADD confirmed_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'cancelled_at') IS NULL
    ALTER TABLE dbo.bookings ADD cancelled_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'reprogrammed_at') IS NULL
    ALTER TABLE dbo.bookings ADD reprogrammed_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'previous_start_at') IS NULL
    ALTER TABLE dbo.bookings ADD previous_start_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'previous_end_at') IS NULL
    ALTER TABLE dbo.bookings ADD previous_end_at DATETIMEOFFSET(6) NULL;

IF COL_LENGTH(N'dbo.bookings', N'occupancy_key') IS NULL
    ALTER TABLE dbo.bookings ADD occupancy_key NVARCHAR(100) NULL;

IF COL_LENGTH(N'dbo.bookings', N'pending_email_key') IS NULL
    ALTER TABLE dbo.bookings ADD pending_email_key NVARCHAR(150) NULL;

IF COL_LENGTH(N'dbo.bookings', N'version') IS NULL
    ALTER TABLE dbo.bookings ADD version BIGINT NULL;

-- 2. Backfill legacy rows without inventing external dependencies or personal data.
UPDATE dbo.bookings
SET client_name = N'Cliente migrado'
WHERE client_name IS NULL;

UPDATE dbo.bookings
SET email = N'legacy-' + CONVERT(NVARCHAR(36), id) + N'@migrated.local'
WHERE email IS NULL;

UPDATE dbo.bookings
SET email_normalized = LOWER(LTRIM(RTRIM(email)))
WHERE email_normalized IS NULL;

UPDATE dbo.bookings
SET created_at = SYSDATETIMEOFFSET()
WHERE created_at IS NULL;

UPDATE dbo.bookings
SET updated_at = COALESCE(created_at, SYSDATETIMEOFFSET())
WHERE updated_at IS NULL;

UPDATE dbo.bookings
SET expires_at = start_at
WHERE status = N'PENDING' AND expires_at IS NULL;

UPDATE dbo.bookings
SET occupancy_key = CASE
        WHEN status IN (N'PENDING', N'CONFIRMED')
            THEN CONVERT(NVARCHAR(36), resource_id) + N'|' + REPLACE(
                    CONVERT(NVARCHAR(33), CAST(start_at AS DATETIMEOFFSET(6)) AT TIME ZONE 'UTC', 126),
                    N'+00:00',
                    N'Z')
        ELSE N'#' + CONVERT(NVARCHAR(36), id)
    END
WHERE occupancy_key IS NULL;

UPDATE dbo.bookings
SET pending_email_key = CASE
        WHEN status = N'PENDING' THEN email_normalized
        ELSE N'#' + CONVERT(NVARCHAR(36), id)
    END
WHERE pending_email_key IS NULL;

UPDATE dbo.bookings
SET version = 0
WHERE version IS NULL;

-- 3. Enforce NOT NULL now that existing rows are backfilled.
ALTER TABLE dbo.bookings ALTER COLUMN client_name NVARCHAR(100) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN email NVARCHAR(150) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN email_normalized NVARCHAR(150) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN created_at DATETIMEOFFSET(6) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN updated_at DATETIMEOFFSET(6) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN occupancy_key NVARCHAR(100) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN pending_email_key NVARCHAR(150) NOT NULL;
ALTER TABLE dbo.bookings ALTER COLUMN version BIGINT NOT NULL;

-- 4. Unique keys that guarantee strict occupancy and one PENDING booking per email.
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ux_bookings_occupancy_key' AND object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings
        ADD CONSTRAINT ux_bookings_occupancy_key UNIQUE (occupancy_key);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ux_bookings_pending_email_key' AND object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings
        ADD CONSTRAINT ux_bookings_pending_email_key UNIQUE (pending_email_key);

-- 5. CHECK constraints (same rules as JPA @Check annotations, H2 compatible).
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_bookings_end_after_start' AND parent_object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings WITH CHECK
        ADD CONSTRAINT ck_bookings_end_after_start CHECK (end_at > start_at);

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_bookings_status' AND parent_object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings WITH CHECK
        ADD CONSTRAINT ck_bookings_status
            CHECK (status IN (N'PENDING', N'CONFIRMED', N'CANCELLED', N'EXPIRED'));

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_bookings_pending_requires_expiry' AND parent_object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings WITH CHECK
        ADD CONSTRAINT ck_bookings_pending_requires_expiry
            CHECK (status <> N'PENDING' OR expires_at IS NOT NULL);

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_bookings_expiry_not_after_start' AND parent_object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings WITH CHECK
        ADD CONSTRAINT ck_bookings_expiry_not_after_start
            CHECK (expires_at IS NULL OR expires_at <= start_at);

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_bookings_terminal_keys' AND parent_object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings WITH CHECK
        ADD CONSTRAINT ck_bookings_terminal_keys
            CHECK (status IN (N'PENDING', N'CONFIRMED') OR occupancy_key LIKE N'#%');

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_bookings_pending_key' AND parent_object_id = OBJECT_ID(N'dbo.bookings'))
    ALTER TABLE dbo.bookings WITH CHECK
        ADD CONSTRAINT ck_bookings_pending_key
            CHECK (status = N'PENDING' OR pending_email_key LIKE N'#%');

-- 6. Supporting indexes for availability, listing, lazy expiration and email lookup.
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ix_bookings_resource_status_start' AND object_id = OBJECT_ID(N'dbo.bookings'))
    CREATE INDEX ix_bookings_resource_status_start
        ON dbo.bookings (resource_id, status, start_at);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ix_bookings_resource_start' AND object_id = OBJECT_ID(N'dbo.bookings'))
    CREATE INDEX ix_bookings_resource_start
        ON dbo.bookings (resource_id, start_at);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ix_bookings_resource_status_expires' AND object_id = OBJECT_ID(N'dbo.bookings'))
    CREATE INDEX ix_bookings_resource_status_expires
        ON dbo.bookings (resource_id, status, expires_at);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ix_bookings_email_status' AND object_id = OBJECT_ID(N'dbo.bookings'))
    CREATE INDEX ix_bookings_email_status
        ON dbo.bookings (email_normalized, status);
