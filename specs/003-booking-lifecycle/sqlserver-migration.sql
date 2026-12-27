-- Manual, idempotent migration for an existing SQL Server database created by specs 001/002.
-- Adds the append-only dbo.booking_events history table required by spec 003.
-- Run once before deploying spec 003. The application does not execute this script.
-- No backfill is performed: existing bookings keep an empty history.
-- H2 tests create the schema from the JPA annotations (ddl-auto: create-drop).

-- 1. Table (identity PK, UTC timestamps and slot snapshots).
IF OBJECT_ID(N'dbo.booking_events', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.booking_events (
        id BIGINT IDENTITY(1,1) NOT NULL,
        booking_id UNIQUEIDENTIFIER NOT NULL,
        resource_id UNIQUEIDENTIFIER NOT NULL,
        event_type NVARCHAR(20) NOT NULL,
        occurred_at DATETIMEOFFSET(6) NOT NULL,
        from_status NVARCHAR(20) NULL,
        to_status NVARCHAR(20) NOT NULL,
        start_at DATETIMEOFFSET(6) NOT NULL,
        end_at DATETIMEOFFSET(6) NOT NULL,
        previous_start_at DATETIMEOFFSET(6) NULL,
        previous_end_at DATETIMEOFFSET(6) NULL
    );
END;

-- 2. Primary key on the identity column.
IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints
    WHERE name = N'pk_booking_events' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events
        ADD CONSTRAINT pk_booking_events PRIMARY KEY (id);

-- 3. Foreign key to bookings without cascade (bookings are never deleted physically).
IF NOT EXISTS (
    SELECT 1 FROM sys.foreign_keys
    WHERE name = N'fk_booking_events_booking' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT fk_booking_events_booking FOREIGN KEY (booking_id)
            REFERENCES dbo.bookings (id) ON DELETE NO ACTION;

-- 4. CHECK constraints (same rules as JPA @Check annotations, H2 compatible).
IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_booking_events_event_type' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT ck_booking_events_event_type
            CHECK (event_type IN (N'CREATED', N'CONFIRMED', N'CANCELLED', N'RESCHEDULED', N'EXPIRED'));

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_booking_events_from_status' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT ck_booking_events_from_status
            CHECK (from_status IS NULL
                OR from_status IN (N'PENDING', N'CONFIRMED', N'CANCELLED', N'EXPIRED'));

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_booking_events_to_status' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT ck_booking_events_to_status
            CHECK (to_status IN (N'PENDING', N'CONFIRMED', N'CANCELLED', N'EXPIRED'));

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_booking_events_transition' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT ck_booking_events_transition
            CHECK (
                (event_type = N'CREATED' AND from_status IS NULL AND to_status = N'PENDING')
                OR (event_type = N'CONFIRMED' AND from_status IS NOT NULL
                    AND from_status = N'PENDING' AND to_status = N'CONFIRMED')
                OR (event_type = N'CANCELLED' AND from_status IS NOT NULL
                    AND from_status IN (N'PENDING', N'CONFIRMED') AND to_status = N'CANCELLED')
                OR (event_type = N'RESCHEDULED' AND from_status IS NOT NULL
                    AND from_status = N'CONFIRMED' AND to_status = N'CONFIRMED')
                OR (event_type = N'EXPIRED' AND from_status IS NOT NULL
                    AND from_status = N'PENDING' AND to_status = N'EXPIRED'));

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_booking_events_reschedule_slots' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT ck_booking_events_reschedule_slots
            CHECK (
                (event_type = N'RESCHEDULED' AND previous_start_at IS NOT NULL
                    AND previous_end_at IS NOT NULL AND previous_end_at > previous_start_at)
                OR (event_type <> N'RESCHEDULED' AND previous_start_at IS NULL
                    AND previous_end_at IS NULL));

IF NOT EXISTS (
    SELECT 1 FROM sys.check_constraints
    WHERE name = N'ck_booking_events_slot_order' AND parent_object_id = OBJECT_ID(N'dbo.booking_events'))
    ALTER TABLE dbo.booking_events WITH CHECK
        ADD CONSTRAINT ck_booking_events_slot_order CHECK (end_at > start_at);

-- 5. Supporting index for ordered history lookup per booking.
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'ix_booking_events_booking_occurred' AND object_id = OBJECT_ID(N'dbo.booking_events'))
    CREATE INDEX ix_booking_events_booking_occurred
        ON dbo.booking_events (booking_id, occurred_at, id);
